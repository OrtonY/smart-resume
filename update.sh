#!/usr/bin/env bash
#
# Smart Resume 在线更新脚本
# 用法: ./update.sh [tag] [--no-pull] [--yes] [--restore-db <dump.sql.gz>]
#
# 安全约束：
#   - 原地更新，不改部署目录与 Compose 项目名，不执行 docker compose down -v
#   - 只修改 .env 中的 APP_VERSION 一行（写前已备份 .env / docker-compose.yml / nginx 配置）
#   - 更新前 pg_dump 备份数据库；健康检查失败自动回滚到旧版本，不自动改动数据库

set -uo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "${SCRIPT_DIR}" || exit 1

STATE_DIR="update-state"
LOCK_DIR="${STATE_DIR}/update.lock"
BACKUP_ROOT="backup"
DEFAULT_APP_VERSION="v1.3.8"
HEALTH_TIMEOUT_SECONDS="${UPDATE_HEALTH_TIMEOUT_SECONDS:-180}"
HEALTH_POLL_INTERVAL_SECONDS=3
HEALTH_CHECK_HOST="${SMART_RESUME_UPDATE_HEALTH_CHECK_HOST:-127.0.0.1}"
KEEP_BACKUPS=5

TAG=""
NO_PULL=0
ASSUME_YES=0
RESTORE_DB=""
DC=()
LOCK_ACQUIRED=0

DB_CONTAINER_AT_START=""
PG_VOLUME_AT_START=""
PG_VOLUME_CREATED_AT_START=""

log() {
  printf '[%s] %s\n' "$(date '+%Y-%m-%d %H:%M:%S')" "$*"
}

warn() {
  printf '[%s] WARNING: %s\n' "$(date '+%Y-%m-%d %H:%M:%S')" "$*" >&2
}

error() {
  printf '[%s] ERROR: %s\n' "$(date '+%Y-%m-%d %H:%M:%S')" "$*" >&2
}

iso_now() {
  date -u +%Y-%m-%dT%H:%M:%SZ
}

usage() {
  cat <<'EOF'
用法:
  ./update.sh [tag] [--no-pull] [--yes]
  ./update.sh --restore-db <dump.sql.gz> [--yes]

参数:
  tag                 目标版本标签，格式必须为 vX.Y.Z（例如 v1.4.0）；省略时请求 GitHub releases/latest 并解析重定向得到最新 tag
  --no-pull           跳过 docker compose pull，直接使用本地已有镜像
  --yes               非交互确认（updater 自动调用及 --restore-db 时使用）
  --restore-db FILE   显式恢复数据库模式：先备份当前数据库，停止 backend，恢复 dump，再启动并验证健康
  -h, --help          显示本帮助

说明:
  - 必须在部署根目录（含 .env 与 docker-compose.yml）执行
  - 更新只替换 APP_VERSION 行，不修改 .env 其他配置，不改动数据库卷，也绝不执行 down -v
  - 更新前备份到 backup/pre-<tag>-<时间>/，健康检查失败会自动回滚旧版本
  - 外部数据库模式（.env 中设置 SMART_RESUME_DB_URL 时自动识别）：跳过数据库容器/卷校验，pg_dump/psql 使用连接串
  - 环境变量 UPDATE_GITHUB_REPO / UPDATE_GITHUB_WEB_BASE_URL 可覆盖 GitHub Release 读取配置
EOF
}

cleanup() {
  if [ "${LOCK_ACQUIRED}" -eq 1 ]; then
    rmdir "${LOCK_DIR}" 2>/dev/null || true
    LOCK_ACQUIRED=0
  fi
}
trap cleanup EXIT INT TERM

die_usage() {
  error "$1"
  usage
  exit 2
}

parse_args() {
  while [ $# -gt 0 ]; do
    case "$1" in
      --no-pull)
        NO_PULL=1
        ;;
      --yes|-y)
        ASSUME_YES=1
        ;;
      --restore-db)
        shift
        if [ $# -eq 0 ]; then
          die_usage "--restore-db 需要指定 dump 文件路径"
        fi
        RESTORE_DB="$1"
        ;;
      --restore-db=*)
        RESTORE_DB="${1#*=}"
        ;;
      -h|--help)
        usage
        exit 0
        ;;
      -*)
        die_usage "不支持的参数: $1"
        ;;
      *)
        if [ -n "${TAG}" ]; then
          die_usage "只能指定一个版本标签（已有: ${TAG}，多余: $1）"
        fi
        TAG="$1"
        ;;
    esac
    shift
  done
}

