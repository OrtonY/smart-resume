#!/usr/bin/env bash
#
# 安装 Smart Resume 主机侧 updater 的 systemd timer
# 用法: sudo ./updater/install-systemd.sh [--dry-run]

set -euo pipefail

SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
ROOT_DIR="$(cd "${SCRIPT_DIR}/.." && pwd)"
UNIT_DIR="/etc/systemd/system"
SERVICE_NAME="smart-resume-updater.service"
TIMER_NAME="smart-resume-updater.timer"
DRY_RUN=0

usage() {
  cat <<'EOF'
用法:
  sudo ./updater/install-systemd.sh [--dry-run]

参数:
  --dry-run   只打印将要生成的 systemd unit 与执行步骤，不做任何修改
  -h, --help  显示本帮助

安装内容:
  - 生成 /etc/systemd/system/smart-resume-updater.service 与 .timer（每 30 秒检查一次请求）
  - 创建 update-state 目录并设置 777 权限，写入 update-state/updater.installed 标记
  - systemctl daemon-reload && systemctl enable --now smart-resume-updater.timer
EOF
}

while [ $# -gt 0 ]; do
  case "$1" in
    --dry-run) DRY_RUN=1 ;;
    -h|--help) usage; exit 0 ;;
    *) echo "Unknown option: $1" >&2; usage; exit 2 ;;
  esac
  shift
done

render_service() {
  cat <<EOF
[Unit]
Description=Smart Resume host updater
After=network-online.target docker.service
Wants=network-online.target

[Service]
Type=oneshot
WorkingDirectory=${ROOT_DIR}
ExecStart=${ROOT_DIR}/updater/updater.sh --once
EOF
}

render_timer() {
  cat <<EOF
[Unit]
Description=Smart Resume updater timer

[Timer]
OnBootSec=30s
OnUnitActiveSec=30s
AccuracySec=5s
Unit=${SERVICE_NAME}

[Install]
WantedBy=timers.target
EOF
}

if [ "${DRY_RUN}" -eq 1 ]; then
  echo "# 部署目录: ${ROOT_DIR}"
  echo "--- ${UNIT_DIR}/${SERVICE_NAME} ---"
  render_service
  echo "--- ${UNIT_DIR}/${TIMER_NAME} ---"
  render_timer
  echo "--- 安装步骤 ---"
  echo "chmod +x \"${ROOT_DIR}/updater/updater.sh\" \"${ROOT_DIR}/update.sh\""
  echo "mkdir -p \"${ROOT_DIR}/update-state\" && chmod 777 \"${ROOT_DIR}/update-state\""
  echo "touch \"${ROOT_DIR}/update-state/updater.installed\""
  echo "systemctl daemon-reload && systemctl enable --now ${TIMER_NAME}"
  exit 0
fi

if [ "$(id -u)" -ne 0 ]; then
  echo "ERROR: 请使用 root 权限运行（例如 sudo ./updater/install-systemd.sh），或先用 --dry-run 预览" >&2
  exit 1
fi

if ! command -v systemctl >/dev/null 2>&1; then
  echo "ERROR: 未找到 systemctl。无 systemd 的系统请改用 cron：" >&2
  echo "  * * * * * cd ${ROOT_DIR} && ./updater/updater.sh --once >> backup/updater.log 2>&1" >&2
  exit 1
fi

chmod +x "${ROOT_DIR}/updater/updater.sh" "${ROOT_DIR}/update.sh" 2>/dev/null || true
mkdir -p "${ROOT_DIR}/update-state"
chmod 777 "${ROOT_DIR}/update-state"
touch "${ROOT_DIR}/update-state/updater.installed"
chmod 644 "${ROOT_DIR}/update-state/updater.installed" 2>/dev/null || true

mkdir -p "${UNIT_DIR}"
render_service > "${UNIT_DIR}/${SERVICE_NAME}"
render_timer > "${UNIT_DIR}/${TIMER_NAME}"
chmod 644 "${UNIT_DIR}/${SERVICE_NAME}" "${UNIT_DIR}/${TIMER_NAME}"

systemctl daemon-reload
systemctl enable --now "${TIMER_NAME}"
echo "已安装并启动 ${TIMER_NAME}（部署目录: ${ROOT_DIR}）"
systemctl status --no-pager "${TIMER_NAME}" || true
