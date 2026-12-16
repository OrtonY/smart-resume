#!/usr/bin/env bash
#
# Smart Resume 主机侧 updater
# 用法: ./updater/updater.sh [--once] [--no-pull]
#
# 读取 update-state/request.json，调用 ./update.sh <version> 执行更新，
# 记录 backup/updater.log，并在更新结束后清理 request.json。

set -uo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"
cd "${ROOT_DIR}" || exit 1

STATE_DIR="update-state"
REQUEST_FILE="${STATE_DIR}/request.json"
STATUS_FILE="${STATE_DIR}/status.json"
LOCK_DIR="${STATE_DIR}/update.lock"
LOG_DIR="backup"
LOG_FILE="${LOG_DIR}/updater.log"

ONCE=0
NO_PULL=0

usage() {
  cat <<'EOF'
用法:
  ./updater/updater.sh [--once] [--no-pull]

参数:
  --once      只处理一次请求后退出（systemd timer 与 cron 使用）
  --no-pull   透传给 update.sh，跳过镜像拉取
  -h, --help  显示本帮助

不带 --once 时每 10 秒轮询一次 update-state/request.json。
EOF
}

while [ $# -gt 0 ]; do
  case "$1" in
    --once) ONCE=1 ;;
    --no-pull) NO_PULL=1 ;;
    -h|--help) usage; exit 0 ;;
    *) echo "Unknown option: $1" >&2; usage; exit 2 ;;
  esac
  shift
done

mkdir -p "${LOG_DIR}" 2>/dev/null || true

log() {
  local line
  line="[$(date '+%Y-%m-%d %H:%M:%S')] $*"
  printf '%s\n' "${line}"
  printf '%s\n' "${line}" >> "${LOG_FILE}" 2>/dev/null || true
}

iso_now() {
  date -u +%Y-%m-%dT%H:%M:%SZ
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
  } > "${tmp_file}" && mv -f "${tmp_file}" "${STATUS_FILE}"
  chmod 644 "${STATUS_FILE}" 2>/dev/null || true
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

process_once() {
  local version request_id started_at exit_code status_state status_request_id
  local args=()

  [ -f "${REQUEST_FILE}" ] || return 0

  version="$(read_json_field "${REQUEST_FILE}" version)"
  request_id="$(read_json_field "${REQUEST_FILE}" requestId)"
  if ! [[ "${version}" =~ ^v[0-9]+\.[0-9]+\.[0-9]+$ ]]; then
    log "更新请求中的版本号无效: '${version:-<empty>}'，移除请求并记录失败状态"
    write_status "failed" "${version:-}" "" "更新请求版本号无效: ${version:-<empty>}" "$(iso_now)" "$(iso_now)" "${request_id}"
    rm -f "${REQUEST_FILE}"
    return 1
  fi

  if [ -d "${LOCK_DIR}" ]; then
    log "存在其他更新任务锁 ${LOCK_DIR}，保留请求等待下次处理"
    return 0
  fi

  if [ ! -x "./update.sh" ]; then
    log "未找到可执行的 ./update.sh（部署目录: ${ROOT_DIR}）"
    return 1
  fi

  log "开始处理更新请求: version=${version} requestId=${request_id:-<none>}"
  started_at="$(iso_now)"
  args=("${version}" "--yes")
  if [ "${NO_PULL}" -eq 1 ]; then
    args+=("--no-pull")
  fi

  UPDATE_REQUEST_ID="${request_id}" ./update.sh "${args[@]}"
  exit_code=$?
  log "update.sh 退出码: ${exit_code}"

  if [ "${exit_code}" -eq 3 ]; then
    log "update.sh 报告锁冲突，保留请求等待下次处理"
    return 0
  fi

  status_state="$(read_json_field "${STATUS_FILE}" state)"
  status_request_id="$(read_json_field "${STATUS_FILE}" requestId)"
  if [ -n "${request_id}" ] && [ "${status_request_id}" != "${request_id}" ]; then
    log "status.json 未写入本次请求（requestId 不匹配：期望 ${request_id}，实际 ${status_request_id:-<empty>}），保留请求"
    return 1
  fi

  case "${status_state}" in
    succeeded|failed|rolled_back)
      rm -f "${REQUEST_FILE}"
      log "更新请求处理结束，最终状态: ${status_state}，已清理 ${REQUEST_FILE}"
      ;;
    *)
      log "更新未到达终态（state=${status_state:-unknown}），保留 ${REQUEST_FILE} 以便排查"
      ;;
  esac

  if [ "${exit_code}" -ne 0 ]; then
    return 1
  fi
  return 0
}

if [ "${ONCE}" -eq 1 ]; then
  process_once
  exit $?
fi

while true; do
  process_once || true
  sleep 10
done
