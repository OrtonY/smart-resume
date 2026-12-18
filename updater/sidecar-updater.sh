#!/usr/bin/env bash
#
# Smart Resume 容器侧 updater sidecar
#
# 由 docker-compose.yml 的 updater 服务启动，运行在官方 updater 镜像内：
#   - 挂载 ./:/deploy（宿主部署目录）与 /var/run/docker.sock
#   - 创建 update-state 并写入 updater.installed 标记（后端据此进入 updater 模式）
#   - 轮询 update-state/request.json
#   - 检测到请求后启动独立的一次性助手容器：把宿主部署目录按相同绝对路径挂载，
#     复用宿主目录中的 updater/updater.sh --once（即 update.sh 的安全更新流程）
#
# 助手容器独立于 sidecar，更新过程中即使 sidecar 被 Compose 重建也不会中断更新。

set -uo pipefail

MOUNT_DIR="${SMART_RESUME_UPDATER_MOUNT_DIR:-/deploy}"
STATE_DIR="${MOUNT_DIR}/update-state"
REQUEST_FILE="${STATE_DIR}/request.json"
LOCK_DIR="${STATE_DIR}/update.lock"
MARKER_FILE="${STATE_DIR}/updater.installed"
DOCKER_SOCKET="${SMART_RESUME_UPDATER_DOCKER_SOCKET:-/var/run/docker.sock}"
POLL_INTERVAL_SECONDS="${SMART_RESUME_UPDATER_POLL_SECONDS:-2}"

SELF_ID="$(hostname)"
HOST_DEPLOY_DIR=""
PROJECT_NAME=""
SELF_IMAGE=""

log() {
  printf '[%s] [updater-sidecar] %s\n' "$(date '+%Y-%m-%d %H:%M:%S')" "$*"
}

inspect_self() {
  local info
  info="$(docker inspect --format '{{.Image}}|{{index .Config.Labels "com.docker.compose.project"}}' "${SELF_ID}" 2>/dev/null || true)"
  if [ -n "${info}" ] && [ "${info}" != "<no value>|<no value>" ]; then
    SELF_IMAGE="${info%%|*}"
    PROJECT_NAME="${info#*|}"
    if [ "${PROJECT_NAME}" = "<no value>" ]; then
      PROJECT_NAME=""
    fi
  fi

  HOST_DEPLOY_DIR="$(docker inspect --format '{{range .Mounts}}{{if eq .Destination "'"${MOUNT_DIR}"'"}}{{.Source}}{{end}}{{end}}' "${SELF_ID}" 2>/dev/null || true)"
  if [ -z "${PROJECT_NAME}" ] && [ -n "${HOST_DEPLOY_DIR}" ]; then
    PROJECT_NAME="$(basename "${HOST_DEPLOY_DIR}")"
  fi
}

resolve_host_metadata() {
  while true; do
    inspect_self
    if [ -n "${HOST_DEPLOY_DIR}" ] && [ -n "${SELF_IMAGE}" ] && [ -f "${MOUNT_DIR}/update.sh" ] && [ -f "${MOUNT_DIR}/updater/updater.sh" ]; then
      log "宿主机部署目录: ${HOST_DEPLOY_DIR}，Compose 项目: ${PROJECT_NAME:-<default>}"
      return 0
    fi
    log "等待 Docker socket / 部署目录就绪（mount=${HOST_DEPLOY_DIR:-<unknown>}, image=${SELF_IMAGE:-<unknown>}）..."
    sleep 2
  done
}

prepare_state_dir() {
  mkdir -p "${STATE_DIR}" "${MOUNT_DIR}/backup" 2>/dev/null || true
  # 后端容器以非 root 用户运行，需要可写 update-state 以提交 request.json。
  chmod 777 "${STATE_DIR}" 2>/dev/null || true
  touch "${MARKER_FILE}" 2>/dev/null || true
  chmod 644 "${MARKER_FILE}" 2>/dev/null || true
}

run_update_job() {
  local job_name="$1"
  local exit_code=0

  local docker_args=(
    run
    --rm
    --name "${job_name}"
    --add-host "host.docker.internal:host-gateway"
    --entrypoint /bin/bash
    -v "${DOCKER_SOCKET}:${DOCKER_SOCKET}"
    -v "${HOST_DEPLOY_DIR}:${HOST_DEPLOY_DIR}"
    -w "${HOST_DEPLOY_DIR}"
    -e "COMPOSE_PROJECT_NAME=${PROJECT_NAME}"
    -e "SMART_RESUME_UPDATE_HOST_DIR=${HOST_DEPLOY_DIR}"
    -e "SMART_RESUME_UPDATE_HEALTH_CHECK_HOST=host.docker.internal"
    "${SELF_IMAGE}"
    "${HOST_DEPLOY_DIR}/updater/updater.sh"
    --once
  )

  log "检测到更新请求，启动一次性更新作业容器 ${job_name}"
  docker "${docker_args[@]}"
  exit_code=$?
  log "更新作业容器 ${job_name} 退出码: ${exit_code}"
  return "${exit_code}"
}

main() {
  resolve_host_metadata
  prepare_state_dir

  log "updater sidecar 已启动，开始轮询 ${REQUEST_FILE}（间隔 ${POLL_INTERVAL_SECONDS}s）"

  while true; do
    prepare_state_dir
    if [ -f "${REQUEST_FILE}" ] && [ ! -d "${LOCK_DIR}" ]; then
      job_name="smart-resume-updater-job-$(date +%s)-${RANDOM:-0}"
      if ! run_update_job "${job_name}"; then
        sleep 5
      fi
    fi
    sleep "${POLL_INTERVAL_SECONDS}"
  done
}

main