get_env_value() {
  local key="$1"
  local default_value="${2:-}"
  local line value
  [ -f .env ] || {
    printf '%s' "${default_value}"
    return 0
  }
  line="$(grep -E "^[[:space:]]*${key}=" .env 2>/dev/null | tail -n 1 || true)"
  if [ -z "${line}" ]; then
    printf '%s' "${default_value}"
    return 0
  fi
  value="${line#*=}"
  value="${value%$'\r'}"
  case "${value}" in
    \"*\") value="${value#\"}"; value="${value%\"}" ;;
    \'*\') value="${value#\'}"; value="${value%\'}" ;;
  esac
  printf '%s' "${value}"
}

json_escape() {
  local value="${1:-}"
  value="${value//\\/\\\\}"
  value="${value//\"/\\\"}"
  value="${value//$'\n'/\\n}"
  value="${value//$'\r'/}"
  value="${value//$'\t'/\\t}"
  printf '%s' "${value}"
}

write_status() {
  local state="$1"
  local target="${2:-}"
  local previous="${3:-}"
  local message="${4:-}"
  local started="${5:-}"
  local finished="${6:-}"
  local request_id="${7:-}"
  mkdir -p "${STATE_DIR}" 2>/dev/null || true
  local tmp_file="${STATE_DIR}/status.json.tmp"
  {
    printf '{\n'
    printf '  "state": "%s",\n' "$(json_escape "${state}")"
    printf '  "targetVersion": "%s",\n' "$(json_escape "${target}")"
    printf '  "previousVersion": "%s",\n' "$(json_escape "${previous}")"
    printf '  "message": "%s",\n' "$(json_escape "${message}")"
    printf '  "startedAt": "%s",\n' "$(json_escape "${started}")"
    printf '  "finishedAt": "%s",\n' "$(json_escape "${finished}")"
    printf '  "requestId": "%s"\n' "$(json_escape "${request_id}")"
    printf '}\n'
  } > "${tmp_file}" && mv -f "${tmp_file}" "${STATE_DIR}/status.json"
  chmod 644 "${STATE_DIR}/status.json" 2>/dev/null || true
}

read_json_field() {
  local file="$1"
  local field="$2"
  local value
  [ -f "${file}" ] || return 0
  value="$(grep -Eo "\"${field}\"[[:space:]]*:[[:space:]]*\"[^\"]*\"" "${file}" 2>/dev/null \
    | head -n 1 \
    | sed -E 's/^[^:]*:[[:space:]]*"//; s/"$//' || true)"
  printf '%s' "${value}"
}

acquire_lock() {
  mkdir -p "${STATE_DIR}" 2>/dev/null || true
  chmod 777 "${STATE_DIR}" 2>/dev/null || true
  if ! mkdir "${LOCK_DIR}" 2>/dev/null; then
    error "另一个更新任务正在运行（锁目录 ${LOCK_DIR} 已存在），请等待结束后重试"
    exit 3
  fi
  LOCK_ACQUIRED=1
}

preflight_common() {
  if ! command -v docker >/dev/null 2>&1; then
    error "未找到 docker 命令，请先安装 Docker"
    exit 1
  fi
  if [ ! -f .env ]; then
    error "当前目录缺少 .env，请在部署根目录执行本脚本"
    exit 1
  fi
  if [ ! -f docker-compose.yml ]; then
    error "当前目录缺少 docker-compose.yml，请在部署根目录执行本脚本"
    exit 1
  fi
  if docker compose version >/dev/null 2>&1; then
    DC=(docker compose)
  elif command -v docker-compose >/dev/null 2>&1; then
    DC=(docker-compose)
  else
    error "未找到 docker compose 或 docker-compose"
    exit 1
  fi
}

load_runtime_ports() {
  BACKEND_PORT="${BACKEND_PORT:-$(get_env_value BACKEND_PORT 8080)}"
  NGINX_HTTP_PORT="${NGINX_HTTP_PORT:-$(get_env_value NGINX_HTTP_PORT 80)}"
}

dc() {
  "${DC[@]}" "$@"
}

dc_with_version() {
  local version="$1"
  shift
  APP_VERSION="${version}" "${DC[@]}" "$@"
}

# True when .env points SMART_RESUME_DB_URL at an external database: docker-compose.yml then
# deactivates the built-in database profile, so the effective Compose model has no database service.
is_external_db() {
  local services
  services="$(dc config --services 2>/dev/null | tr -d '\r' || true)"
  if [ -n "${services}" ] && ! printf '%s\n' "${services}" | grep -qx 'database'; then
    return 0
  fi
  return 1
}

external_db_url() {
  local url="${SMART_RESUME_DB_URL:-$(get_env_value SMART_RESUME_DB_URL '')}"
  url="${url#jdbc:}"
  url="${url%$'\r'}"
  if [ -z "${url}" ]; then
    error "外部数据库模式需要在 .env 中设置 SMART_RESUME_DB_URL（jdbc:postgresql://host:5432/db）"
    return 1
  fi
  printf '%s' "${url}"
}

