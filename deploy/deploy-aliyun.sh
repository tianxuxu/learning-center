#!/usr/bin/env bash
# =============================================================================
# learn-agent 一键部署脚本（阿里云 轻量应用服务器 / ECS · 方案A 极简最省）
# =============================================================================
# 作用：本地构建前后端 -> scp 上传到服务器 -> 重启 systemd 后端 + reload Nginx
#
# ⚠️ 这是【模板】。默认带安全护栏，不会直接执行真实部署：
#    - 必须先把下面的 SERVER_IP 等变量填成你的真实值；
#    - 必须以 `--confirm` 参数运行（例如：./deploy-aliyun.sh --confirm）；
#    否则脚本只做“演练（dry-run）”，仅打印将要执行的命令，不实际上传/重启。
#
# 对应文档：docs/DEPLOY-aliyun.md
# =============================================================================

set -euo pipefail

# -----------------------------------------------------------------------------
# 1. 配置区（请按需修改）
# -----------------------------------------------------------------------------
SERVER_IP="<FILL_ME_服务器公网IP>"      # 例如 47.xx.xx.xx
SSH_USER="root"                          # 登录用户（建议改非 root 并配 sudo）
SSH_PORT="22"                            # SSH 端口

# 服务器上的目标路径（与 docs/DEPLOY-aliyun.md 保持一致）
REMOTE_JAR_PATH="/opt/learn-agent/app.jar"      # 后端 jar 落点
REMOTE_WEB_DIR="/var/www/learn-agent"            # 前端静态目录
SYSTEMD_SERVICE="learn-agent"                    # systemd 服务名

# 本地项目目录（脚本默认位于 项目根/deploy/ 下）
SCRIPT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
PROJECT_ROOT="$(cd "${SCRIPT_DIR}/.." && pwd)"
FRONTEND_DIR="${PROJECT_ROOT}/frontend"
BACKEND_DIR="${PROJECT_ROOT}/backend"

# -----------------------------------------------------------------------------
# 2. 安全护栏：默认 dry-run，需 --confirm 才真正执行
# -----------------------------------------------------------------------------
CONFIRM="false"
[[ "${1:-}" == "--confirm" ]] && CONFIRM="true"

log()  { printf '\033[0;36m[deploy]\033[0m %s\n' "$*"; }
warn() { printf '\033[0;33m[warn]\033[0m %s\n'  "$*"; }
die()  { printf '\033[0;31m[error]\033[0m %s\n' "$*" >&2; exit 1; }

# 包裹真实有副作用的命令：dry-run 时只打印
run() {
  if [[ "${CONFIRM}" == "true" ]]; then
    log "执行: $*"
    "$@"
  else
    warn "[dry-run] 将执行: $*"
  fi
}

# -----------------------------------------------------------------------------
# 3. 前置校验
# -----------------------------------------------------------------------------
if [[ "${SERVER_IP}" == "<FILL_ME_"* ]]; then
  die "请先在脚本顶部填写 SERVER_IP 等变量后再运行。"
fi

command -v npm >/dev/null || die "未找到 npm，请先安装 Node.js。"
command -v mvn >/dev/null || die "未找到 mvn，请先安装 Maven。"
command -v scp >/dev/null || die "未找到 scp。"

if [[ "${CONFIRM}" != "true" ]]; then
  warn "当前为【演练模式 dry-run】，不会真正上传或重启服务。"
  warn "确认无误后，使用：  $0 --confirm   进行真实部署。"
fi

# -----------------------------------------------------------------------------
# 4. 构建前端（产出 dist/）
# -----------------------------------------------------------------------------
log "构建前端 ..."
if [[ -d "${FRONTEND_DIR}" ]]; then
  ( cd "${FRONTEND_DIR}" && npm ci && npm run build )
else
  warn "未找到 frontend 目录（${FRONTEND_DIR}），跳过前端构建。"
fi

# -----------------------------------------------------------------------------
# 5. 构建后端（产出 target/*.jar）
# -----------------------------------------------------------------------------
log "构建后端 ..."
[[ -d "${BACKEND_DIR}" ]] || die "未找到 backend 目录：${BACKEND_DIR}"
( cd "${BACKEND_DIR}" && mvn clean package -DskipTests )

# 定位生成的 jar（排除 *-sources/-plain 等）
JAR_FILE="$(ls -1 "${BACKEND_DIR}"/target/*.jar 2>/dev/null | grep -vE '(sources|javadoc|plain)\.jar$' | head -n1 || true)"
[[ -n "${JAR_FILE}" ]] || die "未在 ${BACKEND_DIR}/target 找到可执行 jar。"
log "后端 jar: ${JAR_FILE}"

# -----------------------------------------------------------------------------
# 6. 上传 + 重启
# -----------------------------------------------------------------------------
SSH="ssh -p ${SSH_PORT} ${SSH_USER}@${SERVER_IP}"

log "上传后端 jar ..."
run scp -P "${SSH_PORT}" "${JAR_FILE}" "${SSH_USER}@${SERVER_IP}:${REMOTE_JAR_PATH}"

if [[ -d "${FRONTEND_DIR}/dist" ]]; then
  log "上传前端 dist ..."
  # 注意：此处用 shell 通配，dry-run 下仅打印
  run bash -c "scp -P '${SSH_PORT}' -r '${FRONTEND_DIR}/dist/'* '${SSH_USER}@${SERVER_IP}:${REMOTE_WEB_DIR}/'"
fi

log "重启后端服务并 reload Nginx ..."
run bash -c "${SSH} 'sudo systemctl restart ${SYSTEMD_SERVICE} && sudo nginx -t && sudo systemctl reload nginx'"

# -----------------------------------------------------------------------------
# 7. 收尾
# -----------------------------------------------------------------------------
if [[ "${CONFIRM}" == "true" ]]; then
  log "部署完成。可通过 http(s)://${SERVER_IP}/ 访问，查看日志：journalctl -u ${SYSTEMD_SERVICE} -f"
else
  warn "演练结束。以上为将要执行的操作，未做任何真实改动。"
fi
