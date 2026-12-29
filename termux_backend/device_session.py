#!/usr/bin/env python3
"""Root-side persistent MTKClient DA session used by the Android app."""
from __future__ import annotations

import contextlib
import hashlib
import io
import json
import logging
import os
import re
import sys
import threading
from datetime import datetime
from http.server import BaseHTTPRequestHandler, ThreadingHTTPServer
from pathlib import Path
from types import SimpleNamespace
from typing import Any

HOME = Path(os.environ.get("MTK_HOME", str(Path.home()))).resolve()
MTK_DIR = HOME / "mtkclient"
APP_DIR = HOME / ".config" / "mtkclient-gui"
BACKUP_DIR = Path(os.environ.get("MTK_BACKUP_DIR", str(HOME / "mtk-backup"))).expanduser()
if not BACKUP_DIR.is_absolute():
    BACKUP_DIR = HOME / BACKUP_DIR
BACKUP_DIR = BACKUP_DIR.resolve()
TOKEN_FILE = APP_DIR / "token"
TOKEN = TOKEN_FILE.read_text(encoding="utf-8").strip() if TOKEN_FILE.exists() else ""
HOST = "127.0.0.1"
PORT = int(os.environ.get("MTK_SESSION_PORT", "18766"))
RUN_UID = int(os.environ.get("MTK_RUN_UID", str(os.getuid())))
RUN_GID = int(os.environ.get("MTK_RUN_GID", str(os.getgid())))

COMMANDS = {"printgpt", "gpt", "r", "rl", "rf", "rs", "ro", "w", "wf", "wl", "wo", "e", "es", "ess", "footer", "da"}
GLOBAL_VALUE_OPTIONS = {
    "--vid", "--pid", "--serialport", "--uartloglevel", "--logchannel", "--loglevel",
    "--auth", "--cert", "--loader", "--preloader", "--ptype", "--var1", "--uart_addr",
    "--da_addr", "--brom_addr", "--mode", "--wdt", "--appid", "--sectorsize",
    "--gpt-num-part-entries", "--gpt-part-entry-size", "--gpt-part-entry-start-lba",
    "--parttype", "--skip",
}
GLOBAL_SWITCH_OPTIONS = {"--noreconnect", "--stock", "--write_preloader_to_file", "--generatekeys", "--iot", "--socid", "--debugmode", "--skipwdt", "--crash"}

lock = threading.RLock()
operation_lock = threading.Lock()
cancel_event = threading.Event()
mtk = None
da_handler = None
session_state = "disconnected"
session_error = ""
session_options: dict[str, Any] = {}
session_thread: threading.Thread | None = None
logs: list[str] = []
partitions: list[dict[str, Any]] = []
keys: dict[str, str] = {}
device = {"chip": "", "hwcode": "", "mode": "", "security": "", "stage": ""}
job: dict[str, Any] = {
    "kind": "空闲", "running": False, "exit_code": None, "started_at": None,
    "finished_at": None, "error": None, "cancelled": False, "stop_requested": False,
    "step": 0, "total_steps": 0, "progress": 0, "current_progress": 0,
    "progress_text": "", "size_bytes": None, "sha256": None,
}
progress_total = 0


def add_log(value: Any) -> None:
    line = str(value).rstrip("\r\n")
    if not line:
        return
    with lock:
        logs.append(line)
        if len(logs) > 2000:
            del logs[:len(logs) - 2000]


class SignalSink:
    def emit(self, value):
        add_log(value)


class ProgressSink:
    def emit(self, value):
        try:
            done = max(0, int(value))
        except (TypeError, ValueError):
            return
        with lock:
            total = max(0, progress_total)
            current = min(100, int(done * 100 / total)) if total else 0
            job["current_progress"] = current
            job["progress_text"] = f"{format_size(done)} / {format_size(total)}" if total else f"{format_size(done)} 已处理"
            step = max(1, int(job.get("step", 1)))
            count = max(1, int(job.get("total_steps", 1)))
            job["progress"] = int(((step - 1 + (current / 100.0)) / count) * 100)


