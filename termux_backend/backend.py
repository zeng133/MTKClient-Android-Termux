#!/data/data/com.termux/files/usr/bin/python
"""Local-only MTKClient command bridge. No shell command passthrough."""
from __future__ import annotations

import hashlib
import hmac
import json
import os
import re
import shlex
import shutil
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
APP_DIR = HOME / ".config" / "mtkclient-gui"
DEFAULT_BACKUP_DIR = HOME / "mtk-backup"
BACKUP_DIR_CONFIG = APP_DIR / "backup_dir.txt"
BACKUP_DIR = DEFAULT_BACKUP_DIR
INBOX_DIR = APP_DIR / "inbox"
TOKEN_FILE = APP_DIR / "token"
PARTITIONS_FILE = APP_DIR / "partitions.json"
PORT = 18765
HOST = "127.0.0.1"
SU = os.environ.get("MTK_SU", "/system/bin/su")
CONFIRM_PHRASE = "我确认本操作可能修改设备"

COMMANDS: dict[str, str] = {
    "printgpt": "读取并显示 GPT 分区表",
    "gpt": "保存 GPT 信息到目录",
    "r": "读取指定分区",
    "rl": "读取全部分区到目录",
    "rf": "读取完整闪存镜像",
    "rs": "读取指定扇区范围",
    "ro": "从指定字节偏移读取",
    "w": "写入指定分区",
    "wf": "写入完整闪存镜像",
    "wl": "从目录批量写入分区",
    "wo": "向指定偏移写入文件",
    "e": "擦除分区",
    "es": "擦除分区指定扇区数",
    "ess": "擦除指定起始扇区",
    "footer": "读取加密 Footer",
    "fs": "挂载 FUSE 文件系统",
    "reset": "重启/复位设备",
    "meta": "切换 Meta 模式",
    "meta2": "使用 WDT 切换 Meta 模式",
    "dumpbrom": "导出 BootROM",
    "dumpsram": "导出 SRAM",
    "dumppreloader": "导出 Preloader",
    "payload": "运行 MTK Payload",
    "crash": "尝试使 Preloader 进入崩溃模式",
    "brute": "尝试探测 Kamakiri var1",
    "gettargetconfig": "读取目标安全配置",
    "logs": "读取目标日志",
    "peek": "通过补丁 Preloader 读取内存",
    "stage": "运行 BROM stage2",
    "plstage": "运行 Preloader stage2",
    "da": "DA 专用命令（RPMB、SECCFG、内存、VBMETA 等）",
    "devices": "列出支持的设备",
    "script": "执行 MTKClient 命令脚本",
    "multi": "执行多条分号分隔命令",
}
WRITE_COMMANDS = {"w", "wf", "wl", "wo", "e", "es", "ess"}
DEVICE_CONTROL_COMMANDS = {"reset", "meta", "meta2", "payload", "crash", "brute", "stage", "plstage", "dumpbrom", "dumppreloader"}
COMMANDS_SCHEMA = [
    {"name": name, "description": description, "requires_confirmation": name in WRITE_COMMANDS or name in DEVICE_CONTROL_COMMANDS or name in {"script", "multi"}}
    for name, description in COMMANDS.items()
]

APP_DIR.mkdir(parents=True, exist_ok=True)
INBOX_DIR.mkdir(parents=True, exist_ok=True)


def resolve_backup_directory(value: str) -> Path:
    """Resolve a user-selected directory, restricted to the Termux HOME tree."""
    if not isinstance(value, str) or not value.strip():
        raise ValueError("备份目录不能为空")
    raw = value.strip()
    if "\x00" in raw or "\n" in raw or "\r" in raw:
        raise ValueError("备份目录包含无效字符")
    if raw.startswith("$HOME/"):
        raw = str(HOME / raw[6:])
    candidate = Path(raw).expanduser()
    if not candidate.is_absolute():
        candidate = HOME / candidate
    resolved = candidate.resolve()
    if resolved == HOME or HOME not in resolved.parents:
        raise ValueError("为了保护系统文件，自定义目录必须位于 Termux HOME 目录内")
    resolved.mkdir(parents=True, exist_ok=True)
    if not resolved.is_dir():
        raise ValueError("指定路径不是目录")
    probe = resolved / (".mtkclient-write-test-" + secrets.token_hex(6))
    try:
        probe.write_bytes(b"ok")
        probe.unlink()
    except OSError as exc:
        raise ValueError("备份目录不可写：" + str(exc))
    return resolved


