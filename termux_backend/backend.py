#!/data/data/com.termux/files/usr/bin/python
"""Local-only, read-only HTTP bridge for the existing MTKClient checkout."""
from __future__ import annotations

import hashlib
import hmac
import json
import os
import re
import shlex
import signal
import subprocess
import threading
import secrets
from datetime import datetime
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from typing import Any

HOME = Path.home()
MTK_DIR = HOME / "mtkclient"
PYTHON = HOME / "mtk-venv" / "bin" / "python"
BACKUP_DIR = HOME / "mtk-backup"
APP_DIR = HOME / ".config" / "mtkclient-gui"
TOKEN_FILE = APP_DIR / "token"
PARTITIONS_FILE = APP_DIR / "partitions.json"
PORT = 18765
HOST = "127.0.0.1"
SU = "/system/bin/su"

APP_DIR.mkdir(parents=True, exist_ok=True)
BACKUP_DIR.mkdir(parents=True, exist_ok=True)
if not TOKEN_FILE.exists():
    TOKEN_FILE.write_text(secrets.token_urlsafe(32) + "\n", encoding="utf-8")
    try:
        TOKEN_FILE.chmod(0o600)
    except OSError:
        pass
TOKEN = TOKEN_FILE.read_text(encoding="utf-8").strip()

lock = threading.RLock()
logs: list[str] = []
partitions: list[dict[str, Any]] = []
active_process: subprocess.Popen[str] | None = None
cancel_requested = False
job: dict[str, Any] = {
    "kind": "空闲", "running": False, "exit_code": None,
    "started_at": None, "finished_at": None, "output_file": None,
    "size_bytes": None, "sha256": None, "error": None,
    "cancelled": False, "stop_requested": False,
}

if PARTITIONS_FILE.exists():
    try:
        partitions = json.loads(PARTITIONS_FILE.read_text(encoding="utf-8"))
    except Exception:
        partitions = []


def add_log(line: str) -> None:
    line = line.rstrip("\r\n")
    if not line:
        return
    with lock:
        logs.append(line)
        if len(logs) > 1200:
            del logs[:len(logs) - 1200]


def parse_partition_line(line: str) -> dict[str, Any] | None:
    match = re.match(
        r"^\s*([A-Za-z0-9_.-]+):\s+Offset\s+(0x[0-9a-fA-F]+),\s+Length\s+(0x[0-9a-fA-F]+)",
        line,
    )
    if not match:
        return None
    name, offset, length = match.groups()
    return {"name": name, "offset": offset, "length": length, "size_bytes": int(length, 16)}


def command_for(kind: str, partition: str | None = None, output: Path | None = None) -> list[str]:
    if not MTK_DIR.is_dir():
        raise RuntimeError(f"找不到 MTKClient 目录：{MTK_DIR}")
    if not PYTHON.is_file():
        raise RuntimeError(f"找不到虚拟环境 Python：{PYTHON}")
    if not Path(SU).exists():
        raise RuntimeError(f"找不到 su：{SU}")

    if kind == "gpt":
        args = [str(PYTHON), "-u", "mtk.py", "--debugmode", "--loglevel", "0", "printgpt"]
    elif kind == "backup" and partition and output:
        if not re.fullmatch(r"[A-Za-z0-9_.-]{1,64}", partition):
            raise ValueError("分区名格式无效")
        args = [str(PYTHON), "-u", "mtk.py", "r", partition, str(output)]
    else:
        raise ValueError("不支持的操作")

    shell = f"cd {shlex.quote(str(MTK_DIR))} && exec {shlex.join(args)}"
    return [SU, "-c", shell]