# Run pg_dump/psql from the pgvector image against the external connection string.
# Keeping credentials in environment variables avoids placing passwords in command arguments.
external_pg_tool() {
  local tool="$1"
  shift
  local url username password image
  url="$(external_db_url)" || return 1
  username="${SMART_RESUME_DB_USERNAME:-$(get_env_value SMART_RESUME_DB_USERNAME 'postgres')}"
  password="${SMART_RESUME_DB_PASSWORD:-$(get_env_value SMART_RESUME_DB_PASSWORD '')}"
  image="${SMART_RESUME_PG_TOOL_IMAGE:-pgvector/pgvector:pg17}"
  docker run --rm -i -e "PGPASSWORD=${password}" -e "PGUSER=${username}" "${image}" \
    "${tool}" "$@" --dbname="${url}"
}

validate_tag() {
  local tag="$1"
  if ! [[ "${tag}" =~ ^v[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
    die_usage "不支持的版本标签: ${tag}（必须形如 v1.2.3）"
  fi
}

find_latest_tag() {
  local repo web_base url headers location tag
  repo="${UPDATE_GITHUB_REPO:-$(get_env_value UPDATE_GITHUB_REPO OrtonY/smart-resume)}"
  web_base="${UPDATE_GITHUB_WEB_BASE_URL:-$(get_env_value UPDATE_GITHUB_WEB_BASE_URL https://github.com)}"
  web_base="${web_base%/}"
  url="${web_base}/${repo}/releases/latest"
  if command -v curl >/dev/null 2>&1; then
    # Do not follow redirects (-L is intentionally omitted): parse the Location header directly.
    headers="$(curl -sS --max-time 10 -D - -o /dev/null \
      -H 'Accept: text/html,application/xhtml+xml' \
      -H 'User-Agent: smart-resume-updater' \
      "${url}" 2>/dev/null || true)"
  elif command -v wget >/dev/null 2>&1; then
    headers="$(wget -S -O /dev/null --max-redirect=0 --tries=1 --timeout=10 \
      --header='Accept: text/html,application/xhtml+xml' \
      --header='User-Agent: smart-resume-updater' \
      "${url}" 2>&1 || true)"
  else
    error "缺少 curl 或 wget，无法从 GitHub 获取最新版本"
    return 1
  fi
  location="$(printf '%s\n' "${headers}" \
    | tr -d '\r' \
    | sed -n 's/^[[:space:]]*[Ll][Oo][Cc][Aa][Tt][Ii][Oo][Nn]:[[:space:]]*//p' \
    | head -n 1)"
  if [ -z "${location}" ]; then
    error "无法从 ${url} 的重定向响应解析 Location"
    return 1
  fi
  case "${location}" in
    */releases/tag/*) ;;
    *)
      error "GitHub 最新版本重定向地址无法识别: ${location}"
      return 1
      ;;
  esac
  tag="${location%%[?#]*}"
  tag="${tag%/}"
  tag="${tag##*/}"
  printf '%s' "${tag}"
}

get_db_container() {
  local cid
  cid="$(dc ps -q database 2>/dev/null | head -n 1 || true)"
  if [ -z "${cid}" ]; then
    cid="$(docker ps -aq --filter 'name=^/smart-resume-db$' 2>/dev/null | head -n 1 || true)"
  fi
  printf '%s' "${cid}"
}

get_postgres_volume() {
  local cid="$1"
  docker inspect -f '{{range .Mounts}}{{.Type}}|{{.Name}}|{{.Destination}}{{println}}{{end}}' "${cid}" 2>/dev/null \
    | awk -F'|' '$1 == "volume" && $3 == "/var/lib/postgresql/data" { print $2; exit }' || true
}

get_volume_created_at() {
  local volume="$1"
  docker volume inspect -f '{{.CreatedAt}}' "${volume}" 2>/dev/null || true
}

database_healthy() {
  local cid status
  if is_external_db; then
    # External DB reachability is validated by backend /actuator/health.
    return 0
  fi
  cid="$(get_db_container)"
  [ -n "${cid}" ] || return 1
  status="$(docker inspect -f '{{if .State.Health}}{{.State.Health.Status}}{{else}}{{.State.Status}}{{end}}' "${cid}" 2>/dev/null || true)"
  if [ "${status}" = "healthy" ] || [ "${status}" = "running" ]; then
    if dc exec -T database sh -c 'pg_isready -U "$POSTGRES_USER" -d "$POSTGRES_DB"' >/dev/null 2>&1; then
      return 0
    fi
  fi
  return 1
}

backend_healthy() {
  local port="${BACKEND_PORT:-8080}"
  local url="http://${HEALTH_CHECK_HOST}:${port}/actuator/health"
  local body cid status
  if command -v curl >/dev/null 2>&1; then
    body="$(curl --noproxy '*' -fsS --max-time 5 "${url}" 2>/dev/null || true)"
    case "${body}" in
      *'"status":"UP"'*|*'"status": "UP"'*) return 0 ;;
    esac
  elif command -v wget >/dev/null 2>&1; then
    body="$(wget -qO- --timeout=5 "${url}" 2>/dev/null || true)"
    case "${body}" in
      *'"status":"UP"'*|*'"status": "UP"'*) return 0 ;;
    esac
  fi
  cid="$(dc ps -q backend 2>/dev/null | head -n 1 || true)"
  [ -n "${cid}" ] || return 1
  status="$(docker inspect -f '{{if .State.Health}}{{.State.Health.Status}}{{else}}{{.State.Status}}{{end}}' "${cid}" 2>/dev/null || true)"
  [ "${status}" = "healthy" ] && return 0
  return 1
}