def set_backup_directory(value: str) -> Path:
    global BACKUP_DIR
    resolved = resolve_backup_directory(value)
    temp = BACKUP_DIR_CONFIG.with_suffix(".tmp")
    temp.write_text(str(resolved) + "\n", encoding="utf-8")
    os.replace(temp, BACKUP_DIR_CONFIG)
    BACKUP_DIR = resolved
    add_log("[GUI] 备份保存目录已设置为：" + str(BACKUP_DIR))
    return BACKUP_DIR


try:
    configured_backup_dir = BACKUP_DIR_CONFIG.read_text(encoding="utf-8").strip()
    BACKUP_DIR = resolve_backup_directory(configured_backup_dir or str(DEFAULT_BACKUP_DIR))
except (OSError, ValueError):
    BACKUP_DIR = resolve_backup_directory(str(DEFAULT_BACKUP_DIR))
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
device_info: dict[str, str] = {
    "chip": "", "hwcode": "", "mode": "", "security": "", "stage": "",
}
job: dict[str, Any] = {
    "kind": "空闲", "running": False, "exit_code": None,
    "started_at": None, "finished_at": None, "output_file": None,
    "size_bytes": None, "sha256": None, "error": None,
    "cancelled": False, "stop_requested": False, "command_line": None,
    "step": 0, "total_steps": 0, "progress": 0,
    "current_progress": 0, "progress_text": "",
}

if PARTITIONS_FILE.exists():
    try:
        partitions = json.loads(PARTITIONS_FILE.read_text(encoding="utf-8"))
    except Exception:
        partitions = []


ANSI_ESCAPE_RE = re.compile(r"\x1b\[[0-?]*[ -/]*[@-~]")


def add_log(line: str) -> None:
    line = line.rstrip("\r\n")
    if not line:
        return
    clean = ANSI_ESCAPE_RE.sub("", line)
    with lock:
        logs.append(clean)
        if len(logs) > 1600:
            del logs[:len(logs) - 1600]

        # Device details are parsed from the actual upstream CLI output.
        match = re.search(
            r"\b(?:CPU|SoC|Chip(?:set)?)\s*[:=]\s*([^\r\n]+)",
            clean,
            re.IGNORECASE,
        )
        if match:
            chip = match.group(1).strip().strip("[]")
            chip = re.sub(r"\s{2,}.*$", "", chip)
            device_info["chip"] = chip[:96]

        match = re.search(
            r"\bHW\s*code\s*[:=]\s*(0x[0-9a-fA-F]+)",
            clean,
            re.IGNORECASE,
        )
        if match:
            device_info["hwcode"] = match.group(1).lower()

        match = re.search(
            r"\bDevice is in\s+(BROM|Preloader|DA)[\s-]+Mode\b",
            clean,
            re.IGNORECASE,
        )
        if match is None:
            match = re.search(r"\b(?:device )?mode\s*[:=]\s*(BROM|Preloader|DA)\b", clean, re.IGNORECASE)
        if match:
            mode = match.group(1)
            display_mode = "BROM" if mode.lower() == "brom" else mode.title()
            device_info["mode"] = display_mode
            device_info["stage"] = {
                "BROM": "已进入 BROM 模式",
                "Preloader": "已进入 Preloader 模式",
                "Da": "已进入 DA 模式",
            }.get(display_mode, display_mode + " 模式")

        lower = clean.lower()
        if "device is unprotected" in lower or "sla disabled" in lower or "daa disabled" in lower:
            device_info["security"] = "未启用 SLA/DAA/SBC"
        elif "device is protected" in lower or "sla enabled" in lower or "daa enabled" in lower:
            device_info["security"] = "安全保护已启用"

        if "connected to stage2" in lower or "connected to da" in lower:
            device_info["stage"] = "已连接 DA Stage2"
            device_info["mode"] = device_info["mode"] or "DA"
        elif "got loader sync" in lower or "loader sync" in lower:
            device_info["stage"] = "DA Loader 同步成功"
            device_info["mode"] = device_info["mode"] or "DA"
        elif "preloader detected" in lower or "preloader is detected" in lower:
            device_info["stage"] = "已识别 Preloader"
            device_info["mode"] = device_info["mode"] or "Preloader"
        elif "brom detected" in lower or "bootrom detected" in lower:
            device_info["stage"] = "已识别 BootROM"
            device_info["mode"] = device_info["mode"] or "BROM"

        # Original MTKClient progress bars report a percentage in stdout.
        if "progress:" in lower:
            match = re.search(r"([0-9]{1,3}(?:\.[0-9]+)?)\s*%", clean)
            if match:
                percent = max(0.0, min(100.0, float(match.group(1))))
                step = max(1, int(job.get("step", 1)))
                total = max(1, int(job.get("total_steps", 1)))
                job["current_progress"] = int(percent)
                job["progress_text"] = clean[-180:]
                job["progress"] = int(((step - 1) + percent / 100.0) / total * 100.0)