def format_size(n: int) -> str:
    value = float(max(0, n))
    for unit in ("B", "KiB", "MiB", "GiB", "TiB"):
        if value < 1024 or unit == "TiB":
            return f"{value:.1f} {unit}"
        value /= 1024
    return f"{value:.1f} TiB"


def update_device(config, stage: str | None = None):
    try:
        name = str(getattr(config.chipconfig, "name", "") or "")
        desc = str(getattr(config.chipconfig, "description", "") or "")
        chip = (name + (f" ({desc})" if desc else "")).strip()
    except Exception:
        chip = ""
    hwcode = getattr(config, "hwcode", None)
    try:
        hw = f"0x{int(hwcode):04x}" if hwcode is not None else ""
    except (TypeError, ValueError):
        hw = ""
    target = getattr(config, "target_config", None) or {}
    enabled = [x.upper() for x in ("sbc", "sla", "daa") if isinstance(target, dict) and target.get(x)]
    mode = "BROM" if getattr(config, "is_brom", False) else (
        "DA" if getattr(getattr(config, "chipconfig", None), "damode", False) else "Preloader"
    )
    with lock:
        if chip:
            device["chip"] = chip
        if hw:
            device["hwcode"] = hw
        device["mode"] = mode
        if isinstance(target, dict):
            device["security"] = "已启用 " + "/".join(enabled) if enabled else "未启用 SLA/DAA/SBC"
        if stage:
            device["stage"] = stage


def store_gpt(table):
    global partitions
    sector_size = int(getattr(table, "sectorsize", 512) or 512)
    found = []
    for entry in getattr(table, "partentries", []):
        name = str(getattr(entry, "name", "") or "").strip()
        sector = int(getattr(entry, "sector", 0) or 0)
        sectors = int(getattr(entry, "sectors", 0) or 0)
        if name and sector >= 0 and sectors > 0:
            found.append({
                "name": name,
                "offset": hex(sector * sector_size),
                "length": hex(sectors * sector_size),
                "size_bytes": sectors * sector_size,
            })
    found.sort(key=lambda x: int(x["offset"], 16))
    if not found:
        raise RuntimeError("GPT 没有返回有效分区记录")
    with lock:
        partitions = found
    add_log(f"[SESSION] GPT 读取成功：{len(found)} 个分区。")
    return found


def refresh_gpt():
    if mtk is None or getattr(mtk, "daloader", None) is None:
        raise RuntimeError("DA 会话尚未就绪")
    _data, table = mtk.daloader.get_gpt()
    if table is None:
        raise RuntimeError("DA 已连接，但 GPT 读取失败")
    return store_gpt(table)


def close_transport():
    current = mtk
    if current is None:
        return
    try:
        cdc = current.port.cdc
        try:
            cdc.close(reset=False)
        except TypeError:
            cdc.close()
    except Exception:
        try:
            current.port.close()
        except Exception:
            pass


