#!/data/data/com.termux/files/usr/bin/bash
set -eu

APP_DIR="$HOME/mtkclient-gui"
BACKEND="$APP_DIR/backend.py"
PYTHON="$HOME/mtk-venv/bin/python"
PIDFILE="$APP_DIR/backend.pid"
LOGFILE="$APP_DIR/backend.log"
HEALTH_URL="http://127.0.0.1:18765/health"

mkdir -p "$APP_DIR" "$HOME/.config/mtkclient-gui" "$HOME/mtk-backup"

if [ ! -f "$BACKEND" ]; then
  echo "未找到后端文件：$BACKEND" >&2
  echo "请先把仓库中的 termux_backend/backend.py 复制到 ~/mtkclient-gui/backend.py。" >&2
  exit 1
fi
if [ ! -x "$PYTHON" ]; then
  echo "未找到虚拟环境 Python：$PYTHON" >&2
  echo "请先确认 ~/mtk-venv 已安装并可执行。" >&2
  exit 1
fi
if [ ! -d "$HOME/mtkclient" ]; then
  echo "未找到原版 MTKClient：$HOME/mtkclient" >&2
  exit 1
fi
if [ ! -x /system/bin/su ]; then
  echo "未找到 /system/bin/su，请确认设备已获得 Root。" >&2
  exit 1
fi

backend_ready() {
  "$PYTHON" -c 'import json,sys,urllib.request; d=json.load(urllib.request.urlopen("http://127.0.0.1:18765/health", timeout=1)); sys.exit(0 if d.get("ok") and d.get("mtk_dir_ready") and d.get("python_ready") and d.get("su_ready") else 1)' >/dev/null 2>&1
}

# A healthy existing service wins over a stale/missing PID file.
if backend_ready; then
  echo "MTKClient 后端已经运行。"
else
  if [ -f "$PIDFILE" ]; then
    OLD_PID="$(cat "$PIDFILE" 2>/dev/null || true)"
    if [ -n "$OLD_PID" ] && kill -0 "$OLD_PID" 2>/dev/null; then
      CMDLINE="$(tr '\\000' ' ' < "/proc/$OLD_PID/cmdline" 2>/dev/null || true)"
      case "$CMDLINE" in
        *"$BACKEND"*) ;;
        *) rm -f "$PIDFILE" ;;
      esac
    else
      rm -f "$PIDFILE"
    fi
  fi

  echo "正在启动 MTKClient 后端..."
  nohup "$PYTHON" -u "$BACKEND" >>"$LOGFILE" 2>&1 </dev/null &
  BACKEND_PID=$!
  echo "$BACKEND_PID" > "$PIDFILE"

  READY=0
  for _ in $(seq 1 20); do
    if backend_ready; then
      READY=1
      break
    fi
    if ! kill -0 "$BACKEND_PID" 2>/dev/null; then
      break
    fi
    sleep 0.5
  done

  if [ "$READY" -ne 1 ]; then
    rm -f "$PIDFILE"
    echo "后端未能在 10 秒内通过健康检查。" >&2
    echo "最近的 backend.log：" >&2
    tail -n 40 "$LOGFILE" >&2 2>/dev/null || true
    exit 1
  fi
  echo "后端已启动，PID=$BACKEND_PID"
fi

TOKEN_FILE="$HOME/.config/mtkclient-gui/token"
if [ -f "$TOKEN_FILE" ]; then
  echo "访问令牌（复制到 App）："
  cat "$TOKEN_FILE"
else
  echo "未生成访问令牌：$TOKEN_FILE" >&2
  exit 1
fi