def parse_partition_line(line: str) -> dict[str, Any] | None:
    clean = ANSI_ESCAPE_RE.sub("", line).strip()
    # Upstream MTKClient uses a fixed-width column:
    #   boot:                Offset 0x..., Length 0x..., Flags ...
    # Search within the line rather than requiring the partition name at column 0;
    # some Termux/logging configurations prepend a logger prefix.
    match = re.search(
        r"(?P<name>[^:\s,]{1,128}):\s*Offset\s+"
        r"(?P<offset>0[xX][0-9a-fA-F]+),\s*Length\s+"
        r"(?P<length>0[xX][0-9a-fA-F]+)",
        clean,
        re.IGNORECASE,
    )
    if not match:
        return None
    name = match.group("name").strip()
    offset = match.group("offset")
    length = match.group("length")
    try:
        size_bytes = int(length, 16)
        int(offset, 16)
    except ValueError:
        return None
    if size_bytes <= 0:
        return None
    return {
        "name": name,
        "offset": "0x" + offset[2:].lower(),
        "length": "0x" + length[2:].lower(),
        "size_bytes": size_bytes,
    }



def apply_gpt_result(found: dict[str, dict[str, Any]], exit_code: int) -> bool:
    """Replace the cached GPT only after a successful, non-empty parse."""
    global partitions
    if exit_code == 0 and found:
        updated = sorted(found.values(), key=lambda item: int(item["offset"], 16))
        with lock:
            partitions = updated
            PARTITIONS_FILE.write_text(
                json.dumps(partitions, ensure_ascii=False, indent=2),
                encoding="utf-8",
            )
            job["gpt_partition_count"] = len(partitions)
            job["error"] = None
        add_log(f"[GUI] GPT 解析成功：{len(updated)} 个分区。")
        return True

    with lock:
        if exit_code == 0:
            job["error"] = (
                "本次命令未解析到 GPT 分区记录；已保留上次成功读取的分区表。"
                "请检查设备连接和最近日志。"
            )
        else:
            job["error"] = (
                f"读取 GPT 失败，MTKClient 退出码：{exit_code}；"
                "已保留上次成功读取的分区表。"
            )
    return False


GLOBAL_VALUE_OPTIONS = {
    "--vid", "--pid", "--serialport", "--uartloglevel", "--logchannel", "--loglevel",
    "--auth", "--cert", "--loader", "--preloader", "--ptype", "--var1",
    "--uart_addr", "--da_addr", "--brom_addr", "--mode", "--wdt", "--appid",
    "--sectorsize", "--gpt-num-part-entries", "--gpt-part-entry-size",
    "--gpt-part-entry-start-lba", "--parttype", "--skip",
}
GLOBAL_SWITCH_OPTIONS = {
    "--noreconnect", "--stock", "--write_preloader_to_file", "--generatekeys",
    "--iot", "--socid", "--debugmode", "--skipwdt", "--crash",
}


def find_command_index(argv: list[str]) -> int:
    if argv and argv[0] == "__stage2__":
        return 0
    # Walk shared options using the upstream parser's option arity. This avoids
    # mistaking an option value (for example a file named "reset") for a command.
    index = 0
    while index < len(argv):
        item = argv[index]
        if item in COMMANDS:
            return index
        if item.startswith("--") and "=" in item:
            index += 1
        elif item in GLOBAL_SWITCH_OPTIONS:
            index += 1
        elif item == "--serialport":
            # argparse defines this option with nargs='?'; a following non-option
            # token is consumed as its value, even if it resembles a command name.
            if index + 1 < len(argv) and not argv[index + 1].startswith("-"):
                index += 2
            else:
                index += 1
        elif item in GLOBAL_VALUE_OPTIONS:
            index += 2
        else:
            index += 1
    return -1