def connect_worker(options: dict[str, Any]):
    global mtk, da_handler, session_state, session_error
    try:
        if str(MTK_DIR) not in sys.path:
            sys.path.insert(0, str(MTK_DIR))
        from mtkclient.Library.mtk_class import Mtk
        from mtkclient.Library.DA.mtk_da_handler import DaHandler
        from mtkclient.Library.Partitions.gpt import GptSettings
        from mtkclient.config.mtk_config import MtkConfig

        add_log("[SESSION] 正在创建原版 Mtk / DaHandler，会话保持在同一进程。")
        config = MtkConfig(
            loglevel=logging.INFO,
            gui=SignalSink(),
            guiprogress=ProgressSink(),
            update_status_text=SignalSink(),
        )
        config.gpt_settings = GptSettings("0", "0", "0")
        config.reconnect = True
        config.uartloglevel = 2
        config.logchannel = "UART"
        config.write_preloader_to_file = False
        config.loader = str(options.get("loader") or "") or None
        config.iot = bool(options.get("iot", False))
        config.hwparam_path = str(BACKUP_DIR)
        preloader = str(options.get("preloader") or "")
        if preloader:
            filename = Path(preloader).resolve()
            if not filename.is_file():
                raise RuntimeError(f"Preloader 文件不存在：{filename}")
            config.preloader_filename = str(filename)
            config.preloader = filename.read_bytes()
        if config.loader:
            filename = Path(config.loader).resolve()
            if not filename.is_file():
                raise RuntimeError(f"DA Loader 文件不存在：{filename}")
            config.loader = str(filename)

        serial = str(options.get("serial_port") or "").strip() or None
        current_mtk = Mtk(config=config, loglevel=logging.INFO, serialportname=serial)
        current_da = DaHandler(current_mtk, loglevel=logging.INFO)
        with lock:
            mtk = current_mtk
            da_handler = current_da
            session_options.clear()
            session_options.update(options)
        update_device(config, "正在等待 BROM / Preloader 设备…")

        if cancel_event.is_set():
            raise RuntimeError("连接已取消")
        try:
            detected = current_mtk.port.wait_for_device(max_attempts=1, wait=False)
            if not detected:
                add_log("[SESSION] 正在执行 Preloader 初始化/握手…")
                current_mtk.preloader.init()
            else:
                add_log("[SESSION] 已检测到 USB CDC 设备。")
        except Exception as exc:
            add_log("[SESSION] USB/Preloader 首次检测：" + str(exc))

        update_device(config)
        if cancel_event.is_set():
            raise RuntimeError("连接已取消")
        add_log("[SESSION] 正在执行 DaHandler.connect()…")
        current_mtk = current_da.connect(current_mtk)
        if current_mtk is None:
            raise RuntimeError("无法建立 BROM / Preloader 连接；请检查 USB、按键启动模式和 Preloader。")
        with lock:
            mtk = current_mtk
        update_device(current_mtk.config, "设备已响应，正在初始化 DA…")
        if cancel_event.is_set():
            raise RuntimeError("连接已取消")
        add_log("[SESSION] 正在上传并初始化 DA Loader…")
        current_mtk = current_da.configure_da(current_mtk)
        if current_mtk is None or getattr(current_mtk, "daloader", None) is None:
            raise RuntimeError("DA 初始化失败；请检查 DA Loader 和设备安全状态。")
        current_da.close = lambda: None
        with lock:
            mtk = current_mtk
            da_handler = current_da
            session_state = "ready"
            session_error = ""
        update_device(current_mtk.config, "DA 初始化成功，设备已连接。")
        add_log("[SESSION] DA 会话已就绪，接下来的读取/写入/擦除会复用当前连接。")
        try:
            refresh_gpt()
        except Exception as exc:
            add_log("[SESSION] DA 已连接，但自动读取 GPT 失败：" + str(exc))
            with lock:
                job["error"] = str(exc)
        with lock:
            job["running"] = False
            job["exit_code"] = 0
            job["finished_at"] = datetime.now().isoformat(timespec="seconds")
            job["progress"] = 100
            job["progress_text"] = "设备会话已连接"
    except BaseException as exc:
        message = str(exc) or exc.__class__.__name__
        add_log("[SESSION] 连接失败：" + message)
        close_transport()
        with lock:
            session_state = "disconnected"
            session_error = message
            device["stage"] = "连接失败"
            job["running"] = False
            job["exit_code"] = -1
            job["finished_at"] = datetime.now().isoformat(timespec="seconds")
            job["error"] = message
            job["stop_requested"] = False
            mtk = None
            da_handler = None


def start_connect(options: dict[str, Any]):
    global session_state, session_error, session_thread, job
    with lock:
        if session_state == "ready" and mtk is not None and da_handler is not None:
            if options == session_options:
                add_log("[SESSION] 设备会话已连接，无需重复初始化。")
                return
            close_transport()
            mtk = None
            da_handler = None
            session_state = "disconnected"
        if job.get("running"):
            raise RuntimeError("已有连接或操作任务正在运行")
        cancel_event.clear()
        session_state = "connecting"
        session_error = ""
        device["stage"] = "正在等待 BROM / Preloader 设备…"
        job = {
            "kind": "连接设备 / 初始化 DA", "running": True, "exit_code": None,
            "started_at": datetime.now().isoformat(timespec="seconds"), "finished_at": None,
            "error": None, "cancelled": False, "stop_requested": False,
            "step": 1, "total_steps": 1, "progress": 0, "current_progress": 0,
            "progress_text": "正在等待设备连接…", "size_bytes": None, "sha256": None,
        }
    session_thread = threading.Thread(target=connect_worker, args=(dict(options),), name="mtk-device-session-connect", daemon=True)
    session_thread.start()