nginx_healthy() {
  local port="${NGINX_HTTP_PORT:-80}"
  local url="http://${HEALTH_CHECK_HOST}:${port}/health"
  local api_url="http://${HEALTH_CHECK_HOST}:${port}/api/system/bootstrap"
  local root_url="http://${HEALTH_CHECK_HOST}:${port}/"
  local body api_body root_code cid status
  if command -v curl >/dev/null 2>&1; then
    body="$(curl --noproxy '*' -fsS --max-time 5 "${url}" 2>/dev/null || true)"
    case "${body}" in
      *healthy*) ;;
      *) return 1 ;;
    esac
    api_body="$(curl --noproxy '*' -fsS --max-time 5 "${api_url}" 2>/dev/null || true)"
    case "${api_body}" in
      *'"success":true'*) ;;
      *) return 1 ;;
    esac
    root_code="$(curl --noproxy '*' -sS -o /dev/null -w '%{http_code}' --max-time 5 "${root_url}" 2>/dev/null || true)"
    [ "${root_code}" = "200" ] || return 1
    return 0
  elif command -v wget >/dev/null 2>&1; then
    body="$(wget -qO- --timeout=5 "${url}" 2>/dev/null || true)"
    case "${body}" in
      *healthy*) ;;
      *) return 1 ;;
    esac
    api_body="$(wget -qO- --timeout=5 "${api_url}" 2>/dev/null || true)"
    case "${api_body}" in
      *'"success":true'*) ;;
      *) return 1 ;;
    esac
    if ! wget -q -O /dev/null --timeout=5 "${root_url}" 2>/dev/null; then
      return 1
    fi
    return 0
  fi
  cid="$(dc ps -q nginx 2>/dev/null | head -n 1 || true)"
  [ -n "${cid}" ] || return 1
  status="$(docker inspect -f '{{if .State.Health}}{{.State.Health.Status}}{{else}}{{.State.Status}}{{end}}' "${cid}" 2>/dev/null || true)"
  [ "${status}" = "healthy" ] && return 0
  return 1
}

refresh_nginx() {
  local version="$1"
  log "重新创建 nginx 以刷新上游容器地址..."
  dc_with_version "${version}" up -d --no-build --force-recreate --no-deps nginx
}

wait_for_health() {
  local timeout="${1:-${HEALTH_TIMEOUT_SECONDS}}"
  local deadline=$(( $(date +%s) + timeout ))
  local backend_cid backend_state backend_health
  log "等待服务健康检查（最长 ${timeout}s）..."
  while [ "$(date +%s)" -lt "${deadline}" ]; do
    if database_healthy && backend_healthy && nginx_healthy; then
      log "服务健康检查通过"
      return 0
    fi
    backend_cid="$(dc ps -q backend 2>/dev/null | head -n 1 || true)"
    if [ -n "${backend_cid}" ]; then
      backend_state="$(docker inspect -f '{{.State.Status}}' "${backend_cid}" 2>/dev/null || true)"
      if [ "${backend_state}" = "exited" ] || [ "${backend_state}" = "dead" ]; then
        error "backend 容器已退出（状态: ${backend_state}）"
        return 1
      fi
      backend_health="$(docker inspect -f '{{if .State.Health}}{{.State.Health.Status}}{{else}}{{.State.Status}}{{end}}' "${backend_cid}" 2>/dev/null || true)"
      if [ "${backend_health}" = "unhealthy" ]; then
        error "backend 容器健康检查失败（unhealthy）"
        return 1
      fi
    fi
    sleep "${HEALTH_POLL_INTERVAL_SECONDS}"
  done
  error "等待服务健康检查超时（${timeout}s）"
  return 1
}