def launch(kind: str, partition: str | None = None, output: Path | None = None) -> None:
    global job, active_process, cancel_requested
    with lock:
        if job.get("running"):
            raise RuntimeError("已有任务正在运行，请先停止或等待其完成")
        logs.clear()
        cancel_requested = False
        job = {
            "kind": "读取 GPT" if kind == "gpt" else f"备份 {partition}",
            "running": True, "exit_code": None,
            "started_at": datetime.now().isoformat(timespec="seconds"),
            "finished_at": None, "output_file": str(output) if output else None,
            "size_bytes": None, "sha256": None, "error": None,
            "cancelled": False, "stop_requested": False,
        }

    try:
        cmd = command_for(kind, partition, output)
        add_log("[GUI] 启动命令：" + ("MTKClient printgpt" if kind == "gpt" else f"MTKClient r {partition}"))
        proc = subprocess.Popen(
            cmd,
            cwd=str(MTK_DIR),
            stdout=subprocess.PIPE,
            stderr=subprocess.STDOUT,
            text=True,
            encoding="utf-8",
            errors="replace",
            bufsize=1,
            env={**os.environ, "PYTHONUNBUFFERED": "1"},
            start_new_session=True,
        )
        with lock:
            active_process = proc
    except Exception as exc:
        with lock:
            active_process = None
            job["running"] = False
            job["exit_code"] = -1
            job["finished_at"] = datetime.now().isoformat(timespec="seconds")
            job["error"] = str(exc)
        add_log("[GUI] 启动失败：" + str(exc))
        raise

    def collect() -> None:
        global partitions, active_process
        found: dict[str, dict[str, Any]] = {}
        try:
            assert proc.stdout is not None
            for raw in proc.stdout:
                line = raw.rstrip("\r\n")
                add_log(line)
                if kind == "gpt":
                    item = parse_partition_line(line)
                    if item:
                        found[item["name"]] = item
            code = proc.wait()
            with lock:
                was_cancelled = cancel_requested
            if was_cancelled:
                if output and output.exists():
                    try:
                        output.unlink()
                        add_log("[GUI] 已删除未完成的备份文件，避免误用不完整数据。")
                    except OSError as exc:
                        add_log("[GUI] 无法删除未完成备份：" + str(exc))
                add_log("[GUI] 用户已停止任务。")
                with lock:
                    job["running"] = False
                    job["exit_code"] = code
                    job["finished_at"] = datetime.now().isoformat(timespec="seconds")
                    job["cancelled"] = True
                    job["stop_requested"] = False
                    job["size_bytes"] = None
                    job["sha256"] = None
                    active_process = None
                return

            if kind == "gpt" and found and code == 0:
                with lock:
                    partitions = list(found.values())
                    PARTITIONS_FILE.write_text(json.dumps(partitions, ensure_ascii=False, indent=2), encoding="utf-8")
            size = None
            digest = None
            if kind == "backup" and output and output.is_file() and code == 0:
                size = output.stat().st_size
                h = hashlib.sha256()
                with output.open("rb") as stream:
                    for chunk in iter(lambda: stream.read(1024 * 1024), b""):
                        h.update(chunk)
                digest = h.hexdigest()
                add_log(f"[GUI] 文件大小：{size} bytes")
                add_log(f"[GUI] SHA-256：{digest}")
            with lock:
                job["running"] = False
                job["exit_code"] = code
                job["finished_at"] = datetime.now().isoformat(timespec="seconds")
                job["size_bytes"] = size
                job["sha256"] = digest
                if kind == "gpt" and not found and code == 0:
                    job["error"] = "程序退出但未解析到 GPT 分区记录"
                active_process = None
        except Exception as exc:
            try:
                signal_process_group(proc, "KILL")
            except (ProcessLookupError, PermissionError, OSError):
                pass
            with lock:
                job["running"] = False
                job["exit_code"] = -1
                job["finished_at"] = datetime.now().isoformat(timespec="seconds")
                job["error"] = str(exc)
                active_process = None
            add_log("[GUI] 日志收集异常：" + str(exc))

    threading.Thread(target=collect, name="mtkclient-job-reader", daemon=True).start()


def signal_process_group(proc: subprocess.Popen[str], sig: str) -> bool:
    # MTKClient runs under su/root, so the unprivileged Termux HTTP server
    # must ask su to signal the isolated process group.
    try:
        result = subprocess.run(
            [SU, "-c", f"kill -{sig} -- -{proc.pid}"],
            stdout=subprocess.DEVNULL,
            stderr=subprocess.PIPE,
            text=True,
            timeout=3,
        )
        if result.returncode == 0:
            return True
        add_log("[GUI] root kill 返回错误：" + (result.stderr.strip() or str(result.returncode)))
    except Exception as exc:
        add_log("[GUI] root kill 调用失败：" + str(exc))
    try:
        os.killpg(proc.pid, getattr(signal, "SIG" + sig))
        return True
    except (ProcessLookupError, PermissionError, OSError):
        return False


