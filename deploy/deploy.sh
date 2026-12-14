#!/usr/bin/env bash
# 过关 Preflight 一键部署脚本（在服务器上执行）
# 用途：解压前端、重启后端、reload nginx、健康检查，失败则回滚
set -euo pipefail

APP_NAME="preflight"
APP_DIR="/opt/preflight"
WEB_DIR="/var/www/preflight"
JAR="$APP_DIR/app.jar"
BACKUP="$APP_DIR/backup"
PORT=8083
PUBLIC_PORT=1003

log() { echo "[$(date '+%H:%M:%S')] $*"; }

log "=== 1. 准备目录 ==="
mkdir -p "$APP_DIR" "$WEB_DIR" "$BACKUP" "$APP_DIR/data/workspace"

log "=== 2. 备份上一版 jar ==="
if [ -f "$JAR" ]; then
  cp -f "$JAR" "$BACKUP/app-$(date +%Y%m%d%H%M%S).jar"
  # 只保留最近 5 个备份
  ls -t "$BACKUP"/app-*.jar 2>/dev/null | tail -n +6 | xargs -r rm -f
  log "已备份"
else
  log "首次部署，无旧版本"
fi

log "=== 3. 部署后端 ==="
if [ -f /tmp/preflight/app.jar ]; then
  cp -f /tmp/preflight/app.jar "$JAR"
else
  log "错误：/tmp/preflight/app.jar 不存在"
  exit 1
fi

log "=== 4. 部署前端 ==="
if [ -f /tmp/preflight/dist.tar.gz ]; then
  rm -rf "$WEB_DIR"/*
  tar -xzf /tmp/preflight/dist.tar.gz -C "$WEB_DIR"
  log "前端已解压到 $WEB_DIR"
else
  log "警告：未找到 dist.tar.gz，跳过前端更新"
fi

log "=== 5. 重启后端服务 ==="
systemctl restart "$APP_NAME"

log "=== 6. 等待健康检查 ==="
for i in $(seq 1 30); do
  if curl -fsS "http://127.0.0.1:$PORT/api/health" >/dev/null 2>&1; then
    log "健康检查通过（第 ${i} 次）"
    break
  fi
  if [ "$i" -eq 30 ]; then
    log "健康检查失败，开始回滚"
    LATEST=$(ls -t "$BACKUP"/app-*.jar 2>/dev/null | head -1 || true)
    if [ -n "$LATEST" ]; then
      cp -f "$LATEST" "$JAR"
      systemctl restart "$APP_NAME"
      log "已回滚到 $LATEST"
    fi
    exit 1
  fi
  sleep 2
done

log "=== 7. reload nginx ==="
nginx -t && systemctl reload nginx

log "=== 8. 公网自检 ==="
curl -fsS -o /dev/null -w "外网状态码: %{http_code}\n" "http://127.0.0.1:$PUBLIC_PORT/" || true

log "=== 部署完成 ==="
log "访问: http://<服务器IP>:$PUBLIC_PORT"
log "日志: journalctl -u $APP_NAME -f"