verify_storage_unchanged() {
  local old_db_id="$1"
  local old_volume="$2"
  local old_volume_created="$3"
  local current_db_cid new_db_id new_volume new_volume_created
  if is_external_db; then
    log "外部数据库模式：跳过 database 容器与 PostgreSQL 数据卷校验"
    return 0
  fi
  current_db_cid="$(get_db_container)"
  new_db_id=""
  if [ -n "${current_db_cid}" ]; then
    new_db_id="$(docker inspect -f '{{.Id}}' "${current_db_cid}" 2>/dev/null || true)"
  fi
  if [ -z "${new_db_id}" ] || [ "${new_db_id}" != "${old_db_id}" ]; then
    error "数据库容器 ID 发生变化（旧: ${old_db_id}，新: ${new_db_id:-<missing>}）"
    return 1
  fi
  new_volume="$(get_postgres_volume "${current_db_cid}")"
  new_volume_created="$(get_volume_created_at "${new_volume}")"
  if [ "${new_volume}" != "${old_volume}" ] || [ "${new_volume_created}" != "${old_volume_created}" ]; then
    error "PostgreSQL 数据卷发生变化（旧: ${old_volume} / ${old_volume_created}，新: ${new_volume} / ${new_volume_created}）"
    return 1
  fi
  log "数据存储校验通过：db 容器 ID、postgres 卷名与 CreatedAt 未变"
  return 0
}

backup_all() {
  local backup_dir="$1"
  mkdir -p "${backup_dir}/docker"
  cp -p .env "${backup_dir}/.env"
  cp -p docker-compose.yml "${backup_dir}/docker-compose.yml"
  if [ -d docker/nginx ]; then
    cp -a docker/nginx "${backup_dir}/docker/nginx"
  fi
  log "正在备份数据库到 ${backup_dir}/dump.sql.gz ..."
  if is_external_db; then
    log "检测到外部数据库模式，按 SMART_RESUME_DB_URL 使用 pg_dump 备份 ..."
    if ! external_pg_tool pg_dump --clean --if-exists 2>"${backup_dir}/pg_dump.stderr" | gzip > "${backup_dir}/dump.sql.gz"; then
      error "外部数据库备份失败：$(cat "${backup_dir}/pg_dump.stderr" 2>/dev/null || true)"
      return 1
    fi
  else
    if ! dc exec -T database sh -c 'pg_dump --clean --if-exists -U "$POSTGRES_USER" -d "$POSTGRES_DB"' 2>"${backup_dir}/pg_dump.stderr" | gzip > "${backup_dir}/dump.sql.gz"; then
      error "数据库备份失败：$(cat "${backup_dir}/pg_dump.stderr" 2>/dev/null || true)"
      return 1
    fi
  fi
  if [ ! -s "${backup_dir}/dump.sql.gz" ]; then
    error "数据库备份文件为空"
    return 1
  fi
  if command -v gzip >/dev/null 2>&1 && ! gzip -t "${backup_dir}/dump.sql.gz" 2>/dev/null; then
    error "数据库备份文件校验失败"
    return 1
  fi
  rm -f "${backup_dir}/pg_dump.stderr"
  log "备份完成：${backup_dir}"
  return 0
}

set_app_version() {
  local new_version="$1"
  local tmp_file=".env.update.tmp"
  if grep -qE '^[[:space:]]*APP_VERSION=' .env; then
    sed "s/^[[:space:]]*APP_VERSION=.*/APP_VERSION=${new_version}/" .env > "${tmp_file}"
    cat "${tmp_file}" > .env
    rm -f "${tmp_file}"
  else
    if [ -s .env ] && [ "$(tail -c 1 .env | wc -l)" -eq 0 ]; then
      printf '\n' >> .env
    fi
    printf 'APP_VERSION=%s\n' "${new_version}" >> .env
  fi
}

prune_backups() {
  local old count=0
  while IFS= read -r old; do
    [ -n "${old}" ] || continue
    count=$((count + 1))
    if [ "${count}" -gt "${KEEP_BACKUPS}" ]; then
      log "清理旧备份：${old}"
      rm -rf "${old}"
    fi
  done < <(ls -1dt "${BACKUP_ROOT}"/pre-v* 2>/dev/null || true)
}

