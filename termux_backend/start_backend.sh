#!/data/data/com.termux/files/usr/bin/bash
set -eu

APP_DIR="$HOME/mtkclient-gui"
BACKEND="$APP_DIR/backend.py"
PYTHON="$HOME/mtk-venv/bin/python"
PIDFILE="$APP_DIR/backend.pid"
LOGFILE="$APP_DIR/backend.log"
HEALTH_URL="http://127.0.0.1:18765/health"

umask 077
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

# Find Magisk / KernelSU / APatch su locations rather than assuming one fixed path.
SU_BIN="${MTK_SU:-}"
if [ -z "$SU_BIN" ]; then
  for candidate in /system/bin/su /system/xbin/su /sbin/su /data/adb/ksu/bin/su /debug_ramdisk/su "${PREFIX:-/nonexistent}/bin/su"; do
    if [ -x "$candidate" ]; then
      SU_BIN="$candidate"
      break
    fi
  done
fi
if [ -z "$SU_BIN" ]; then
  SU_BIN="$(command -v su 2>/dev/null || true)"
fi
if [ -z "$SU_BIN" ] || [ ! -x "$SU_BIN" ]; then
  echo "找不到可执行的 su。请确认 Magisk / KernelSU / APatch 已安装，并允许 Termux 使用 Root。" >&2
  exit 1
fi
export MTK_SU="$SU_BIN"
if ! "$MTK_SU" -c 'id -u' 2>/dev/null | grep -qx '0'; then
  echo "Root 授权检查失败：$MTK_SU -c 'id -u' 未返回 0。请在 Root 管理器中允许 Termux。" >&2
  exit 1
fi

backend_ready() {
  "$PYTHON" -c 'import json,sys,urllib.request; d=json.load(urllib.request.urlopen("http://127.0.0.1:18765/health", timeout=1)); sys.exit(0 if d.get("ok") and d.get("mtk_dir_ready") and d.get("python_ready") and d.get("su_ready") else 1)' >/dev/null 2>&1
}

port_in_use() {
  "$PYTHON" -c 'import socket,sys; s=socket.socket(); s.settimeout(.25); r=s.connect_ex(("127.0.0.1",18765)); s.close(); sys.exit(0 if r == 0 else 1)' >/dev/null 2>&1
}

# Never spawn a second server on top of a stale or incompatible listener.
if backend_ready; then
  echo "MTKClient 后端已经运行。"
else
  if [ -f "$PIDFILE" ]; then
    OLD_PID="$(cat "$PIDFILE" 2>/dev/null || true)"
    if [ -n "$OLD_PID" ] && kill -0 "$OLD_PID" 2>/dev/null; then
      CMDLINE="$(tr '\000' ' ' < "/proc/$OLD_PID/cmdline" 2>/dev/null || true)"
      case "$CMDLINE" in
        *"$BACKEND"*)
          echo "发现未响应的旧后端进程，正在安全重启（PID=$OLD_PID）…"
          kill "$OLD_PID" 2>/dev/null || true
          for _ in $(seq 1 12); do
            if ! kill -0 "$OLD_PID" 2>/dev/null; then break; fi
            sleep 0.25
          done
          if kill -0 "$OLD_PID" 2>/dev/null; then kill -9 "$OLD_PID" 2>/dev/null || true; fi
          ;;
        *) echo "清理过期 PID 文件。" ;;
      esac
    fi
    rm -f "$PIDFILE"
  fi

  for _ in $(seq 1 12); do
    if ! port_in_use; then break; fi
    sleep 0.25
  done
  if port_in_use; then
    echo "端口 18765 已被其他进程占用，但不是可用的 MTKClient 后端。" >&2
    echo "为避免重复启动和端口冲突，本次停止。请查看：$LOGFILE" >&2
    exit 1
  fi

  if [ -f "$LOGFILE" ] && [ "$(wc -c < "$LOGFILE")" -gt 5242880 ]; then
    mv "$LOGFILE" "$LOGFILE.1"
  fi
  echo "正在启动 MTKClient 后端…"
  nohup "$PYTHON" -u "$BACKEND" >>"$LOGFILE" 2>&1 </dev/null &
  BACKEND_PID=$!
  echo "$BACKEND_PID" > "$PIDFILE"

  READY=0
  for _ in $(seq 1 30); do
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
    echo "后端未能在 15 秒内通过健康检查。" >&2
    echo "最近的 backend.log：" >&2
    tail -n 60 "$LOGFILE" >&2 2>/dev/null || true
    kill "$BACKEND_PID" 2>/dev/null || true
    rm -f "$PIDFILE"
    exit 1
  fi
  echo "后端已启动，PID=$BACKEND_PID"
fi

TOKEN_FILE="$HOME/.config/mtkclient-gui/token"
if [ -s "$TOKEN_FILE" ]; then
  echo "访问令牌已保存：$TOKEN_FILE"
  echo "请在 App 中粘贴该文件内容（如尚未保存）。"
else
  echo "未生成访问令牌：$TOKEN_FILE" >&2
  exit 1
fi
