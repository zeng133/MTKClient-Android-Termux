#!/data/data/com.termux/files/usr/bin/bash
set -eu
PIDFILE="$HOME/mtkclient-gui/backend.pid"
if [ ! -f "$PIDFILE" ]; then
  echo "未找到后端 PID 文件。"
  exit 0
fi
PID="$(cat "$PIDFILE")"
if kill -0 "$PID" 2>/dev/null; then
  kill "$PID"
  echo "已停止后端，PID=$PID"
else
  echo "后端进程已不存在。"
fi
rm -f "$PIDFILE"