rollback_to_old_version() {
  local old_version="$1"
  local backup_dir="$2"
  local failure_reason="$3"
  local started_at="$4"
  local request_id="$5"
  local image_registry backend_image frontend_image

  log "开始回滚到旧版本 ${old_version} ..."
  write_status "rolling_back" "${TAG}" "${old_version}" "更新失败，正在回滚：${failure_reason}" "${started_at}" "" "${request_id}"

  if [ -f "${backup_dir}/.env" ]; then
    cp -p "${backup_dir}/.env" .env
  else
    set_app_version "${old_version}"
  fi

  image_registry="$(get_env_value IMAGE_REGISTRY ghcr.io)"
  backend_image="${image_registry}/ortony/smart-resume-backend:${old_version}"
  frontend_image="${image_registry}/ortony/smart-resume-frontend:${old_version}"
  if ! docker image inspect "${backend_image}" >/dev/null 2>&1 || ! docker image inspect "${frontend_image}" >/dev/null 2>&1; then
    log "旧版本镜像本地不存在，尝试拉取 ${old_version} ..."
    if ! dc_with_version "${old_version}" pull backend frontend; then
      warn "拉取旧版本镜像失败，将尝试使用本地现有镜像启动"
    fi
  fi

  if dc_with_version "${old_version}" up -d --no-build \
    && dc_with_version "${old_version}" up -d --no-build --force-recreate --no-deps nginx; then
    if wait_for_health "${HEALTH_TIMEOUT_SECONDS}"; then
      if [ -n "${DB_CONTAINER_AT_START}" ] && verify_storage_unchanged "${DB_CONTAINER_AT_START}" "${PG_VOLUME_AT_START}" "${PG_VOLUME_CREATED_AT_START}"; then
        log "回滚成功，服务已恢复到 ${old_version}"
        write_status "rolled_back" "${TAG}" "${old_version}" "更新到 ${TAG} 失败并已回滚到 ${old_version}：${failure_reason}（备份目录：${backup_dir}）" "${started_at}" "$(iso_now)" "${request_id}"
        return 0
      fi
    fi
  fi
  error "回滚失败，请人工检查服务日志；备份目录：${backup_dir}"
  write_status "failed" "${TAG}" "${old_version}" "更新到 ${TAG} 失败，回滚到 ${old_version} 也失败：${failure_reason}（备份目录：${backup_dir}）" "${started_at}" "$(iso_now)" "${request_id}"
  return 1
}

