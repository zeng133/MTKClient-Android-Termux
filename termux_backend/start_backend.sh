#!/data/data/com.termux/files/usr/bin/bash
set -eu
APP_DIR="$HOME/mtkclient-gui"
BACKEND="$APP_DIR/backend.py"
PYTHON="$HOME/mtk-venv/bin/python"
PIDFILE="$APP_DIR/backend.pid"
mkdir -p "$APP_DIR" "$HOME/.config/mtkclient-gui" "$HOME/mtk-backup"
if [ ! -f "$BACKEND" ]; then
  echo "未找到 $BACKEND。请先安装 backend.py。" >&2
  exit 1
fi
if [ ! -x "$PYTHON" ]; then
  echo "未找到虚拟环境 Python：$PYTHON" >&2
  exit 1
fi
if [ -f "$PIDFILE" ] && kill -0 "$(cat "$PIDFILE")" 2>/dev/null; then
  echo "后端已经运行，PID=$(cat "$PIDFILE")"
else
  nohup "$PYTHON" -u "$BACKEND" >/dev/null 2>&1 </dev/null &
  echo $! > "$PIDFILE"
  sleep 1
  if ! kill -0 "$(cat "$PIDFILE")" 2>/dev/null; then
    rm -f "$PIDFILE"
    echo "后端启动失败。请手动运行：$PYTHON -u $BACKEND" >&2
    exit 1
  fi
  echo "后端已启动，PID=$(cat "$PIDFILE")"
fi
TOKEN_FILE="$HOME/.config/mtkclient-gui/token"
if [ -f "$TOKEN_FILE" ]; then
  echo "访问令牌（复制到 App）："
  cat "$TOKEN_FILE"
fi
