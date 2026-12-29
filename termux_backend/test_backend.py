"""Small, host-side tests for the MTKClient command bridge parser."""
from __future__ import annotations

import os
import sys
import tempfile
import unittest
from pathlib import Path

_test_home = tempfile.TemporaryDirectory(prefix="mtkclient-backend-test-")
os.environ["HOME"] = _test_home.name
sys.path.insert(0, str(Path(__file__).resolve().parent))

import backend  # noqa: E402


class CommandParserTests(unittest.TestCase):
    def test_parse_gpt_partition_line(self) -> None:
        parsed = backend.parse_partition_line(
            "boot: Offset 0x100000, Length 0x400000, Flags 0x0"
        )
        self.assertIsNotNone(parsed)
        self.assertEqual(parsed["name"], "boot")
        self.assertEqual(parsed["offset"], "0x100000")
        self.assertEqual(parsed["length"], "0x400000")
        self.assertEqual(parsed["size_bytes"], 0x400000)

    def test_parse_upstream_fixed_width_gpt_line(self) -> None:
        parsed = backend.parse_partition_line(
            "boot:               Offset 0x0000000000100000, "
            "Length 0x0000000000400000, Flags 0x00000000"
        )
        self.assertIsNotNone(parsed)
        self.assertEqual(parsed["name"], "boot")
        self.assertEqual(parsed["offset"], "0x0000000000100000")
        self.assertEqual(parsed["length"], "0x0000000000400000")

    def test_parse_gpt_line_with_logger_prefix(self) -> None:
        parsed = backend.parse_partition_line(
            "INFO:root: userdata:          Offset 0x0000000000500000, "
            "Length 0x0000000001000000, Flags 0x00000000"
        )
        self.assertIsNotNone(parsed)
        self.assertEqual(parsed["name"], "userdata")
        self.assertEqual(parsed["size_bytes"], 0x1000000)

    def test_parse_gpt_partition_line_with_ansi_color(self) -> None:
        parsed = backend.parse_partition_line(
            "\033[32muserdata: Offset 0x500000, Length 0x1000000, Flags 0x0\033[0m"
        )
        self.assertIsNotNone(parsed)
        self.assertEqual(parsed["name"], "userdata")
        self.assertEqual(parsed["size_bytes"], 0x1000000)

    def test_custom_backup_directory_accepts_relative_home_path(self) -> None:
        result = backend.resolve_backup_directory("Backups/MTKClient")
        self.assertEqual(result, Path(_test_home.name) / "Backups" / "MTKClient")
        self.assertTrue(result.is_dir())

    def test_custom_backup_directory_rejects_paths_outside_termux_home(self) -> None:
        with self.assertRaises(ValueError):
            backend.resolve_backup_directory("/tmp/mtkclient-outside-home")

    def test_set_backup_directory_persists_configuration(self) -> None:
        old_directory = backend.BACKUP_DIR
        config_file = backend.BACKUP_DIR_CONFIG
        try:
            result = backend.set_backup_directory("Backups/Persistent")
            self.assertEqual(backend.BACKUP_DIR, result)
            self.assertEqual(config_file.read_text(encoding="utf-8").strip(), str(result))
        finally:
            backend.BACKUP_DIR = old_directory
            config_file.unlink(missing_ok=True)
    def test_accepts_original_global_options_before_command(self) -> None:
        argv = backend.normalize_argv("--preloader ~/firmware/preloader.bin --vid 0e8d printgpt")
        self.assertEqual(argv[0], "--preloader")
        self.assertEqual(argv[1], str(Path(_test_home.name) / "firmware/preloader.bin"))
        self.assertEqual(argv[-1], "printgpt")
        self.assertEqual(backend.find_command_index(argv), len(argv) - 1)

    def test_accepts_terminal_prefix(self) -> None:
        argv = backend.normalize_argv("python mtk.py --debugmode r boot boot.bin")
        self.assertEqual(argv, ["--debugmode", "r", "boot", "boot.bin"])

    def test_rejects_unknown_commands(self) -> None:
        with self.assertRaises(ValueError):
            backend.normalize_argv("rm -rf /")

    def test_requires_confirmation_for_partition_write(self) -> None:
        argv = backend.normalize_argv("--preloader loader.bin w boot patched_boot.bin")
        self.assertTrue(backend.command_requires_confirmation(argv))

    def test_optional_serialport_with_equals_preserves_command(self) -> None:
        argv = backend.normalize_argv("--serialport=DETECT printgpt")
        self.assertEqual(argv, ["--serialport=DETECT", "printgpt"])

    def test_existing_output_is_never_overwritten_by_bridge(self) -> None:
        target = Path(_test_home.name) / "existing.bin"
        target.write_bytes(b"keep-me")
        with self.assertRaises(RuntimeError):
            backend.launch_argv(["r", "boot", str(target)], "test", output=target)
        self.assertEqual(target.read_bytes(), b"keep-me")

    def test_requires_confirmation_for_da_seccfg(self) -> None:
        argv = backend.normalize_argv("da seccfg unlock")
        self.assertTrue(backend.command_requires_confirmation(argv))

    def test_read_commands_do_not_require_confirmation(self) -> None:
        argv = backend.normalize_argv("--debugmode printgpt")
        self.assertFalse(backend.command_requires_confirmation(argv))

    def test_infers_partial_read_output_file(self) -> None:
        argv = backend.normalize_argv("r boot ~/mtk-backup/boot.bin")
        self.assertEqual(
            backend.infer_output_path(argv),
            Path(_test_home.name) / "mtk-backup/boot.bin",
        )

    def test_stage2_commands_are_accepted(self) -> None:
        argv = backend.normalize_argv("stage2 memread 0x200000 0x100")
        self.assertEqual(argv, ["__stage2__", "memread", "0x200000", "0x100"])

    def test_stage2_memory_write_requires_confirmation(self) -> None:
        argv = backend.normalize_argv("stage2 memwrite 0x200000 11223344")
        self.assertTrue(backend.command_requires_confirmation(argv))

    def test_stage2_read_does_not_require_confirmation(self) -> None:
        argv = backend.normalize_argv("stage2 memread 0x200000 0x100")
        self.assertFalse(backend.command_requires_confirmation(argv))

    def test_gui_sequence_rejects_existing_output_file(self) -> None:
        target = Path(_test_home.name) / "existing_gui_read.bin"
        target.write_bytes(b"do-not-overwrite")
        with self.assertRaises(RuntimeError):
            backend.launch_sequence([f"r boot {target}"], "GUI read")
        self.assertEqual(target.read_bytes(), b"do-not-overwrite")

    def test_stop_request_is_queued_during_process_startup(self) -> None:
        old_job = backend.job
        old_process = backend.active_process
        old_cancelled = backend.cancel_requested
        try:
            backend.job = {
                "running": True,
                "kind": "读取 GPT",
                "stop_requested": False,
            }
            backend.active_process = None
            backend.cancel_requested = False

            backend.stop_current()

            self.assertTrue(backend.cancel_requested)
            self.assertTrue(backend.job["stop_requested"])
        finally:
            backend.job = old_job
            backend.active_process = old_process
            backend.cancel_requested = old_cancelled

    def test_stopping_batch_removes_only_active_partial_output(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            completed = root / "completed_partition.bin"
            active_partial = root / "active_partial.bin"
            completed.write_bytes(b"complete")
            active_partial.write_bytes(b"partial")
            backend.remove_partial_output(active_partial, "停止的未完成")
            self.assertTrue(completed.is_file())
            self.assertEqual(completed.read_bytes(), b"complete")
            self.assertFalse(active_partial.exists())

    def test_publish_hwparam_copies_new_file_to_backup_directory(self) -> None:
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            old_mtk = backend.MTK_DIR
            old_backup = backend.BACKUP_DIR
            try:
                backend.MTK_DIR = root / "mtkclient"
                backend.BACKUP_DIR = root / "backup"
                backend.MTK_DIR.mkdir()
                backend.BACKUP_DIR.mkdir()
                source = backend.MTK_DIR / "hwparam.json"
                source.write_text('{"rpmbkey":"abcd"}', encoding="utf-8")
                result = backend.publish_hwparam()
                self.assertIsNotNone(result)
                self.assertEqual(result.read_text(encoding="utf-8"), '{"rpmbkey":"abcd"}')
            finally:
                backend.MTK_DIR = old_mtk
                backend.BACKUP_DIR = old_backup

    def test_failed_gpt_refresh_preserves_last_successful_partition_table(self) -> None:
        old_partitions = backend.partitions
        old_job = backend.job
        old_contents = backend.PARTITIONS_FILE.read_bytes() if backend.PARTITIONS_FILE.exists() else None
        expected = [
            {"name": "boot", "offset": "0x100000", "length": "0x400000", "size_bytes": 0x400000}
        ]
        try:
            backend.partitions = list(expected)
            backend.PARTITIONS_FILE.write_text(
                __import__("json").dumps(expected, ensure_ascii=False),
                encoding="utf-8",
            )
            backend.job = {"error": None}
            updated = backend.apply_gpt_result({}, 0)
            self.assertFalse(updated)
            self.assertEqual(backend.partitions, expected)
            self.assertEqual(
                __import__("json").loads(backend.PARTITIONS_FILE.read_text(encoding="utf-8")),
                expected,
            )
            self.assertIn("已保留", backend.job["error"])
        finally:
            backend.partitions = old_partitions
            backend.job = old_job
            if old_contents is None:
                backend.PARTITIONS_FILE.unlink(missing_ok=True)
            else:
                backend.PARTITIONS_FILE.write_bytes(old_contents)

    def test_successful_gpt_refresh_replaces_partition_table(self) -> None:
        old_partitions = backend.partitions
        old_job = backend.job
        old_contents = backend.PARTITIONS_FILE.read_bytes() if backend.PARTITIONS_FILE.exists() else None
        previous = [
            {"name": "oldboot", "offset": "0x1000", "length": "0x1000", "size_bytes": 0x1000}
        ]
        current = {
            "userdata@0x500000": {
                "name": "userdata", "offset": "0x500000",
                "length": "0x1000000", "size_bytes": 0x1000000
            }
        }
        try:
            backend.partitions = list(previous)
            backend.job = {"error": "old error"}
            updated = backend.apply_gpt_result(current, 0)
            self.assertTrue(updated)
            self.assertEqual([p["name"] for p in backend.partitions], ["userdata"])
            self.assertIsNone(backend.job["error"])
        finally:
            backend.partitions = old_partitions
            backend.job = old_job
            if old_contents is None:
                backend.PARTITIONS_FILE.unlink(missing_ok=True)
            else:
                backend.PARTITIONS_FILE.write_bytes(old_contents)

    def test_device_identity_is_not_lost_on_unrelated_task_output(self) -> None:
        old_device = dict(backend.device_info)
        try:
            backend.device_info.update({
                "chip": "MT6580",
                "hwcode": "0x6580",
                "mode": "Preloader",
                "stage": "已进入 Preloader 模式",
            })
            backend.add_log("[GUI] 正在刷新 GPT")
            self.assertEqual(backend.device_info["chip"], "MT6580")
            self.assertEqual(backend.device_info["hwcode"], "0x6580")
            self.assertEqual(backend.device_info["mode"], "Preloader")
        finally:
            backend.device_info.clear()
            backend.device_info.update(old_device)

    def test_add_log_extracts_device_connection_info(self) -> None:
        backend.add_log("CPU: MT6580()")
        backend.add_log("HW code: 0x6580")
        backend.add_log("Device is in Preloader-Mode.")
        backend.add_log("DaHandler - Device is unprotected.")
        self.assertIn("MT6580", backend.device_info["chip"])
        self.assertEqual(backend.device_info["hwcode"], "0x6580")
        self.assertEqual(backend.device_info["mode"], "Preloader")
        self.assertEqual(backend.device_info["stage"], "已进入 Preloader 模式")
        self.assertIn("未启用", backend.device_info["security"])

    def test_add_log_parses_original_cli_progress_percentage(self) -> None:
        backend.job.update({"step": 2, "total_steps": 4, "progress": 25, "current_progress": 0})
        backend.add_log("Progress: |█████-----| 50.0% (0x100/0x200), 1.25 MB/s left")
        self.assertEqual(backend.job["current_progress"], 50)
        self.assertEqual(backend.job["progress"], 37)
        self.assertIn("1.25 MB/s", backend.job["progress_text"])

    def test_gui_sequence_requires_confirmation_for_erase(self) -> None:
        with self.assertRaises(ValueError):
            backend.launch_sequence(["e cache"], "GUI erase")

    def test_da_rpmb_read_output_is_tracked_for_stop_cleanup(self) -> None:
        argv = backend.normalize_argv("da rpmb r /tmp/mtk-rpmb-test.bin")
        self.assertEqual(backend.infer_output_path(argv), Path("/tmp/mtk-rpmb-test.bin"))

    def test_multi_command_requires_confirmation(self) -> None:
        argv = backend.normalize_argv('multi "printgpt;reset"')
        self.assertTrue(backend.command_requires_confirmation(argv))


if __name__ == "__main__":
    unittest.main()