run_update() {
  local started_at request_id old_version db_container backup_dir timestamp
  local failure_reason=""

  preflight_common
  load_runtime_ports
  validate_tag "${TAG}"
  acquire_lock

  started_at="$(iso_now)"
  request_id="${UPDATE_REQUEST_ID:-}"
  if [ -z "${request_id}" ] && [ -f "${STATE_DIR}/request.json" ]; then
    request_id="$(read_json_field "${STATE_DIR}/request.json" requestId)"
  fi
  old_version="$(get_env_value APP_VERSION "${DEFAULT_APP_VERSION}")"
  if [[ ! "${old_version}" =~ ^v[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
    if [[ "${old_version}" =~ ^[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
      old_version="v${old_version}"
    else
      error "当前 .env 中的 APP_VERSION 格式无效: '${old_version}'（应形如 v1.3.4）"
      write_status "failed" "${TAG}" "" "当前 APP_VERSION 格式无效: ${old_version}" "${started_at}" "$(iso_now)" "${request_id}"
      exit 1
    fi
  fi
  log "开始更新：${old_version} -> ${TAG}（requestId: ${request_id:-<none>}）"

  if is_external_db; then
    # Non-empty sentinel keeps the existing rollback guard path enabled; verify_storage_unchanged
    # returns immediately for external databases.
    DB_CONTAINER_AT_START="external"
    PG_VOLUME_AT_START=""
    PG_VOLUME_CREATED_AT_START=""
    log "检测到外部数据库模式：跳过 database 容器与 PostgreSQL 数据卷校验"
  else
    db_container="$(get_db_container)"
    if [ -z "${db_container}" ]; then
      error "未找到 database 容器，请确认服务已启动且当前目录为正确部署目录（或已在 .env 的 SMART_RESUME_DB_URL 配置外部数据库）"
      write_status "failed" "${TAG}" "${old_version}" "未找到 database 容器" "${started_at}" "$(iso_now)" "${request_id}"
      exit 1
    fi
    DB_CONTAINER_AT_START="$(docker inspect -f '{{.Id}}' "${db_container}" 2>/dev/null || true)"
    PG_VOLUME_AT_START="$(get_postgres_volume "${db_container}")"
    PG_VOLUME_CREATED_AT_START="$(get_volume_created_at "${PG_VOLUME_AT_START}")"
    log "数据库容器: ${DB_CONTAINER_AT_START}"
    log "PostgreSQL 数据卷: ${PG_VOLUME_AT_START}（CreatedAt: ${PG_VOLUME_CREATED_AT_START}）"
  fi

  timestamp="$(date -u +%Y%m%d-%H%M%S)"
  backup_dir="${BACKUP_ROOT}/pre-${TAG}-${timestamp}"
  write_status "backing_up" "${TAG}" "${old_version}" "正在备份配置与数据库到 ${backup_dir}" "${started_at}" "" "${request_id}"
  if ! backup_all "${backup_dir}"; then
    write_status "failed" "${TAG}" "${old_version}" "备份失败，已中止更新（不会修改现有服务与数据）" "${started_at}" "$(iso_now)" "${request_id}"
    exit 1
  fi

  if [ "${NO_PULL}" -eq 0 ]; then
    write_status "pulling" "${TAG}" "${old_version}" "正在拉取镜像 ${TAG}" "${started_at}" "" "${request_id}"
    if ! dc_with_version "${TAG}" pull backend frontend; then
      failure_reason="拉取镜像 ${TAG} 失败"
      rollback_to_old_version "${old_version}" "${backup_dir}" "${failure_reason}" "${started_at}" "${request_id}"
      exit 1
    fi
  else
    log "已指定 --no-pull，跳过镜像拉取"
  fi

  write_status "switching" "${TAG}" "${old_version}" "正在切换 .env 中的 APP_VERSION 并启动 ${TAG}" "${started_at}" "" "${request_id}"
  set_app_version "${TAG}"
  if ! dc_with_version "${TAG}" up -d --no-build; then
    failure_reason="docker compose up -d --no-build 失败"
    rollback_to_old_version "${old_version}" "${backup_dir}" "${failure_reason}" "${started_at}" "${request_id}"
    exit 1
  fi
  if ! refresh_nginx "${TAG}"; then
    failure_reason="重建 nginx 刷新上游失败"
    rollback_to_old_version "${old_version}" "${backup_dir}" "${failure_reason}" "${started_at}" "${request_id}"
    exit 1
  fi

  write_status "verifying" "${TAG}" "${old_version}" "正在验证服务健康与数据卷未变化" "${started_at}" "" "${request_id}"
  if ! wait_for_health "${HEALTH_TIMEOUT_SECONDS}"; then
    failure_reason="新版本健康检查失败"
    rollback_to_old_version "${old_version}" "${backup_dir}" "${failure_reason}" "${started_at}" "${request_id}"
    exit 1
  fi
  if ! verify_storage_unchanged "${DB_CONTAINER_AT_START}" "${PG_VOLUME_AT_START}" "${PG_VOLUME_CREATED_AT_START}"; then
    failure_reason="数据库容器或 PostgreSQL 数据卷发生变化"
    rollback_to_old_version "${old_version}" "${backup_dir}" "${failure_reason}" "${started_at}" "${request_id}"
    exit 1
  fi

  write_status "succeeded" "${TAG}" "${old_version}" "已成功更新到 ${TAG}（备份目录：${backup_dir}）" "${started_at}" "$(iso_now)" "${request_id}"
  log "更新完成：${old_version} -> ${TAG}，备份保留在 ${backup_dir}"
  prune_backups
  exit 0
}

run_restore_db() {
  local dump_file="$1"
  local started_at current_version db_container backup_file restore_ok
  local db_container_id volume_name volume_created

  preflight_common
  load_runtime_ports
  if [ ! -f "${dump_file}" ]; then
    error "dump 文件不存在: ${dump_file}"
    exit 1
  fi
  if ! gzip -t "${dump_file}" 2>/dev/null; then
    error "dump 文件不是有效的 gzip 文件: ${dump_file}"
    exit 1
  fi

  if [ "${ASSUME_YES}" -ne 1 ]; then
    if [ -t 0 ]; then
      warn "恢复数据库会覆盖当前数据库内容（恢复前会先备份当前数据库到 backup/pre-restore-*.sql.gz）"
      read -r -p "输入 yes 确认继续: " confirm_value
      if [ "${confirm_value}" != "yes" ]; then
        error "已取消数据库恢复"
        exit 1
      fi
    else
      error "非交互模式执行 --restore-db 需要 --yes 确认"
      exit 1
    fi
  fi

  acquire_lock
  started_at="$(iso_now)"
  current_version="$(get_env_value APP_VERSION "${DEFAULT_APP_VERSION}")"
  if is_external_db; then
    db_container="external"
    db_container_id=""
    volume_name=""
    volume_created=""
    log "检测到外部数据库模式：通过连接串执行 pg_dump / psql（不依赖 database 容器）"
  else
    db_container="$(get_db_container)"
    if [ -z "${db_container}" ]; then
      error "未找到 database 容器，无法恢复数据库（或已在 .env 的 SMART_RESUME_DB_URL 配置外部数据库）"
      exit 1
    fi
    db_container_id="$(docker inspect -f '{{.Id}}' "${db_container}" 2>/dev/null || true)"
    volume_name="$(get_postgres_volume "${db_container}")"
    volume_created="$(get_volume_created_at "${volume_name}")"
  fi

  mkdir -p "${BACKUP_ROOT}"
  backup_file="${BACKUP_ROOT}/pre-restore-$(date -u +%Y%m%d-%H%M%S).sql.gz"
  log "备份当前数据库到 ${backup_file} ..."
  if is_external_db; then
    if ! external_pg_tool pg_dump --clean --if-exists 2>"${BACKUP_ROOT}/pre_restore.stderr" | gzip > "${backup_file}"; then
      error "备份当前外部数据库失败，中止恢复：$(cat "${BACKUP_ROOT}/pre_restore.stderr" 2>/dev/null || true)"
      rm -f "${backup_file}" "${BACKUP_ROOT}/pre_restore.stderr"
      write_status "failed" "${current_version}" "${current_version}" "恢复前备份数据库失败，已中止" "${started_at}" "$(iso_now)" ""
      exit 1
    fi
  else
    if ! dc exec -T database sh -c 'pg_dump --clean --if-exists -U "$POSTGRES_USER" -d "$POSTGRES_DB"' 2>"${BACKUP_ROOT}/pre_restore.stderr" | gzip > "${backup_file}"; then
      error "备份当前数据库失败，中止恢复：$(cat "${BACKUP_ROOT}/pre_restore.stderr" 2>/dev/null || true)"
      rm -f "${backup_file}" "${BACKUP_ROOT}/pre_restore.stderr"
      write_status "failed" "${current_version}" "${current_version}" "恢复前备份数据库失败，已中止" "${started_at}" "$(iso_now)" ""
      exit 1
    fi
  fi
  rm -f "${BACKUP_ROOT}/pre_restore.stderr"
  if [ ! -s "${backup_file}" ] || ! gzip -t "${backup_file}" 2>/dev/null; then
    error "恢复前备份文件为空或损坏，中止恢复"
    exit 1
  fi

  write_status "switching" "${current_version}" "${current_version}" "正在停止 backend 并恢复数据库" "${started_at}" "" ""
  log "停止 backend 服务..."
  if ! dc stop backend >/dev/null; then
    error "停止 backend 失败，中止数据库恢复"
    exit 1
  fi

  log "正在从 ${dump_file} 恢复数据库..."
  if is_external_db; then
    restore_ok=1
    if ! gunzip -c "${dump_file}" | external_pg_tool psql -v ON_ERROR_STOP=1 >/dev/null 2>"${BACKUP_ROOT}/restore.stderr"; then
      restore_ok=0
    fi
  else
    restore_ok=1
    if ! gunzip -c "${dump_file}" | dc exec -T database sh -c 'psql -v ON_ERROR_STOP=1 -U "$POSTGRES_USER" -d "$POSTGRES_DB"' >/dev/null 2>"${BACKUP_ROOT}/restore.stderr"; then
      restore_ok=0
    fi
  fi
  if [ "${restore_ok}" -ne 1 ]; then
    error "数据库恢复失败：$(tail -n 20 "${BACKUP_ROOT}/restore.stderr" 2>/dev/null || true)"
    error "恢复前的数据库备份保留在：${backup_file}"
    log "重新启动 backend 服务..."
    dc up -d --no-build backend >/dev/null 2>&1 || true
    write_status "failed" "${current_version}" "${current_version}" "从 ${dump_file} 恢复数据库失败（恢复前备份：${backup_file}）" "${started_at}" "$(iso_now)" ""
    exit 1
  fi
  rm -f "${BACKUP_ROOT}/restore.stderr"

  log "数据库恢复完成，重新启动 backend 并验证健康..."
  dc up -d --no-build backend >/dev/null 2>&1 || true
  if wait_for_health "${HEALTH_TIMEOUT_SECONDS}" && verify_storage_unchanged "${db_container_id}" "${volume_name}" "${volume_created}"; then
    log "数据库恢复成功（恢复前备份：${backup_file}）"
    write_status "succeeded" "${current_version}" "${current_version}" "已从 ${dump_file} 恢复数据库（恢复前备份：${backup_file}）" "${started_at}" "$(iso_now)" ""
    exit 0
  fi
  error "数据库已恢复但服务健康检查失败，请检查容器日志；恢复前备份：${backup_file}"
  write_status "failed" "${current_version}" "${current_version}" "数据库已恢复但健康检查失败（恢复前备份：${backup_file}）" "${started_at}" "$(iso_now)" ""
  exit 1
}

main() {
  parse_args "$@"

  if [ -n "${RESTORE_DB}" ]; then
    if [ -n "${TAG}" ]; then
      die_usage "--restore-db 不能与版本标签同时使用"
    fi
    run_restore_db "${RESTORE_DB}"
    exit $?
  fi

  preflight_common
  if [ -z "${TAG}" ]; then
    log "未指定版本标签，正在从 GitHub 获取最新 Release ..."
    TAG="$(find_latest_tag || true)"
    if [ -z "${TAG}" ]; then
      error "无法获取最新 Release 标签，请检查网络或手动指定 tag（如 ./update.sh v1.4.0）"
      exit 1
    fi
    log "最新 Release 标签：${TAG}"
  fi
  validate_tag "${TAG}"
  run_update
}

main "$@"