def command_index(argv: list[str]) -> int:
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
            index += 2 if index + 1 < len(argv) and not argv[index + 1].startswith("-") else 1
        elif item in GLOBAL_VALUE_OPTIONS:
            index += 2
        else:
            index += 1
    return -1


def opt(argv, name, default=None):
    for i, item in enumerate(argv):
        if item == name and i + 1 < len(argv):
            return argv[i + 1]
        if item.startswith(name + "="):
            return item.split("=", 1)[1]
    return default


def parse_int(value, default=None):
    if value is None:
        return default
    text = str(value).strip()
    return int(text, 16) if text.lower().startswith("0x") else int(text, 10)


def parse_args(command, tail, parttype):
    values = [x for x in tail if not x.startswith("--")]
    args = {
        "parttype": parttype,
        "directory": values[0] if command in {"gpt", "rl", "wl"} and values else str(BACKUP_DIR),
        "filename": (
            values[1] if command in {"r", "w"} and len(values) > 1 else
            values[2] if command in {"rs", "ro", "wo"} and len(values) > 2 else
            values[0] if command in {"rf", "wf", "footer"} and values else None
        ),
        "partitionname": values[0] if command in {"r", "w", "e", "es"} and values else "",
        "offset": values[0] if command in {"ro", "wo"} and values else opt(tail, "--offset"),
        "length": values[1] if command in {"ro", "wo"} and len(values) > 1 else opt(tail, "--length"),
        "startsector": values[0] if command in {"rs", "ess"} and values else None,
        "sectors": values[1] if command in {"rs", "ess", "es"} and len(values) > 1 else None,
        "skip": opt(tail, "--skip"),
        "subcmd": None, "rpmb_subcmd": None, "sector": opt(tail, "--sector"),
        "rpmbkey": opt(tail, "--rpmbkey"), "flag": None, "critical": False,
        "address": None, "data": None, "mountpoint": None, "rw": False,
    }
    if command == "da":
        if not values:
            raise ValueError("缺少 DA 子命令")
        args["subcmd"] = values[0]
        sub = values[0]
        rest = tail[1:]
        rest_values = [x for x in rest if not x.startswith("--")]
        if sub == "seccfg":
            args["flag"] = rest_values[0] if rest_values else "unlock"
        elif sub == "rpmb":
            if not rest_values:
                raise ValueError("缺少 RPMB 操作类型")
            args["rpmb_subcmd"] = rest_values[0]
            args["filename"] = rest_values[1] if len(rest_values) > 1 else "rpmb.bin"
            args["sector"] = opt(rest, "--sector")
            args["sectors"] = opt(rest, "--sectors")
        elif sub == "peek":
            args["address"] = rest_values[0] if rest_values else None
            args["length"] = rest_values[1] if len(rest_values) > 1 else None
            args["filename"] = opt(rest, "--filename")
        elif sub == "poke":
            args["address"] = rest_values[0] if rest_values else None
            args["data"] = rest_values[1] if len(rest_values) > 1 else None
            args["filename"] = opt(rest, "--filename")
        elif sub in {"memdump", "memdram"}:
            args["directory"] = rest_values[0] if rest_values else str(BACKUP_DIR)
    return SimpleNamespace(**args)