def normalize_argv(command_line: str) -> list[str]:
    if not isinstance(command_line, str) or not command_line.strip():
        raise ValueError("命令不能为空")
    if len(command_line) > 2048 or "\\x00" in command_line or "\\n" in command_line or "\\r" in command_line:
        raise ValueError("命令长度或格式无效")
    try:
        argv = shlex.split(command_line, posix=True)
    except ValueError as exc:
        raise ValueError("命令引号不匹配：" + str(exc))
    if not argv:
        raise ValueError("命令不能为空")
    if argv in (["-h"], ["--help"]):
        return argv

    # Accept both CLI entry points without letting callers choose arbitrary scripts.
    if argv[0] in {"python", "python3"} and len(argv) > 1:
        if argv[1] == "mtk.py":
            argv = argv[2:]
        elif argv[1] == "stage2.py":
            argv = ["__stage2__", *argv[2:]]
    elif argv[0] == "mtk.py":
        argv = argv[1:]
    elif argv[0] in {"stage2.py", "stage2"}:
        argv = ["__stage2__", *argv[1:]]

    if find_command_index(argv) < 0:
        raise ValueError("不支持的命令，或未找到原版 MTKClient 子命令。")
    if len(argv) > 64:
        raise ValueError("单条命令最多允许 64 个参数")

    normalized: list[str] = []
    for item in argv:
        if item.startswith("~/"):
            item = str(HOME / item[2:])
        elif "=~/" in item:
            key, value = item.split("=", 1)
            item = key + "=" + str(HOME / value[2:])
        normalized.append(item)
    return normalized


def command_requires_confirmation(argv: list[str]) -> bool:
    index = find_command_index(argv)
    if index < 0:
        return False
    command = argv[index]
    tail = argv[index + 1:]
    if command == "__stage2__":
        if tail and tail[0] in {"memwrite", "reboot", "seccfg"}:
            return True
        return False
    if command in WRITE_COMMANDS or command in DEVICE_CONTROL_COMMANDS or command in {"script", "multi"}:
        return True
    if command == "fs" and "--rw" in tail:
        return True
    if command == "da" and tail:
        sub = tail[0]
        if sub in {"poke", "seccfg", "patchmodem", "vbmeta"}:
            return True
        if sub == "rpmb" and len(tail) >= 2 and tail[1] in {"w", "e", "a"}:
            return True
        if sub == "imei" and "--write" in tail:
            return True
    return False


def infer_output_path(argv: list[str]) -> Path | None:
    """Find a single output file for read-style commands so stop can remove a partial file."""
    index = find_command_index(argv)
    if index < 0:
        return None
    command = argv[index]
    tail = argv[index + 1:]
    value: str | None = None

    if command == "__stage2__":
        if not tail:
            return None
        stage_cmd = tail[0]
        stage_args = tail[1:]
        if stage_cmd in {"rpmb", "data", "boot2"}:
            default_names = {"rpmb": "rpmb", "data": "data", "boot2": "boot2"}
            value = str(Path("logs") / default_names[stage_cmd])
            for i, item in enumerate(stage_args):
                if item == "--filename" and i + 1 < len(stage_args):
                    value = stage_args[i + 1]
                    break
                if item.startswith("--filename="):
                    value = item.split("=", 1)[1]
                    break
        elif stage_cmd == "memread":
            for i, item in enumerate(stage_args):
                if item == "--filename" and i + 1 < len(stage_args):
                    value = stage_args[i + 1]
                    break
                if item.startswith("--filename="):
                    value = item.split("=", 1)[1]
                    break
        if not value or value.startswith("-"):
            return None
        path = Path(value)
        return path if path.is_absolute() else MTK_DIR / path

    if command == "r" and len(tail) >= 2:
        value = tail[1]
    elif command in {"rf", "footer"} and tail:
        value = tail[0]
    elif command in {"rs", "ro"} and len(tail) >= 3:
        value = tail[2]
    elif command in {"dumpbrom", "dumpsram", "dumppreloader", "peek"}:
        for i, item in enumerate(tail):
            if item == "--filename" and i + 1 < len(tail):
                value = tail[i + 1]
                break
            if item.startswith("--filename="):
                value = item.split("=", 1)[1]
                break
    elif command == "da" and tail:
        sub = tail[0]
        subargs = tail[1:]
        if sub == "peek":
            for i, item in enumerate(subargs):
                if item == "--filename" and i + 1 < len(subargs):
                    value = subargs[i + 1]
                    break
                if item.startswith("--filename="):
                    value = item.split("=", 1)[1]
                    break
        elif sub == "rpmb" and subargs and subargs[0] == "r":
            value = subargs[1] if len(subargs) > 1 and not subargs[1].startswith("--") else str(Path("logs") / "rpmb")
    if not value or "," in value or value.startswith("-"):
        return None
    path = Path(value)
    return path if path.is_absolute() else MTK_DIR / path