def stop_current() -> None:
    global cancel_requested
    with lock:
        if not job.get("running"):
            raise RuntimeError("当前没有正在运行的任务")
        proc = active_process
        if proc is None:
            raise RuntimeError("任务进程正在启动，请稍后再试")
        if proc.poll() is not None:
            raise RuntimeError("任务已经结束")
        cancel_requested = True
        job["stop_requested"] = True
        name = job.get("kind", "当前任务")
    add_log(f"[GUI] 收到停止请求：{name}")
    if not signal_process_group(proc, "TERM") and proc.poll() is None:
        add_log("[GUI] 无法发送停止信号；请检查 su 授权。")
        raise RuntimeError("无法终止 root MTKClient 进程，请检查 Root 授权")
    try:
        proc.wait(timeout=3)
    except subprocess.TimeoutExpired:
        add_log("[GUI] 任务未及时退出，发送强制终止信号。")
        if not signal_process_group(proc, "KILL"):
            raise RuntimeError("强制终止失败，请检查 Root 授权")


class Handler(BaseHTTPRequestHandler):
    server_version = "MTKClientMobileBridge/0.2"

    def log_message(self, fmt: str, *args: Any) -> None:
        return

    def send_json(self, code: int, payload: dict[str, Any]) -> None:
        data = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(data)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(data)

    def authorized(self) -> bool:
        header = self.headers.get("Authorization", "")
        supplied = header[7:].strip() if header.startswith("Bearer ") else ""
        return hmac.compare_digest(supplied, TOKEN)

    def do_GET(self) -> None:
        if not self.authorized():
            self.send_json(401, {"ok": False, "error": "令牌无效"})
            return
        if self.path != "/api/state":
            self.send_json(404, {"ok": False, "error": "接口不存在"})
            return
        with lock:
            result = {
                "ok": True, "job": dict(job), "partitions": list(partitions),
                "logs": list(logs[-500:]), "backup_dir": str(BACKUP_DIR),
            }
        self.send_json(200, result)

    def do_POST(self) -> None:
        if not self.authorized():
            self.send_json(401, {"ok": False, "error": "令牌无效"})
            return
        try:
            length = int(self.headers.get("Content-Length", "0"))
            if length < 0 or length > 4096:
                raise ValueError("请求体长度无效")
            body = json.loads(self.rfile.read(length).decode("utf-8") or "{}")
            if self.path == "/api/connect":
                launch("gpt")
                self.send_json(202, {"ok": True, "message": "已启动 GPT 读取任务"})
                return
            if self.path == "/api/backup":
                name = str(body.get("partition", ""))
                with lock:
                    known = {p["name"] for p in partitions}
                if name not in known:
                    raise ValueError("分区不在最近一次读取的 GPT 清单中，请先重新读取 GPT")
                stamp = datetime.now().strftime("%Y%m%d_%H%M%S_%f")
                output = BACKUP_DIR / f"{name}_{stamp}.bin"
                launch("backup", name, output)
                self.send_json(202, {"ok": True, "message": f"已启动 {name} 只读备份", "output_file": str(output)})
                return
            if self.path == "/api/stop":
                stop_current()
                self.send_json(202, {"ok": True, "message": "已发送停止信号"})
                return
            self.send_json(404, {"ok": False, "error": "接口不存在"})
        except Exception as exc:
            self.send_json(400, {"ok": False, "error": str(exc)})


def main() -> None:
    print(f"MTKClient Mobile backend listening at http://{HOST}:{PORT}")
    print(f"Access token: {TOKEN}")
    print(f"Token file: {TOKEN_FILE}")
    print(f"Backup directory: {BACKUP_DIR}")
    server = ThreadingHTTPServer((HOST, PORT), Handler)
    server.daemon_threads = True
    try:
        server.serve_forever(poll_interval=0.5)
    except KeyboardInterrupt:
        pass
    finally:
        server.server_close()


if __name__ == "__main__":
    main()