def expected_transfer(command, tail, parttype):
    values = [x for x in tail if not x.startswith("--")]
    try:
        if command in {"r", "w", "e", "es"} and values and (parttype in (None, "", "user")):
            sizes = {p["name"].lower(): p["size_bytes"] for p in partitions}
            return sum(sizes.get(name.lower(), 0) for name in values[0].split(","))
        if command in {"ro", "wo"} and len(values) > 1:
            return parse_int(values[1], 0)
        if command == "rs" and len(values) > 1:
            return parse_int(values[1], 0) * int(getattr(mtk.daloader.daconfig, "pagesize", 512))
        if command in {"rf", "wf"}:
            store = mtk.daloader.daconfig.storage
            area = parttype or "user"
            if area == "user":
                return int(store.flashsize)
            if area == "boot1":
                return int(store.ufs.lu1_size if store.flashtype == "ufs" else store.emmc.boot1_size)
            if area == "boot2":
                return int(store.ufs.lu2_size if store.flashtype == "ufs" else store.emmc.boot2_size)
            if area == "rpmb":
                return int(store.ufs.lu1_size if store.flashtype == "ufs" else store.emmc.rpmb_size)
    except Exception:
        return 0
    return 0


def execute_one(argv, step, total):
    global progress_total
    index = command_index(argv)
    if index < 0:
        raise ValueError("未找到受支持的 DA 命令")
    command = argv[index]
    if command not in COMMANDS:
        raise ValueError("此命令不支持持久 DA 会话")
    tail = argv[index + 1:]
    parttype = opt(argv, "--parttype")
    args = parse_args(command, tail, parttype)
    progress_total = expected_transfer(command, tail, parttype)
    with lock:
        job["step"] = step
        job["total_steps"] = total
        job["current_progress"] = 0
        job["progress_text"] = ""
        job["progress"] = int((step - 1) * 100 / max(1, total))
    add_log(f"[SESSION] [{step}/{total}] {command} {' '.join(tail)}".strip())

    if command == "printgpt":
        output = io.StringIO()
        _data, table = mtk.daloader.get_gpt()
        if table is None:
            raise RuntimeError("DA 会话读取 GPT 失败")
        with contextlib.redirect_stdout(output):
            table.print()
        for line in output.getvalue().splitlines():
            add_log(line)
        store_gpt(table)
        return
    if command == "gpt":
        output = io.StringIO()
        with contextlib.redirect_stdout(output), contextlib.redirect_stderr(output):
            da_handler.handle_da_cmds(mtk, command, args)
        target_dir = Path(args.directory).expanduser()
        if not target_dir.is_absolute():
            target_dir = HOME / target_dir
        for name in ("gpt.bin", "gpt_backup.bin"):
            target = target_dir / name
            if target.is_file():
                try:
                    os.chown(target, RUN_UID, RUN_GID)
                except OSError:
                    pass
        for line in output.getvalue().splitlines():
            add_log(line)
        return

    if command == "da" and args.subcmd == "generatekeys":
        mtk.config.hwparam_path = str(BACKUP_DIR)
        result = mtk.daloader.keys()
        if not result:
            raise RuntimeError("DA 密钥生成失败或没有返回结果")
        with lock:
            keys.clear()
            for key, value in result.items():
                if value is not None:
                    keys[str(key)] = value.hex() if isinstance(value, bytes) else str(value)
        stamp = datetime.now().strftime("%Y%m%d_%H%M%S_%f")
        target = BACKUP_DIR / f"hwparam_{stamp}.json"
        target.write_text(json.dumps(result, ensure_ascii=False, indent=2, default=lambda x: x.hex() if isinstance(x, bytes) else str(x)), encoding="utf-8")
        try:
            os.chown(target, RUN_UID, RUN_GID)
        except OSError:
            pass
        add_log("[SESSION] 密钥结果已保存：" + str(target))
        return

    output = io.StringIO()
    with contextlib.redirect_stdout(output), contextlib.redirect_stderr(output):
        da_handler.handle_da_cmds(mtk, command, args)
    captured = output.getvalue()
    for line in captured.splitlines():
        add_log(line)
    lower = captured.lower()
    if any(word in lower for word in ("failed to", "error reading", "couldn't detect", "failed to dump", "failed to write")):
        raise RuntimeError(captured.strip().splitlines()[-1])
    # Verify read outputs rather than reporting success when no data was produced.
    file_name = args.filename if command in {"r", "rf", "rs", "ro", "footer"} else None
    if command == "da" and args.subcmd == "rpmb" and args.rpmb_subcmd == "r":
        file_name = args.filename
    if file_name:
        output_path = Path(file_name).expanduser()
        if not output_path.is_absolute():
            output_path = HOME / output_path
        if not output_path.is_file() or output_path.stat().st_size <= 0:
            raise RuntimeError("命令结束但没有生成有效输出文件：" + str(output_path))
        try:
            os.chown(output_path, RUN_UID, RUN_GID)
        except OSError:
            pass
        size = output_path.stat().st_size
        digest = hashlib.sha256(output_path.read_bytes()).hexdigest()
        with lock:
            job["size_bytes"] = size
            job["sha256"] = digest
        add_log(f"[SESSION] 文件完成：{output_path.name} · {format_size(size)} · SHA-256 {digest}")
    add_log(f"[SESSION] 命令完成：{command}")