def command_for_argv(argv: list[str]) -> list[str]:
    if not MTK_DIR.is_dir():
        raise RuntimeError(f"找不到 MTKClient 目录：{MTK_DIR}")
    if not PYTHON.is_file():
        raise RuntimeError(f"找不到虚拟环境 Python：{PYTHON}")
    if not Path(SU).exists():
        raise RuntimeError(f"找不到 su：{SU}")
    if argv and argv[0] == "__stage2__":
        script = "stage2.py"
        command_args = argv[1:]
    else:
        script = "mtk.py"
        command_args = argv
    shell_args = [str(PYTHON), "-u", script, *command_args]
    shell = f"cd {shlex.quote(str(MTK_DIR))} && exec {shlex.join(shell_args)}"
    return [SU, "-c", shell]


def signal_process_group(proc: subprocess.Popen[str], sig: str) -> bool:
    # MTKClient runs as root; the Termux HTTP server requests the signal via su.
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


def launch_argv(
    argv: list[str],
    kind: str,
    output: Path | None = None,
    persist_gpt: bool = False,
) -> None:
    global job, active_process, cancel_requested
    # Never overwrite or later delete an existing user file as a side effect
    # of a generic read/stop operation. Choose a new output name instead.
    if output is not None and output.exists():
        raise RuntimeError(f"输出文件已存在，已拒绝覆盖：{output}")
    with lock:
        if job.get("running"):
            raise RuntimeError("已有任务正在运行，请先停止或等待其完成")
        logs.clear()
        # Keep the last-known chip/mode and GPT table while refreshing.
        # They are replaced only after a successful parse of the new GPT.
        cancel_requested = False
        job = {
            "kind": kind, "running": True, "exit_code": None,
            "started_at": datetime.now().isoformat(timespec="seconds"),
            "finished_at": None, "output_file": str(output) if output else None,
            "size_bytes": None, "sha256": None, "error": None,
            "cancelled": False, "stop_requested": False,
            "command_line": shlex.join(argv),
            "step": 1, "total_steps": 1, "progress": 0,
            "current_progress": 0, "progress_text": "", "gpt_partition_count": 0,
        }

    try:
        cmd = command_for_argv(argv)
        add_log("[GUI] 执行原版 MTKClient：" + shlex.join(argv))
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
                if persist_gpt:
                    item = parse_partition_line(line)
                    if item:
                        found[item["name"] + "@" + item["offset"]] = item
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

            if persist_gpt:
                apply_gpt_result(found, code)
            size = None
            digest = None
            if output and output.is_file() and code == 0:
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


def launch_simple(kind: str, argv: list[str], output: Path | None = None, persist_gpt: bool = False) -> None:
    launch_argv(argv, kind, output=output, persist_gpt=persist_gpt)


def remove_partial_output(output: Path | None, reason: str = "未完成") -> None:
    """Remove only the active command's partial output, never completed batch files."""
    if output is None or not output.is_file():
        return
    try:
        output.unlink()
        add_log(f"[GUI] 已清理{reason}文件：{output.name}")
    except OSError as exc:
        add_log(f"[GUI] 无法清理{reason}文件 {output.name}：{exc}")


def publish_hwparam(previous_mtime_ns: int | None = None) -> Path | None:
    """Copy a newly generated DA hwparam.json into the user-visible backup directory."""
    source = MTK_DIR / "hwparam.json"
    if not source.is_file():
        add_log("[GUI] DA 未生成 hwparam.json 文件。")
        return None
    if previous_mtime_ns is not None and source.stat().st_mtime_ns <= previous_mtime_ns:
        add_log("[GUI] hwparam.json 没有更新，未导出旧密钥文件。")
        return None
    stamp = datetime.now().strftime("%Y%m%d_%H%M%S_%f")
    target = BACKUP_DIR / f"hwparam_{stamp}.json"
    shutil.copy2(source, target)
    add_log(f"[GUI] 密钥参数文件已保存到：{target}")
    return target