def run_worker(commands, kind):
    global job, session_state, session_error, progress_total, mtk, da_handler
    try:
        with operation_lock:
            for index, argv in enumerate(commands, 1):
                if cancel_event.is_set():
                    raise InterruptedError("任务已被用户停止")
                execute_one(argv, index, len(commands))
                if cancel_event.is_set():
                    raise InterruptedError("任务已被用户停止")
        with lock:
            job["running"] = False
            job["exit_code"] = 0
            job["finished_at"] = datetime.now().isoformat(timespec="seconds")
            job["progress"] = 100
            job["current_progress"] = 100
            job["progress_text"] = "任务完成"
            job["error"] = None
        add_log("[SESSION] 所有命令完成，DA 会话继续保持连接。")
    except InterruptedError as exc:
        add_log("[SESSION] " + str(exc))
        with lock:
            job["running"] = False
            job["exit_code"] = -1
            job["finished_at"] = datetime.now().isoformat(timespec="seconds")
            job["cancelled"] = True
            job["stop_requested"] = False
            job["error"] = str(exc)
            session_state = "disconnected"
            session_error = "停止操作时关闭了 USB/DA 传输，请重新连接设备。"
            device["stage"] = "已停止，需要重新连接"
            mtk = None
            da_handler = None
    except BaseException as exc:
        message = str(exc) or exc.__class__.__name__
        add_log("[SESSION] 操作失败：" + message)
        with lock:
            job["running"] = False
            job["exit_code"] = -1
            job["finished_at"] = datetime.now().isoformat(timespec="seconds")
            job["error"] = message
            job["stop_requested"] = False
            if mtk is None or getattr(mtk, "daloader", None) is None:
                session_state = "disconnected"
                session_error = message
    finally:
        progress_total = 0


def start_run(commands, kind):
    global job
    if not isinstance(commands, list) or not commands or len(commands) > 32:
        raise ValueError("命令列表为空或数量超过限制")
    for argv in commands:
        if not isinstance(argv, list) or not argv or command_index(argv) < 0:
            raise ValueError("命令参数格式无效")
    with lock:
        if session_state != "ready" or mtk is None or da_handler is None:
            raise RuntimeError("设备 DA 会话未就绪，请先连接设备")
        if job.get("running"):
            raise RuntimeError("已有任务正在运行")
        cancel_event.clear()
        job = {
            "kind": kind, "running": True, "exit_code": None,
            "started_at": datetime.now().isoformat(timespec="seconds"),
            "finished_at": None, "error": None, "cancelled": False,
            "stop_requested": False, "step": 0, "total_steps": len(commands),
            "progress": 0, "current_progress": 0, "progress_text": "准备执行",
            "size_bytes": None, "sha256": None,
        }
    threading.Thread(target=run_worker, args=(commands, kind), name="mtk-session-operation", daemon=True).start()


def stop_session():
    global session_state, session_error, mtk, da_handler
    with lock:
        if not job.get("running"):
            raise RuntimeError("当前没有正在运行的任务")
        job["stop_requested"] = True
        cancel_event.set()
        current = mtk
    add_log("[SESSION] 收到停止请求，关闭当前 USB/DA 传输以中断阻塞 I/O。")
    if current is not None:
        try:
            transport = current.port.cdc
            try:
                transport.close(reset=False)
            except TypeError:
                transport.close()
        except Exception as exc:
            add_log("[SESSION] USB 关闭请求：" + str(exc))
    with lock:
        session_state = "disconnected"
        session_error = "任务已终止，需要重新连接设备。"
        device["stage"] = "已停止，需要重新连接"
        mtk = None
        da_handler = None


def disconnect():
    global session_state, session_error, mtk, da_handler
    cancel_event.set()
    close_transport()
    with lock:
        session_state = "disconnected"
        session_error = ""
        device["stage"] = "设备已断开"
        mtk = None
        da_handler = None


def snapshot(include_logs=False):
    with lock:
        return {
            "ok": True,
            "session": {"state": session_state, "ready": session_state == "ready", "error": session_error},
            "job": dict(job),
            "device": dict(device),
            "partitions": list(partitions),
            "keys": dict(keys),
            "logs": list(logs[-500:]) if include_logs else [],
        }


def authorized(headers):
    import hmac
    value = headers.get("Authorization", "")
    candidate = value[7:].strip() if value.startswith("Bearer ") else ""
    return bool(TOKEN and candidate) and hmac.compare_digest(candidate, TOKEN)


class Handler(BaseHTTPRequestHandler):
    server_version = "MTKDeviceSession/1.0"

    def log_message(self, fmt, *args):
        return

    def send_json(self, code, payload):
        raw = json.dumps(payload, ensure_ascii=False).encode("utf-8")
        self.send_response(code)
        self.send_header("Content-Type", "application/json; charset=utf-8")
        self.send_header("Content-Length", str(len(raw)))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(raw)

    def read_body(self):
        length = int(self.headers.get("Content-Length", "0"))
        if length <= 0 or length > 1024 * 1024:
            raise ValueError("请求体无效")
        value = json.loads(self.rfile.read(length).decode("utf-8"))
        if not isinstance(value, dict):
            raise ValueError("请求体必须是 JSON 对象")
        return value

    def do_GET(self):
        if self.path == "/health":
            self.send_json(200, {"ok": True, "session": session_state})
            return
        if not authorized(self.headers):
            self.send_json(401, {"ok": False, "error": "令牌无效"})
            return
        if self.path == "/state":
            self.send_json(200, snapshot(self.headers.get("X-Include-Logs") == "1"))
            return
        self.send_json(404, {"ok": False, "error": "接口不存在"})

    def do_POST(self):
        if not authorized(self.headers):
            self.send_json(401, {"ok": False, "error": "令牌无效"})
            return
        try:
            body = self.read_body()
            if self.path == "/connect":
                options = {
                    "preloader": str(body.get("preloader", "")),
                    "loader": str(body.get("loader", "")),
                    "serial_port": str(body.get("serial_port", "")),
                    "iot": bool(body.get("iot", False)),
                }
                start_connect(options)
                self.send_json(202, {"ok": True, "message": "正在连接设备并初始化 DA"})
                return
            if self.path == "/run":
                commands = body.get("commands")
                if not isinstance(commands, list):
                    raise ValueError("命令列表格式无效")
                start_run(commands, str(body.get("kind", "GUI 操作")))
                self.send_json(202, {"ok": True, "message": "任务已提交到持久 DA 会话"})
                return
            if self.path == "/stop":
                stop_session()
                self.send_json(202, {"ok": True, "message": "已请求终止任务"})
                return
            if self.path == "/disconnect":
                disconnect()
                self.send_json(200, {"ok": True, "message": "设备会话已断开"})
                return
            raise ValueError("接口不存在")
        except Exception as exc:
            self.send_json(400, {"ok": False, "error": str(exc)})


def main():
    if not TOKEN:
        raise SystemExit("缺少访问令牌")
    if not MTK_DIR.is_dir():
        raise SystemExit(f"找不到 MTKClient 目录：{MTK_DIR}")
    BACKUP_DIR.mkdir(parents=True, exist_ok=True)
    os.chdir(MTK_DIR)
    server = ThreadingHTTPServer((HOST, PORT), Handler)
    server.daemon_threads = True
    add_log(f"[SESSION] 持久 DA 服务启动：{HOST}:{PORT}")
    try:
        server.serve_forever(poll_interval=0.5)
    finally:
        disconnect()
        server.server_close()


if __name__ == "__main__":
    main()