def launch_sequence(command_lines: list[str], kind: str, confirmation: str = "") -> None:
    """Run a checked list of upstream CLI commands as one cancellable GUI task."""
    global job, active_process, cancel_requested
    if not isinstance(command_lines, list) or not command_lines or len(command_lines) > 32:
        raise ValueError("任务命令列表为空或超过 32 条")

    commands: list[list[str]] = []
    outputs: list[Path] = []
    for line in command_lines:
        argv = normalize_argv(str(line))
        if command_requires_confirmation(argv) and confirmation != CONFIRM_PHRASE:
            raise ValueError("任务中包含高风险操作，需要输入完整确认语句")
        output = infer_output_path(argv)
        if output is not None:
            if output.exists():
                raise RuntimeError(f"输出文件已存在，已拒绝覆盖：{output}")
            if output not in outputs:
                outputs.append(output)
        commands.append(argv)

    with lock:
        if job.get("running"):
            raise RuntimeError("已有任务正在运行，请先停止或等待其完成")
        logs.clear()
        # Do not erase the last-known device/GPT information at task start.
        # A successful GPT parse below will atomically replace the cached table.
        cancel_requested = False
        job = {
            "kind": kind, "running": True, "exit_code": None,
            "started_at": datetime.now().isoformat(timespec="seconds"),
            "finished_at": None, "output_file": None,
            "size_bytes": None, "sha256": None, "error": None,
            "cancelled": False, "stop_requested": False,
            "command_line": " && ".join(shlex.join(argv) for argv in commands),
            "step": 0, "total_steps": len(commands), "progress": 0,
            "current_progress": 0, "progress_text": "",
        }

    def worker() -> None:
        global active_process, partitions
        found: dict[str, dict[str, Any]] = {}
        final_code = 0
        failed_command = ""
        active_output: Path | None = None
        try:
            for index, argv in enumerate(commands, start=1):
                with lock:
                    if cancel_requested:
                        break
                    job["step"] = index
                    job["current_progress"] = 0
                    job["progress_text"] = ""
                    job["progress"] = int(((index - 1) / len(commands)) * 100)
                label = shlex.join(argv)
                active_output = infer_output_path(argv)
                add_log(f"[GUI] [{index}/{len(commands)}] {label}")
                cmd_index = find_command_index(argv)
                is_key_generation = (
                    cmd_index >= 0
                    and argv[cmd_index] == "da"
                    and len(argv) > cmd_index + 1
                    and argv[cmd_index + 1] == "generatekeys"
                )
                hwparam_mtime_before = None
                if is_key_generation:
                    try:
                        hwparam_mtime_before = (MTK_DIR / "hwparam.json").stat().st_mtime_ns
                    except OSError:
                        pass
                proc = subprocess.Popen(
                    command_for_argv(argv),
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
                    stop_immediately = cancel_requested
                if stop_immediately:
                    add_log("[GUI] 收到启动阶段的停止请求，正在立即终止新进程。")
                    signal_process_group(proc, "TERM")
                assert proc.stdout is not None
                for raw in proc.stdout:
                    line = raw.rstrip("\r\n")
                    add_log(line)
                    cmd_index = find_command_index(argv)
                    if cmd_index >= 0 and argv[cmd_index] == "printgpt":
                        item = parse_partition_line(line)
                        if item:
                            found[item["name"] + "@" + item["offset"]] = item
                final_code = proc.wait()
                with lock:
                    was_cancelled = cancel_requested
                    active_process = None
                if not was_cancelled and final_code == 0 and is_key_generation:
                    generated = publish_hwparam(hwparam_mtime_before)
                    if generated is not None:
                        outputs.append(generated)
                if was_cancelled or final_code != 0:
                    failed_command = label
                    remove_partial_output(
                        active_output,
                        "用户停止的未完成" if was_cancelled else "失败命令的未完成",
                    )
                    break

                # This command has completed successfully. Its output is now a
                # valid completed batch file and must survive a later Stop action.
                active_output = None

            with lock:
                was_cancelled = cancel_requested

            contains_gpt_read = any(
                find_command_index(argv) >= 0 and argv[find_command_index(argv)] == "printgpt"
                for argv in commands
            )
            if contains_gpt_read and not was_cancelled:
                apply_gpt_result(found, final_code)

            if was_cancelled:
                add_log("[GUI] 用户已停止任务；之前已完成的文件已保留。")
            elif final_code == 0:
                for output in outputs:
                    if output.is_file():
                        size = output.stat().st_size
                        digest = hashlib.sha256()
                        with output.open("rb") as stream:
                            for chunk in iter(lambda: stream.read(1024 * 1024), b""):
                                digest.update(chunk)
                        add_log(f"[GUI] 文件完成：{output.name} · {size} bytes · SHA-256 {digest.hexdigest()}")
                add_log("[GUI] 所有任务步骤已完成。")
            else:
                add_log(f"[GUI] 命令失败（退出码 {final_code}）：{failed_command}")

            with lock:
                job["running"] = False
                job["exit_code"] = final_code
                job["finished_at"] = datetime.now().isoformat(timespec="seconds")
                job["cancelled"] = was_cancelled
                job["stop_requested"] = False
                job["progress"] = 0 if was_cancelled or final_code != 0 else 100
                if final_code != 0 and not was_cancelled and not job.get("error"):
                    job["error"] = f"命令失败：{failed_command}"
                active_process = None
        except Exception as exc:
            proc = active_process
            if proc is not None and proc.poll() is None:
                signal_process_group(proc, "KILL")
            with lock:
                job["running"] = False
                job["exit_code"] = -1
                job["finished_at"] = datetime.now().isoformat(timespec="seconds")
                job["error"] = str(exc)
                job["stop_requested"] = False
                active_process = None
            add_log("[GUI] 任务异常：" + str(exc))

    threading.Thread(target=worker, name="mtkclient-gui-sequence", daemon=True).start()


def stop_current() -> None:
    global cancel_requested
    with lock:
        if not job.get("running"):
            raise RuntimeError("当前没有正在运行的任务")

        proc = active_process
        name = job.get("kind", "当前任务")

        # A batch can be between commands, or inside the short window between
        # setting job.running and publishing the new Popen handle. In both
        # cases mark cancellation first; the worker checks this flag before
        # every command and immediately after spawning a process.
        if proc is None:
            cancel_requested = True
            job["stop_requested"] = True
            queued = True
        elif proc.poll() is not None:
            raise RuntimeError("当前子进程已经结束，正在等待任务状态更新")
        else:
            cancel_requested = True
            job["stop_requested"] = True
            queued = False

    add_log(f"[GUI] 收到停止请求：{name}")
    if queued:
        add_log("[GUI] 当前没有活动子进程；将在启动下一步之前取消任务。")
        return

    if not signal_process_group(proc, "TERM") and proc.poll() is None:
        add_log("[GUI] 无法发送停止信号；请检查 su 授权。")
        with lock:
            job["stop_requested"] = False
            cancel_requested = False
        raise RuntimeError("无法终止 root MTKClient 进程，请检查 Root 授权")
    try:
        proc.wait(timeout=3)
    except subprocess.TimeoutExpired:
        add_log("[GUI] 任务未及时退出，发送强制终止信号。")
        if not signal_process_group(proc, "KILL"):
            with lock:
                job["stop_requested"] = False
                cancel_requested = False
            raise RuntimeError("强制终止失败，请检查 Root 授权")


class Handler(BaseHTTPRequestHandler):
    server_version = "MTKClientMobileBridge/0.4"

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

    def read_body(self) -> dict[str, Any]:
        length = int(self.headers.get("Content-Length", "0"))
        if length < 0 or length > 8192:
            raise ValueError("请求体长度无效")
        value = json.loads(self.rfile.read(length).decode("utf-8") or "{}")
        if not isinstance(value, dict):
            raise ValueError("请求体必须是 JSON 对象")
        return value

    def do_GET(self) -> None:
        if self.path == "/health":
            self.send_json(200, {
                "ok": True,
                "mtk_dir_ready": MTK_DIR.is_dir(),
                "python_ready": PYTHON.is_file(),
                "su_ready": Path(SU).is_file() and os.access(SU, os.X_OK),
            })
            return
        if not self.authorized():
            self.send_json(401, {"ok": False, "error": "令牌无效"})
            return
        if self.path == "/api/commands":
            self.send_json(200, {"ok": True, "commands": COMMANDS_SCHEMA, "confirmation_phrase": CONFIRM_PHRASE})
            return
        if self.path.startswith("/api/download?"):
            from urllib.parse import parse_qs, urlsplit
            name = parse_qs(urlsplit(self.path).query).get("name", [""])[0]
            if not re.fullmatch(r"[A-Za-z0-9_. -]{1,180}", name):
                self.send_json(400, {"ok": False, "error": "文件名无效"})
                return
            target = (BACKUP_DIR / name).resolve()
            if target.parent != BACKUP_DIR.resolve() or not target.is_file():
                self.send_json(404, {"ok": False, "error": "备份文件不存在"})
                return
            self.send_response(200)
            self.send_header("Content-Type", "application/octet-stream")
            self.send_header("Content-Length", str(target.stat().st_size))
            self.send_header("Content-Disposition", f'attachment; filename="{target.name}"')
            self.send_header("Cache-Control", "no-store")
            self.end_headers()
            with target.open("rb") as stream:
                for chunk in iter(lambda: stream.read(1024 * 1024), b""):
                    self.wfile.write(chunk)
            return
        from urllib.parse import parse_qs, urlsplit
        parsed = urlsplit(self.path)
        if parsed.path != "/api/state":
            self.send_json(404, {"ok": False, "error": "接口不存在"})
            return
        query = parse_qs(parsed.query)
        include_logs = query.get("logs", ["0"])[0] == "1"
        include_backups = query.get("backups", ["0"])[0] == "1"
        include_uploads = query.get("uploads", ["0"])[0] == "1"
        with lock:
            result = {
                "ok": True, "job": dict(job), "partitions": list(partitions),
                "logs": list(logs[-200:]) if include_logs else [], "backup_dir": str(BACKUP_DIR),
                "commands": COMMANDS_SCHEMA,
                "device": dict(device_info),
                "backup_files": [
                    {"name": p.name, "size_bytes": p.stat().st_size}
                    for p in sorted(BACKUP_DIR.iterdir(), key=lambda item: item.stat().st_mtime, reverse=True)
                    if p.is_file()
                ][:100] if include_backups else [],
                "upload_files": [
                    {"name": p.name, "path": str(p), "size_bytes": p.stat().st_size}
                    for p in sorted(INBOX_DIR.iterdir(), key=lambda item: item.stat().st_mtime, reverse=True)
                    if p.is_file()
                ][:100] if include_uploads else [],
            }
        self.send_json(200, result)

    def do_POST(self) -> None:
        if not self.authorized():
            self.send_json(401, {"ok": False, "error": "令牌无效"})
            return
        if self.path == "/api/upload":
            try:
                from urllib.parse import unquote_plus
                raw_name = unquote_plus(self.headers.get("X-File-Name", "upload.bin"))
                name = Path(raw_name).name
                name = re.sub(r"[^A-Za-z0-9_. -]", "_", name)[:160]
                if not name or name in {".", ".."}:
                    raise ValueError("文件名无效")
                length = int(self.headers.get("Content-Length", "0"))
                if length <= 0 or length > 4 * 1024 * 1024 * 1024:
                    raise ValueError("文件大小无效（最大 4 GiB）")
                target = INBOX_DIR / name
                if target.exists():
                    stem, suffix = target.stem, target.suffix
                    target = INBOX_DIR / f"{stem}_{datetime.now().strftime('%Y%m%d_%H%M%S_%f')}{suffix}"
                temp = target.with_suffix(target.suffix + ".part")
                remaining = length
                with temp.open("wb") as stream:
                    while remaining:
                        chunk = self.rfile.read(min(1024 * 1024, remaining))
                        if not chunk:
                            raise ConnectionError("文件上传未完成")
                        stream.write(chunk)
                        remaining -= len(chunk)
                os.replace(temp, target)
                self.send_json(201, {"ok": True, "name": target.name, "path": str(target), "size_bytes": target.stat().st_size})
            except Exception as exc:
                self.send_json(400, {"ok": False, "error": str(exc)})
            return

        try:
            body = self.read_body()
            if self.path == "/api/backup-dir":
                new_dir = set_backup_directory(str(body.get("path", "")))
                self.send_json(200, {"ok": True, "backup_dir": str(new_dir)})
                return
            if self.path == "/api/connect":
                launch_simple("读取 GPT", ["printgpt"], persist_gpt=True)
                self.send_json(202, {"ok": True, "message": "已启动 GPT 读取任务"})
                return
            if self.path == "/api/backup":
                name = str(body.get("partition", ""))
                with lock:
                    known = {p["name"] for p in partitions}
                if name not in known:
                    raise ValueError("分区不在最近一次读取的 GPT 清单中，请先重新读取 GPT")
                if not re.fullmatch(r"[A-Za-z0-9_.-]{1,64}", name):
                    raise ValueError("分区名格式无效")
                stamp = datetime.now().strftime("%Y%m%d_%H%M%S_%f")
                output = BACKUP_DIR / f"{name}_{stamp}.bin"
                launch_simple(f"备份 {name}", ["r", name, str(output)], output=output)
                self.send_json(202, {"ok": True, "message": f"已启动 {name} 只读备份", "output_file": str(output)})
                return
            if self.path == "/api/execute":
                argv = normalize_argv(str(body.get("command_line", "")))
                requires_confirmation = command_requires_confirmation(argv)
                confirmation = str(body.get("confirmation", ""))
                if requires_confirmation and confirmation != CONFIRM_PHRASE:
                    raise ValueError("此命令可能修改设备。请在 App 输入完整确认语句后再执行。")
                label = "命令：" + shlex.join(argv)
                launch_simple(
                    label,
                    argv,
                    output=infer_output_path(argv),
                    persist_gpt=(find_command_index(argv) >= 0 and argv[find_command_index(argv)] == "printgpt"),
                )
                self.send_json(202, {"ok": True, "message": "已启动原版 MTKClient 命令", "command": shlex.join(argv)})
                return
            if self.path == "/api/gui/run":
                commands = body.get("commands", [])
                if not isinstance(commands, list) or not commands:
                    raise ValueError("没有可执行的 GUI 操作")
                confirmation = str(body.get("confirmation", ""))
                launch_sequence([str(item) for item in commands], str(body.get("label", "GUI 操作")), confirmation)
                self.send_json(202, {"ok": True, "message": "已启动 GUI 操作", "steps": len(commands)})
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
