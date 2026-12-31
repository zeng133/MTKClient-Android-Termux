package com.zeng133.mtkclientmobile

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder
import java.util.Locale
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.input.nestedscroll.nestedScroll
import top.yukonga.miuix.kmp.blur.layerBackdrop
import top.yukonga.miuix.kmp.blur.rememberLayerBackdrop
import top.yukonga.miuix.kmp.material.isRenderEffectSupported
import top.yukonga.miuix.kmp.material.isRuntimeShaderSupported
import top.yukonga.miuix.kmp.basic.Button as MiuixButton
import top.yukonga.miuix.kmp.basic.ButtonDefaults as MiuixButtonDefaults
import top.yukonga.miuix.kmp.basic.Card as MiuixCard
import top.yukonga.miuix.kmp.basic.CardDefaults as MiuixCardDefaults
import top.yukonga.miuix.kmp.basic.Checkbox as MiuixCheckbox
import top.yukonga.miuix.kmp.basic.HorizontalDivider as MiuixHorizontalDivider
import top.yukonga.miuix.kmp.basic.Icon as MiuixIcon
import top.yukonga.miuix.kmp.basic.LinearProgressIndicator as MiuixLinearProgressIndicator
import top.yukonga.miuix.kmp.basic.MiuixScrollBehavior
import top.yukonga.miuix.kmp.basic.TopAppBar as MiuixTopAppBar
import top.yukonga.miuix.kmp.basic.NavigationBar as MiuixNavigationBar
import top.yukonga.miuix.kmp.basic.NavigationBarDisplayMode
import top.yukonga.miuix.kmp.basic.NavigationBarItem as MiuixNavigationBarItem
import top.yukonga.miuix.kmp.basic.Scaffold as MiuixScaffold
import top.yukonga.miuix.kmp.basic.Surface as MiuixSurface
import top.yukonga.miuix.kmp.basic.Switch as MiuixSwitch
import top.yukonga.miuix.kmp.basic.Text
import top.yukonga.miuix.kmp.basic.TextButton as MiuixTextButton
import top.yukonga.miuix.kmp.basic.TextField as MiuixTextField
import top.yukonga.miuix.kmp.icon.MiuixIcons
import top.yukonga.miuix.kmp.icon.symbol.Delete
import top.yukonga.miuix.kmp.icon.symbol.Device
import top.yukonga.miuix.kmp.icon.symbol.Edit
import top.yukonga.miuix.kmp.icon.symbol.Key
import top.yukonga.miuix.kmp.icon.symbol.Log1
import top.yukonga.miuix.kmp.icon.symbol.More
import top.yukonga.miuix.kmp.icon.symbol.Read
import top.yukonga.miuix.kmp.icon.symbol.Settings
import top.yukonga.miuix.kmp.overlay.OverlayDialog
import top.yukonga.miuix.kmp.preference.ArrowPreference
import top.yukonga.miuix.kmp.preference.SwitchPreference
import top.yukonga.miuix.kmp.preference.OverlayDropdownPreference
import top.yukonga.miuix.kmp.symbol.VariableSymbol
import top.yukonga.miuix.kmp.symbol.rememberSymbolPainter
import top.yukonga.miuix.kmp.symbol.toImageVector
import top.yukonga.miuix.kmp.theme.ColorSchemeMode
import top.yukonga.miuix.kmp.theme.MiuixTheme
import top.yukonga.miuix.kmp.theme.ThemeController
import top.yukonga.miuix.kmp.utils.PressFeedbackType
import top.yukonga.miuix.kmp.utils.overScrollVertical

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Draw the app surface behind the Android navigation/gesture area.
        // Disable Android 10+ contrast scrim so it does not appear as a separate black block.
        window.navigationBarColor = android.graphics.Color.TRANSPARENT
        if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.Q) {
            window.isNavigationBarContrastEnforced = false
        }
        preferHighestRefreshMode()
        setContent { MtkApp() }
    }

    @Suppress("DEPRECATION")
    private fun preferHighestRefreshMode() {
        if (android.os.Build.VERSION.SDK_INT < android.os.Build.VERSION_CODES.M) return
        val display = windowManager.defaultDisplay
        val currentMode = display.mode
        val preferredMode = display.supportedModes
            .asSequence()
            .filter {
                it.physicalWidth == currentMode.physicalWidth &&
                    it.physicalHeight == currentMode.physicalHeight
            }
            .maxByOrNull { it.refreshRate }
            ?: return

        if (preferredMode.refreshRate > currentMode.refreshRate) {
            window.attributes = window.attributes.apply {
                preferredDisplayModeId = preferredMode.modeId
            }
        }
    }
}

@Immutable
private data class Part(val name: String, val offset: String, val length: String, val bytes: Long)
@Immutable
private data class RemoteFile(val name: String, val path: String, val bytes: Long)
@Immutable
private data class DeviceInfo(
    val chip: String = "",
    val hwcode: String = "",
    val mode: String = "",
    val security: String = "",
    val stage: String = ""
)
@Immutable
private data class JobState(
    val running: Boolean = false,
    val kind: String = "空闲",
    val exit: Int? = null,
    val cancelled: Boolean = false,
    val stopRequested: Boolean = false,
    val step: Int = 0,
    val totalSteps: Int = 0,
    val progress: Int = 0,
    val currentProgress: Int = 0,
    val progressText: String = "",
    val error: String = ""
)

@Immutable
private data class State(
    val device: DeviceInfo = DeviceInfo(),
    val parts: List<Part> = emptyList(),
    val logs: List<String> = emptyList(),
    val backups: List<RemoteFile> = emptyList(),
    val uploads: List<RemoteFile> = emptyList(),
    val backupDir: String = "~/mtk-backup"
)

@Immutable
private data class RemoteSnapshot(
    val state: State,
    val job: JobState
)

private val KEY_LINE_REGEX =
    Regex("^\\s*(RPMB2?|FDE|MTEE3?|SOCID|MEID|PROV)\\s*:\\s*([0-9a-fA-F]{16,})")

private fun JSONObject.safeString(name: String, fallback: String = ""): String =
    if (!has(name) || isNull(name)) fallback else optString(name, fallback)

private object BridgeApi {
    private const val BASE = "http://127.0.0.1:18765"
    const val CONFIRM_PHRASE = "我确认本操作可能修改设备"

    private fun request(path: String, token: String, method: String, body: JSONObject? = null): JSONObject {
        val c = URL(BASE + path).openConnection() as HttpURLConnection
        try {
            c.requestMethod = method
            c.connectTimeout = 2500
            c.readTimeout = 10000
            c.setRequestProperty("Authorization", "Bearer " + token)
            c.setRequestProperty("Accept", "application/json")
            if (body != null) {
                c.doOutput = true
                c.setRequestProperty("Content-Type", "application/json; charset=utf-8")
                c.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val json = JSONObject(stream?.bufferedReader()?.use { it.readText() } ?: "{}")
            if (code !in 200..299) error(json.optString("error", "HTTP " + code))
            return json
        } finally { c.disconnect() }
    }

    fun state(
        token: String,
        includeLogs: Boolean = false,
        includeBackups: Boolean = false,
        includeUploads: Boolean = false
    ): RemoteSnapshot {
        val query = buildList {
            if (includeLogs) add("logs=1")
            if (includeBackups) add("backups=1")
            if (includeUploads) add("uploads=1")
        }.joinToString("&")
        val path = if (query.isEmpty()) "/api/state" else "/api/state?$query"
        val j = request(path, token, "GET")
        val job = j.optJSONObject("job") ?: JSONObject()
        val deviceJson = j.optJSONObject("device") ?: JSONObject()
        val device = DeviceInfo(
            chip = deviceJson.safeString("chip"),
            hwcode = deviceJson.safeString("hwcode"),
            mode = deviceJson.safeString("mode"),
            security = deviceJson.safeString("security"),
            stage = deviceJson.safeString("stage")
        )
        val a = j.optJSONArray("partitions") ?: JSONArray()
        val parts = buildList {
            for (i in 0 until a.length()) {
                val p = a.optJSONObject(i) ?: continue
                add(Part(p.optString("name"), p.optString("offset"), p.optString("length"), p.optLong("size_bytes")))
            }
        }
        val logsArray = j.optJSONArray("logs") ?: JSONArray()
        val logs = buildList { for (i in 0 until logsArray.length()) add(logsArray.optString(i)) }
        fun files(key: String): List<RemoteFile> {
            val arr = j.optJSONArray(key) ?: JSONArray()
            return buildList {
                for (i in 0 until arr.length()) {
                    val f = arr.optJSONObject(i) ?: continue
                    add(RemoteFile(f.optString("name"), f.optString("path"), f.optLong("size_bytes")))
                }
            }
        }
        return RemoteSnapshot(
            state = State(
                device = device,
                parts = parts,
                logs = logs,
                backups = files("backup_files"),
                uploads = files("upload_files"),
                backupDir = j.safeString("backup_dir", "~/mtk-backup")
            ),
            job = JobState(
                running = job.optBoolean("running"),
                kind = job.safeString("kind", "空闲"),
                exit = if (job.has("exit_code") && !job.isNull("exit_code")) job.optInt("exit_code") else null,
                cancelled = job.optBoolean("cancelled"),
                stopRequested = job.optBoolean("stop_requested"),
                step = job.optInt("step"),
                totalSteps = job.optInt("total_steps"),
                progress = job.optInt("progress"),
                currentProgress = job.optInt("current_progress"),
                progressText = job.safeString("progress_text"),
                error = job.safeString("error")
            )
        )
    }

    fun health(): JSONObject {
        val connection = URL(BASE + "/health").openConnection() as HttpURLConnection
        try {
            connection.requestMethod = "GET"
            connection.connectTimeout = 1200
            connection.readTimeout = 1200
            connection.setRequestProperty("Accept", "application/json")
            val code = connection.responseCode
            val stream = if (code in 200..299) connection.inputStream else connection.errorStream
            val result = JSONObject(stream?.bufferedReader()?.use { it.readText() } ?: "{}")
            if (code !in 200..299) error(result.optString("error", "HTTP " + code))
            return result
        } finally {
            connection.disconnect()
        }
    }

    fun setBackupDirectory(token: String, path: String): String {
        val result = request(
            "/api/backup-dir",
            token,
            "POST",
            JSONObject().put("path", path)
        )
        return result.optString("backup_dir")
    }

    fun stop(token: String) = request("/api/stop", token, "POST", JSONObject())
    fun runGui(token: String, label: String, commands: List<String>, confirmation: String) =
        request("/api/gui/run", token, "POST",
            JSONObject().put("label", label).put("commands", JSONArray(commands)).put("confirmation", confirmation))

    fun upload(context: Context, token: String, uri: Uri, displayName: String): String {
        val size = context.contentResolver.query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)
            ?.use { cursor -> if (cursor.moveToFirst() && !cursor.isNull(0)) cursor.getLong(0) else -1L } ?: -1L
        if (size <= 0L) error("无法读取文件大小")
        val encodedName = URLEncoder.encode(displayName, "UTF-8")
        val c = URL(BASE + "/api/upload").openConnection() as HttpURLConnection
        try {
            c.requestMethod = "POST"
            c.connectTimeout = 10000
            c.readTimeout = 120000
            c.doOutput = true
            c.setRequestProperty("Authorization", "Bearer " + token)
            c.setRequestProperty("X-File-Name", encodedName)
            c.setRequestProperty("Content-Type", "application/octet-stream")
            c.setFixedLengthStreamingMode(size)
            val input = context.contentResolver.openInputStream(uri) ?: error("无法打开所选文件")
            input.use { source -> c.outputStream.use { target -> source.copyTo(target, 256 * 1024) } }
            val code = c.responseCode
            val stream = if (code in 200..299) c.inputStream else c.errorStream
            val json = JSONObject(stream?.bufferedReader()?.use { it.readText() } ?: "{}")
            if (code !in 200..299) error(json.optString("error", "上传失败 HTTP " + code))
            return json.optString("path")
        } finally { c.disconnect() }
    }

    fun download(context: Context, token: String, name: String, destination: Uri) {
        val encodedName = URLEncoder.encode(name, "UTF-8")
        val c = URL(BASE + "/api/download?name=" + encodedName).openConnection() as HttpURLConnection
        try {
            c.connectTimeout = 5000
            c.readTimeout = 120000
            c.setRequestProperty("Authorization", "Bearer " + token)
            val code = c.responseCode
            if (code !in 200..299) {
                val errorText = c.errorStream?.bufferedReader()?.use { it.readText() } ?: "下载失败 HTTP " + code
                error(errorText)
            }
            val output = context.contentResolver.openOutputStream(destination) ?: error("无法写入所选位置")
            c.inputStream.use { input -> output.use { input.copyTo(it, 256 * 1024) } }
        } finally { c.disconnect() }
    }
}

private object TermuxCommand {
    const val RUN_COMMAND_PERMISSION = "com.termux.permission.RUN_COMMAND"
    private const val RESULT_PENDING_INTENT = "com.termux.RUN_COMMAND_PENDING_INTENT"

    fun hasRunCommandPermission(context: Context): Boolean =
        context.checkSelfPermission(RUN_COMMAND_PERMISSION) == PackageManager.PERMISSION_GRANTED

    fun start(context: Context): Int {
        try {
            context.packageManager.getPackageInfo("com.termux", 0)
        } catch (_: Exception) {
            error("未安装 Termux。请先安装并初始化 Termux。")
        }

        if (!hasRunCommandPermission(context)) {
            error("缺少 Termux RUN_COMMAND 权限。请授予“在 Termux 环境中运行命令”权限后重试。")
        }

        val executionId = (System.currentTimeMillis() and 0x7fffffff).toInt()
        val callbackIntent = Intent(context, TermuxCommandResultReceiver::class.java).apply {
            putExtra(TermuxCommandResultReceiver.EXTRA_EXECUTION_ID, executionId)
        }
        val mutabilityFlag = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S) {
            PendingIntent.FLAG_MUTABLE
        } else {
            0
        }
        val resultPendingIntent = PendingIntent.getBroadcast(
            context,
            executionId,
            callbackIntent,
            PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_UPDATE_CURRENT or mutabilityFlag
        )

        val command = "bash \"\$HOME/mtkclient-gui/start_backend.sh\""
        val intent = Intent("com.termux.RUN_COMMAND").apply {
            setClassName("com.termux", "com.termux.app.RunCommandService")
            putExtra("com.termux.RUN_COMMAND_PATH", "/data/data/com.termux/files/usr/bin/bash")
            putExtra("com.termux.RUN_COMMAND_ARGUMENTS", arrayOf("-lc", command))
            putExtra("com.termux.RUN_COMMAND_WORKDIR", "/data/data/com.termux/files/home")
            putExtra("com.termux.RUN_COMMAND_BACKGROUND", true)
            putExtra("com.termux.RUN_COMMAND_SESSION_ACTION", "0")
            putExtra("com.termux.RUN_COMMAND_COMMAND_LABEL", "MTKClient Mobile 后端启动")
            putExtra("com.termux.RUN_COMMAND_COMMAND_DESCRIPTION", "启动本地 MTKClient API 服务并等待健康检查。")
            putExtra(RESULT_PENDING_INTENT, resultPendingIntent)
        }
        try {
            context.startService(intent)
        } catch (e: SecurityException) {
            error(
                "Termux 拒绝执行命令。请检查 allow-external-apps=true 和 RUN_COMMAND 权限。详情：" +
                    (e.message ?: "权限不足")
            )
        } catch (e: Exception) {
            error("无法调用 Termux RunCommandService：" + (e.message ?: e.javaClass.simpleName))
        }
        return executionId
    }
}

@Composable
private fun Checkbox(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    MiuixCheckbox(
        state = if (checked) ToggleableState.On else ToggleableState.Off,
        onClick = onCheckedChange?.let { callback -> { callback(!checked) } },
        modifier = modifier,
        enabled = enabled
    )
}

@Composable
private fun Switch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true
) {
    MiuixSwitch(
        checked = checked,
        onCheckedChange = onCheckedChange,
        modifier = modifier,
        enabled = enabled
    )
}

@Composable
private fun LinearProgressIndicator(
    progress: () -> Float,
    modifier: Modifier = Modifier
) {
    MiuixLinearProgressIndicator(progress = progress, modifier = modifier)
}

@Composable
private fun HorizontalDivider(
    modifier: Modifier = Modifier,
    thickness: androidx.compose.ui.unit.Dp = 1.dp,
    color: Color = MiuixTheme.colorScheme.dividerLine
) {
    MiuixHorizontalDivider(modifier = modifier, thickness = thickness, color = color)
}

/** Secondary action button using the official Miuix Button component. */
@Composable
private fun MiuixSecondaryButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit
) {
    MiuixButton(
        onClick = onClick,
        modifier = modifier,
        enabled = enabled,
        colors = MiuixButtonDefaults.buttonColors(),
        content = content
    )
}

private enum class Page(val title: String) {
    DEVICE("设备"), READ("读取"), WRITE("写入"), ERASE("擦除"), TOOLS("Flash Tools"),
    KEYS("Keys"), COMMAND("命令"), LOG("Debug Log"), MORE("设置")
}

@Composable
private fun MtkApp() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("mtkclient_mobile", Context.MODE_PRIVATE) }
    var token by remember { mutableStateOf(prefs.getString("token", "") ?: "") }
    var state by remember { mutableStateOf(State()) }
    var jobState by remember { mutableStateOf(JobState()) }
    var page by remember { mutableStateOf(Page.DEVICE) }
    var previousPage by remember { mutableStateOf(Page.MORE) }
    var message by remember { mutableStateOf("先启动 Termux 后端。") }
    var backendOnline by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    var selectedRead by remember { mutableStateOf(setOf<String>()) }
    var selectedErase by remember { mutableStateOf(setOf<String>()) }
    var writeFiles by remember { mutableStateOf(mapOf<String, String>()) }
    var dumpGpt by remember { mutableStateOf(true) }
    var commandLine by remember { mutableStateOf("printgpt") }
    var commandConfirmation by remember { mutableStateOf("") }
    var loaderPath by remember { mutableStateOf(prefs.getString("loader", "") ?: "") }
    var preloaderPath by remember { mutableStateOf(prefs.getString("preloader", "") ?: "") }
    var serialPort by remember { mutableStateOf(prefs.getString("serial_port", "") ?: "") }
    var iot by remember { mutableStateOf(prefs.getBoolean("iot", false)) }
    var themeMode by remember { mutableStateOf(prefs.getString("theme_mode", null) ?: if (prefs.contains("dark_mode")) { if (prefs.getBoolean("dark_mode", false)) "Dark" else "Light" } else "System") }
    var showConnectionSettings by remember { mutableStateOf(false) }
    var pendingUploadTarget by remember { mutableStateOf("") }
    var pendingDownloadName by remember { mutableStateOf("") }
    var pendingCommands by remember { mutableStateOf<List<String>>(emptyList()) }
    var pendingLabel by remember { mutableStateOf("") }
    var showConfirm by remember { mutableStateOf(false) }
    var riskConfirmText by remember { mutableStateOf("") }
    val scope = rememberCoroutineScope()

    fun applySnapshot(
        snapshot: RemoteSnapshot,
        includeLogs: Boolean = false,
        includeBackups: Boolean = false,
        includeUploads: Boolean = false
    ) {
        val nextState = snapshot.state.copy(
            logs = if (includeLogs) snapshot.state.logs else state.logs,
            backups = if (includeBackups) snapshot.state.backups else state.backups,
            uploads = if (includeUploads) snapshot.state.uploads else state.uploads
        )
        if (nextState != state) state = nextState
        if (snapshot.job != jobState) jobState = snapshot.job
    }

    fun launchBackendStart() {
        try {
            val executionId = TermuxCommand.start(context)
            prefs.edit().putInt("termux_pending_execution_id", executionId).apply()
            message = "已发送启动请求，正在等待 Termux 执行结果和后端健康检查…"
            scope.launch {
                busy = true
                try {
                    var readyHealth: JSONObject? = null
                    for (attempt in 0 until 30) {
                        val resultId = prefs.getInt("termux_result_execution_id", -1)
                        if (resultId == executionId) {
                            val termuxError = prefs.getInt("termux_result_error", -1)
                            val exitCode = prefs.getInt("termux_result_exit_code", -1)
                            if (termuxError != -1 || exitCode != 0) {
                                val details = listOf(
                                    prefs.getString("termux_result_errmsg", "").orEmpty(),
                                    prefs.getString("termux_result_stderr", "").orEmpty(),
                                    prefs.getString("termux_result_stdout", "").orEmpty()
                                ).filter { it.isNotBlank() }.joinToString("\n").takeLast(3500)
                                error(
                                    "Termux 启动脚本执行失败（err=$termuxError，exit=$exitCode）。" +
                                        if (details.isNotBlank()) "\n" + details
                                        else "\n请检查 ~/mtkclient-gui/backend.log 和 Termux 通知。"
                                )
                            }
                        }

                        val health = runCatching {
                            withContext(Dispatchers.IO) { BridgeApi.health() }
                        }.getOrNull()
                        val serviceReady = health?.let {
                            it.optBoolean("ok") &&
                                it.optBoolean("mtk_dir_ready") &&
                                it.optBoolean("python_ready") &&
                                it.optBoolean("su_ready")
                        } == true
                        if (serviceReady) {
                            readyHealth = health
                            break
                        }
                        delay(500)
                    }

                    if (readyHealth == null) {
                        val resultId = prefs.getInt("termux_result_execution_id", -1)
                        val details = if (resultId == executionId) {
                            listOf(
                                prefs.getString("termux_result_errmsg", "").orEmpty(),
                                prefs.getString("termux_result_stderr", "").orEmpty()
                            ).filter { it.isNotBlank() }.joinToString("\n").takeLast(2500)
                        } else ""
                        error(
                            "后端未通过 15 秒健康检查。" +
                                if (details.isNotBlank()) "\nTermux 返回：\n" + details
                                else "\n请检查 Termux 的 allow-external-apps=true、Root 授权及 ~/mtkclient-gui/backend.log。"
                        )
                    }

                    backendOnline = true
                    if (token.isBlank()) {
                        message = "后端启动成功，请填写 ~/.config/mtkclient-gui/token 中的访问令牌。"
                    } else {
                        applySnapshot(withContext(Dispatchers.IO) { BridgeApi.state(token.trim()) })
                        message = "Termux 后端已启动并通过健康检查。"
                    }
                } catch (e: Exception) {
                    message = "后端启动/连接失败：" + (e.message ?: "未知错误")
                } finally {
                    busy = false
                }
            }
        } catch (e: Exception) {
            message = "启动失败：" + (e.message ?: "未知错误")
        }
    }

    val runCommandPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            launchBackendStart()
        } else {
            message = "未授予 Termux RUN_COMMAND 权限。请在应用权限页开启“在 Termux 环境中运行命令”。"
        }
    }

    val openDocument = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null && token.isNotBlank()) {
            scope.launch {
                try {
                    busy = true
                    val uploadedPath = withContext(Dispatchers.IO) {
                        BridgeApi.upload(context, token.trim(), uri, queryDisplayName(context, uri))
                    }
                    when {
                        pendingUploadTarget == "loader" -> {
                            loaderPath = uploadedPath
                            prefs.edit().putString("loader", uploadedPath).apply()
                        }
                        pendingUploadTarget == "preloader" -> {
                            preloaderPath = uploadedPath
                            prefs.edit().putString("preloader", uploadedPath).apply()
                        }
                        pendingUploadTarget.startsWith("partition:") -> {
                            val part = pendingUploadTarget.removePrefix("partition:")
                            writeFiles = writeFiles + (part to uploadedPath)
                        }
                        pendingUploadTarget.startsWith("flash:") -> {
                            val area = pendingUploadTarget.removePrefix("flash:")
                            writeFiles = writeFiles + ("__flash_" + area to uploadedPath)
                        }
                    }
                    applySnapshot(
                        withContext(Dispatchers.IO) { BridgeApi.state(token.trim(), includeUploads = true) },
                        includeUploads = true
                    )
                    message = "文件已导入 Termux：" + uploadedPath
                } catch (e: Exception) {
                    message = "文件导入失败：" + e.message
                } finally {
                    busy = false
                    pendingUploadTarget = ""
                }
            }
        } else pendingUploadTarget = ""
    }

    val openMultipleDocuments = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isNotEmpty() && token.isNotBlank()) {
            scope.launch {
                try {
                    busy = true
                    var mapped = writeFiles
                    var matched = 0
                    for (uri in uris) {
                        val displayName = queryDisplayName(context, uri)
                        val uploadedPath = withContext(Dispatchers.IO) {
                            BridgeApi.upload(context, token.trim(), uri, displayName)
                        }
                        val stem = displayName.substringBeforeLast('.', displayName).lowercase(Locale.ROOT)
                        val target = state.parts.firstOrNull { it.name.lowercase(Locale.ROOT) == stem }
                        if (target != null) {
                            mapped = mapped + (target.name to uploadedPath)
                            matched++
                        }
                    }
                    writeFiles = mapped
                    applySnapshot(
                        withContext(Dispatchers.IO) { BridgeApi.state(token.trim(), includeUploads = true) },
                        includeUploads = true
                    )
                    message = "已导入 " + uris.size + " 个文件，自动匹配 " + matched + " 个分区镜像。"
                } catch (e: Exception) {
                    message = "批量导入失败：" + e.message
                } finally {
                    busy = false
                }
            }
        }
    }

    val createDocument = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val name = pendingDownloadName
        if (uri != null && name.isNotBlank() && token.isNotBlank()) {
            scope.launch {
                try {
                    busy = true
                    withContext(Dispatchers.IO) { BridgeApi.download(context, token.trim(), name, uri) }
                    message = "已导出文件：" + name
                } catch (e: Exception) {
                    message = "导出失败：" + e.message
                } finally {
                    busy = false
                    pendingDownloadName = ""
                }
            }
        } else pendingDownloadName = ""
    }

    fun connectionPrefix(): String {
        val options = mutableListOf<String>()
        if (preloaderPath.isNotBlank()) options += "--preloader " + quoteArg(preloaderPath)
        if (loaderPath.isNotBlank()) options += "--loader " + quoteArg(loaderPath)
        if (serialPort.isNotBlank()) options += "--serialport " + quoteArg(serialPort)
        if (iot) options += "--iot"
        return options.joinToString(" ")
    }

    fun decorate(command: String): String {
        if (command.startsWith("stage2 ") || command == "--help") return command
        val prefix = connectionPrefix()
        return if (prefix.isBlank()) command else prefix + " " + command
    }

    fun submitCommands(commands: List<String>, label: String, confirmation: String) {
        scope.launch {
            busy = true
            try {
                withContext(Dispatchers.IO) {
                    BridgeApi.runGui(token.trim(), label, commands, confirmation)
                }
                message = "已提交：" + label
            } catch (e: Exception) {
                message = "启动失败：" + e.message
            } finally {
                busy = false
            }
        }
    }

    fun beginCommands(label: String, commands: List<String>) {
        val filtered = commands.filter { it.isNotBlank() }.map { decorate(it) }
        if (filtered.isEmpty()) {
            message = "没有可执行的操作。"
            return
        }
        pendingCommands = filtered
        pendingLabel = label
        riskConfirmText = ""
        if (filtered.any { commandRisky(it) }) {
            showConfirm = true
        } else submitCommands(filtered, label, "")
    }

    fun importFor(target: String) {
        pendingUploadTarget = target
        openDocument.launch(arrayOf("*/*"))
    }

    fun readPartition(part: String): String {
        val output = state.backupDir + "/" + part + "_" + System.currentTimeMillis() + ".bin"
        return "r " + part + " " + quoteArg(output)
    }

    fun quickRead(parttype: String) {
        val filename = when (parttype) {
            "user" -> "flash"
            "boot1" -> "preloader"
            "boot2" -> "boot2"
            else -> parttype
        }
        val output = state.backupDir + "/" + filename + "_" + System.currentTimeMillis() + ".bin"
        val command = if (parttype == "rpmb") {
            "da rpmb r " + quoteArg(output)
        } else {
            "rf " + quoteArg(output) + " --parttype " + parttype
        }
        val commands = mutableListOf(command)
        if (dumpGpt && parttype == "user") commands += "gpt " + quoteArg(state.backupDir)
        beginCommands("读取 " + parttype.uppercase(Locale.ROOT), commands)
    }

    fun quickWrite(parttype: String, pathValue: String) {
        val command = if (parttype == "rpmb") {
            "da rpmb w " + quoteArg(pathValue)
        } else {
            "wf " + quoteArg(pathValue) + " --parttype " + parttype
        }
        beginCommands("写入 " + parttype.uppercase(Locale.ROOT), listOf(command))
    }

    LaunchedEffect(token, page) {
        while (true) {
            try {
                val health = withContext(Dispatchers.IO) { BridgeApi.health() }
                val serviceReady = health.optBoolean("ok") &&
                    health.optBoolean("mtk_dir_ready") &&
                    health.optBoolean("python_ready") &&
                    health.optBoolean("su_ready")
                if (!serviceReady) {
                    backendOnline = false
                    val missing = buildList {
                        if (!health.optBoolean("mtk_dir_ready")) add("~/mtkclient")
                        if (!health.optBoolean("python_ready")) add("~/mtk-venv/bin/python")
                        if (!health.optBoolean("su_ready")) add("/system/bin/su")
                    }.joinToString("、")
                    message = "后端服务已启动，但环境不完整：" + missing
                } else if (token.isBlank()) {
                    backendOnline = true
                    message = "后端在线，请填写 Termux 访问令牌。"
                } else {
                    val includeLogs = page == Page.LOG
                    val includeBackups = page == Page.LOG
                    val includeUploads = page == Page.WRITE
                    val snapshot = withContext(Dispatchers.IO) {
                        BridgeApi.state(
                            token.trim(),
                            includeLogs = includeLogs,
                            includeBackups = includeBackups,
                            includeUploads = includeUploads
                        )
                    }
                    applySnapshot(snapshot, includeLogs, includeBackups, includeUploads)
                    backendOnline = true
                    message = when {
                        jobState.running && jobState.stopRequested -> "正在停止：" + jobState.kind
                        jobState.running -> "任务运行中：" + jobState.kind
                        jobState.error.isNotBlank() -> "上次任务失败：" + jobState.error
                        else -> "后端在线"
                    }
                }
            } catch (e: Exception) {
                val healthAvailable = runCatching {
                    withContext(Dispatchers.IO) { BridgeApi.health().optBoolean("ok") }
                }.getOrDefault(false)
                backendOnline = healthAvailable
                message = when {
                    !healthAvailable -> "后端未连接。请启动 Termux 后端并检查 RUN_COMMAND 权限。"
                    token.isBlank() -> "后端在线，请填写访问令牌。"
                    e.message?.contains("令牌无效", ignoreCase = true) == true ->
                        "后端在线，但访问令牌无效。请从 Termux 的 ~/.config/mtkclient-gui/token 重新复制。"
                    else -> "连接后端失败：" + (e.message ?: "未知错误")
                }
            }
            delay(
                when {
                    jobState.running -> 1200L
                    page == Page.LOG -> 2800L
                    page == Page.WRITE -> 4200L
                    else -> 6000L
                }
            )
        }
    }

    LaunchedEffect(state.parts) {
        val validPartitionNames = state.parts.mapTo(mutableSetOf()) { it.name }
        selectedRead = selectedRead.intersect(validPartitionNames)
        selectedErase = selectedErase.intersect(validPartitionNames)
    }

    val selectedThemeMode = runCatching {
        ColorSchemeMode.valueOf(themeMode)
    }.getOrDefault(ColorSchemeMode.System)
    val miuixThemeController = remember(themeMode) {
        ThemeController(selectedThemeMode)
    }
    val mainTabPages = remember { listOf(Page.DEVICE, Page.READ, Page.WRITE, Page.MORE) }
    val isSubPage = page !in mainTabPages
    // Keep one stable Pager and a constant page count. Tool destinations replace the
    // Settings page in-place instead of rebuilding PagerState when entering/leaving them.
    val pagerState = rememberPagerState(
        initialPage = mainTabPages.indexOf(page).coerceAtLeast(0),
        pageCount = { mainTabPages.size }
    )
    val pageStateHolder = rememberSaveableStateHolder()
    var isPagerNavigating by remember { mutableStateOf(false) }
    var pagerNavigationJob by remember { mutableStateOf<Job?>(null) }

    fun navigateToMainTab(targetPage: Page) {
        val targetIndex = mainTabPages.indexOf(targetPage)
        if (targetIndex < 0) return

        if (targetIndex == pagerState.currentPage) {
            pagerNavigationJob?.cancel()
            pagerNavigationJob = null
            isPagerNavigating = false
            page = targetPage
            return
        }

        pagerNavigationJob?.cancel()
        isPagerNavigating = true
        page = targetPage
        pagerNavigationJob = scope.launch {
            val thisJob = currentCoroutineContext()[Job]
            try {
                // Bottom navigation is a destination switch, not a content animation.
                // Snap directly to the destination to avoid composing and drawing two
                // complex page scaffolds throughout a pager animation.
                pagerState.scrollToPage(targetIndex)
            } finally {
                if (pagerNavigationJob == thisJob) {
                    isPagerNavigating = false
                    pagerNavigationJob = null
                    mainTabPages.getOrNull(pagerState.currentPage)?.let { settledPage ->
                        page = settledPage
                    }
                }
            }
        }
    }

    LaunchedEffect(pagerState.currentPage, isSubPage, isPagerNavigating) {
        if (!isSubPage && !isPagerNavigating) {
            mainTabPages.getOrNull(pagerState.currentPage)?.let { targetPage ->
                if (page != targetPage) page = targetPage
            }
        }
    }
    val selectedTabIndex = when (page) {
        Page.DEVICE -> 0
        Page.READ -> 1
        Page.WRITE -> 2
        else -> 3
    }

    BackHandler(enabled = isSubPage) {
        page = previousPage
    }

    MiuixTheme(controller = miuixThemeController) {
        val glassBackdrop = rememberMtkGlassBackdrop()
        MiuixScaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MiuixTheme.colorScheme.surface,
            contentWindowInsets = WindowInsets(0, 0, 0, 0)
        ) {
            Box(modifier = Modifier.fillMaxSize()) {
                Box(
                    modifier = Modifier.fillMaxSize().then(
                        glassBackdrop?.let { Modifier.layerBackdrop(it) } ?: Modifier
                    )
                ) {
                HorizontalPager(
                    state = pagerState,
                    modifier = Modifier.fillMaxSize(),
                    beyondViewportPageCount = 0,
                    userScrollEnabled = !isSubPage && !isPagerNavigating,
                    key = { index -> mainTabPages[index].name }
                ) { pageIndex ->
                    val basePage = mainTabPages[pageIndex]
                    val activePage = if (isSubPage && basePage == previousPage) page else basePage
                    pageStateHolder.SaveableStateProvider(activePage.name) {
                        key(activePage) {
                            val pageScrollBehavior = MiuixScrollBehavior()
                            MtkPageScaffold(
                                title = activePage.title,
                                scrollBehavior = pageScrollBehavior,
                                onBack = if (isSubPage) ({ page = previousPage }) else null,
                                onMore = if (activePage == Page.DEVICE || activePage == Page.READ || activePage == Page.WRITE) {
                                    { navigateToMainTab(Page.MORE) }
                                } else {
                                    null
                                }
                            ) { pageModifier ->
                    Column(
                        modifier = pageModifier
                            .padding(horizontal = 12.dp)
                            .padding(top = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .fillMaxWidth()
                        ) {
                            when (activePage) {
                                Page.DEVICE -> DeviceDashboard(
                                    state = state,
                                    job = jobState,
                                    token = token,
                                    onTokenChange = {
                                        token = it
                                        prefs.edit().putString("token", it).apply()
                                    },
                                    message = message,
                                    backendOnline = backendOnline,
                                    onStartBackend = {
                                        if (TermuxCommand.hasRunCommandPermission(context)) {
                                            launchBackendStart()
                                        } else {
                                            runCommandPermissionLauncher.launch(TermuxCommand.RUN_COMMAND_PERMISSION)
                                        }
                                    },
                                    onTestConnection = {
                                        scope.launch {
                                            try {
                                                applySnapshot(withContext(Dispatchers.IO) {
                                                    BridgeApi.state(token.trim())
                                                })
                                                backendOnline = true
                                                message = "后端在线"
                                            } catch (e: Exception) {
                                                backendOnline = false
                                                message = "连接失败：" + e.message
                                            }
                                        }
                                    },
                                    onConnectDevice = {
                                        scope.launch {
                                            busy = true
                                            try {
                                                withContext(Dispatchers.IO) {
                                                    BridgeApi.runGui(
                                                        token.trim(),
                                                        "连接设备 / 读取 GPT",
                                                        listOf(decorate("printgpt")),
                                                        ""
                                                    )
                                                }
                                                message = "已提交 GPT 读取任务，等待设备进入 BROM / Preloader 并解析分区表。"
                                            } catch (e: Exception) {
                                                message = "读取 GPT 失败：" + e.message
                                            } finally {
                                                busy = false
                                            }
                                        }
                                    },
                                    showConnectionSettings = showConnectionSettings,
                                    onToggleConnectionSettings = {
                                        showConnectionSettings = !showConnectionSettings
                                    },
                                    onImportPreloader = { importFor("preloader") },
                                    onImportLoader = { importFor("loader") },
                                    preloaderPath = preloaderPath,
                                    loaderPath = loaderPath,
                                    serialPort = serialPort,
                                    onSerialPortChange = {
                                        serialPort = it
                                        prefs.edit().putString("serial_port", it).apply()
                                    },
                                    enabled = token.isNotBlank() && !jobState.running && !busy
                                )

                                Page.READ -> ReadPage(
                                    state = state,
                                    gptRunning = jobState.running && jobState.kind.contains("GPT", ignoreCase = true),
                                    gptError = jobState.error,
                                    selected = selectedRead,
                                    onSelection = { selectedRead = it },
                                    dumpGpt = dumpGpt,
                                    onDumpGpt = { dumpGpt = it },
                                    enabled = token.isNotBlank() && !jobState.running && !busy,
                                    readSelected = {
                                        val currentNames = state.parts.map { it.name }.toSet()
                                        val commands = selectedRead.intersect(currentNames).sorted()
                                            .map { readPartition(it) }
                                            .toMutableList()
                                        if (dumpGpt) commands += "gpt " + quoteArg(state.backupDir)
                                        beginCommands("读取所选分区", commands)
                                    },
                                    readGpt = { beginCommands("刷新 GPT", listOf("printgpt")) },
                                    quickRead = { quickRead(it) }
                                )

                                Page.WRITE -> WritePage(
                                    state,
                                    writeFiles,
                                    state.uploads,
                                    onSelectFile = { part -> importFor("partition:" + part) },
                                    onSelectMany = { openMultipleDocuments.launch(arrayOf("*/*")) },
                                    onPathChange = { part, value ->
                                        writeFiles = writeFiles + (part to value)
                                    },
                                    enabled = token.isNotBlank() && !jobState.running && !busy,
                                    writeSelected = {
                                        val partitionNames = state.parts.map { it.name }.toSet()
                                        val commands = writeFiles
                                            .filter { (name, file) -> name in partitionNames && file.isNotBlank() }
                                            .toSortedMap()
                                            .map { (part, file) -> "w " + part + " " + quoteArg(file) }
                                        beginCommands("写入所选分区", commands)
                                    }
                                )

                                Page.ERASE -> ErasePage(
                                    state,
                                    selectedErase,
                                    { selectedErase = it },
                                    enabled = token.isNotBlank() && !jobState.running && !busy,
                                    eraseSelected = {
                                        val currentNames = state.parts.map { it.name }.toSet()
                                        beginCommands("擦除所选分区", selectedErase.intersect(currentNames).sorted().map { "e " + it })
                                    },
                                    eraseArea = { area ->
                                        val command = when (area) {
                                            "rpmb" -> "da rpmb e"
                                            else -> "e " + area + " --parttype " + area
                                        }
                                        beginCommands("擦除 " + area, listOf(command))
                                    }
                                )

                                Page.TOOLS -> FlashToolsPage(
                                    writeFiles = writeFiles,
                                    uploadedFiles = state.uploads,
                                    updateFile = { key, value ->
                                        writeFiles = writeFiles + (key to value)
                                    },
                                    importFile = { area -> importFor("flash:" + area) },
                                    enabled = token.isNotBlank() && !jobState.running && !busy,
                                    quickRead = { quickRead(it) },
                                    quickWrite = { area, file -> quickWrite(area, file) },
                                    eraseArea = { area ->
                                        val command = if (area == "rpmb") {
                                            "da rpmb e"
                                        } else {
                                            "e " + area + " --parttype " + area
                                        }
                                        beginCommands("擦除 " + area, listOf(command))
                                    },
                                    lock = {
                                        beginCommands("锁定 Bootloader", listOf("da seccfg lock"))
                                    },
                                    unlock = {
                                        beginCommands("解锁 Bootloader", listOf("da seccfg unlock"))
                                    },
                                    runReadOffset = { offset, length, area ->
                                        val output = state.backupDir + "/offset_" +
                                            System.currentTimeMillis() + ".bin"
                                        beginCommands(
                                            "按偏移读取",
                                            listOf("ro " + offset + " " + length + " " +
                                                quoteArg(output) + " --parttype " + area)
                                        )
                                    },
                                    runWriteOffset = { offset, length, file, area ->
                                        beginCommands(
                                            "按偏移写入",
                                            listOf("wo " + offset + " " + length + " " +
                                                quoteArg(file) + " --parttype " + area)
                                        )
                                    },
                                    runEraseOffset = { sector, count, area ->
                                        beginCommands(
                                            "按扇区擦除",
                                            listOf("ess " + sector + " " + count + " --parttype " + area)
                                        )
                                    }
                                )

                                Page.KEYS -> KeysPage(
                                    state,
                                    enabled = token.isNotBlank() && !jobState.running && !busy,
                                    generate = {
                                        beginCommands("生成密钥", listOf("da generatekeys"))
                                    },
                                    onExport = { name ->
                                        pendingDownloadName = name
                                        createDocument.launch(name)
                                    }
                                )

                                Page.COMMAND -> CommandPage(
                                    commandLine,
                                    { commandLine = it },
                                    commandConfirmation,
                                    { commandConfirmation = it },
                                    needsConfirmation = commandRisky(commandLine),
                                    enabled = token.isNotBlank() && !jobState.running && !busy,
                                    run = { beginCommands("原版命令", listOf(commandLine.trim())) }
                                )

                                Page.LOG -> LogPage(
                                    state,
                                    enabled = token.isNotBlank() && !jobState.running && !busy,
                                    onExport = { name ->
                                        pendingDownloadName = name
                                        createDocument.launch(name)
                                    }
                                )

                                Page.MORE -> MorePage(
                                    onOpen = { target ->
                                        previousPage = Page.MORE
                                        page = target
                                    },
                                    themeMode = themeMode,
                                    onThemeModeChange = {
                                        themeMode = it
                                        prefs.edit().putString("theme_mode", it).apply()
                                    },
                                    iot = iot,
                                    onIotChange = {
                                        iot = it
                                        prefs.edit().putBoolean("iot", it).apply()
                                    },
                                    backupDir = state.backupDir,
                                    onSaveBackupDir = { directory ->
                                        scope.launch {
                                            busy = true
                                            try {
                                                val savedPath = withContext(Dispatchers.IO) {
                                                    BridgeApi.setBackupDirectory(token.trim(), directory)
                                                }
                                                applySnapshot(withContext(Dispatchers.IO) { BridgeApi.state(token.trim()) })
                                                message = "备份保存目录已更新：" + savedPath
                                            } catch (e: Exception) {
                                                message = "保存目录失败：" + (e.message ?: "未知错误")
                                            } finally {
                                                busy = false
                                            }
                                        }
                                    },
                                    backupDirEnabled = token.isNotBlank() && backendOnline && !jobState.running && !busy
                                )
                            }
                        }
                            }
                        }
                    }
                }
                    }
                }

                if (jobState.running) {
                    MiuixCard(
                        modifier = Modifier
                            .align(Alignment.BottomCenter)
                            .fillMaxWidth()
                            .padding(horizontal = 24.dp)
                            .padding(bottom = 88.dp),
                        insideMargin = PaddingValues(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(4.dp)
                            ) {
                                val progressLabel = when {
                                    jobState.progress > 0 -> jobState.progress.toString() + "%"
                                    jobState.progressText.isNotBlank() -> jobState.progressText
                                    jobState.kind.contains("GPT", ignoreCase = true) -> "等待设备 / GPT 响应"
                                    else -> "正在执行"
                                }
                                Text(
                                    jobState.kind + " · " + progressLabel,
                                    style = MiuixTheme.textStyles.body2,
                                    maxLines = 1
                                )
                                if (jobState.progress > 0) {
                                    MiuixLinearProgressIndicator(
                                        progress = { jobState.progress.coerceIn(0, 100) / 100f },
                                        modifier = Modifier.fillMaxWidth()
                                    )
                                } else {
                                    MiuixLinearProgressIndicator(
                                        modifier = Modifier.fillMaxWidth(),
                                        progress = null
                                    )
                                }
                                if (jobState.stopRequested) {
                                    Text(
                                        "正在终止当前任务…",
                                        style = MiuixTheme.textStyles.footnote2,
                                        color = MiuixTheme.colorScheme.error
                                    )
                                }
                            }
                            MiuixButton(
                                enabled = token.isNotBlank() && backendOnline &&
                                    !jobState.stopRequested && !busy,
                                onClick = {
                                    scope.launch {
                                        busy = true
                                        try {
                                            withContext(Dispatchers.IO) {
                                                BridgeApi.stop(token.trim())
                                            }
                                            message = "已发送终止请求，正在等待 MTKClient 退出。"
                                        } catch (e: Exception) {
                                            message = "终止任务失败：" + (e.message ?: "未知错误")
                                        } finally {
                                            busy = false
                                        }
                                    }
                                },
                                colors = MiuixButtonDefaults.buttonColors(
                                    color = MiuixTheme.colorScheme.error,
                                    contentColor = MiuixTheme.colorScheme.onError
                                )
                            ) {
                                Text(if (jobState.stopRequested) "终止中" else "终止")
                            }
                        }
                    }
                }

                MtkBottomNavigationBar(
                    selectedIndex = selectedTabIndex,
                    backdrop = glassBackdrop,
                    onSelect = { index ->
                        mainTabPages.getOrNull(index)?.let(::navigateToMainTab)
                    },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .padding(horizontal = 24.dp)
                        .padding(bottom = 12.dp)
                )
            }
        }

        if (showConfirm) {
            OverlayDialog(
                show = true,
                title = "确认高风险操作",
                summary = "该操作可能写入、擦除或修改设备状态。",
                onDismissRequest = {
                    showConfirm = false
                    pendingCommands = emptyList()
                    riskConfirmText = ""
                },
                maxWidth = 440.dp
            ) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("操作：$pendingLabel", style = MiuixTheme.textStyles.subtitle)
                    MiuixCard(
                        modifier = Modifier.fillMaxWidth(),
                        insideMargin = PaddingValues(0.dp)
                    ) {
                        Text(
                            pendingCommands.joinToString("\n"),
                            modifier = Modifier.padding(12.dp),
                            fontFamily = FontFamily.Monospace,
                            style = MiuixTheme.textStyles.footnote1,
                            color = MiuixTheme.colorScheme.onSurfaceContainer
                        )
                    }
                    Text(
                        "确认设备、分区和镜像均正确。输入完整确认语句后才会继续。",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.error
                    )
                    MiuixTextField(
                        value = riskConfirmText,
                        onValueChange = { riskConfirmText = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = "输入确认语句",
                        useLabelAsPlaceholder = true
                    )
                    Text(
                        BridgeApi.CONFIRM_PHRASE,
                        style = MiuixTheme.textStyles.footnote2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MiuixSecondaryButton(
                            onClick = {
                                showConfirm = false
                                pendingCommands = emptyList()
                                riskConfirmText = ""
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("取消") }
                        MiuixButton(
                            enabled = riskConfirmText == BridgeApi.CONFIRM_PHRASE,
                            onClick = {
                                showConfirm = false
                                submitCommands(pendingCommands, pendingLabel, riskConfirmText)
                                pendingCommands = emptyList()
                                riskConfirmText = ""
                            },
                            modifier = Modifier.weight(1f),
                            colors = MiuixButtonDefaults.buttonColors(
                                color = MiuixTheme.colorScheme.error,
                                contentColor = MiuixTheme.colorScheme.onError
                            )
                        ) { Text("确认执行") }
                    }
                }
            }
        }
    }
}

@Composable
private fun rememberMtkGlassBackdrop(): top.yukonga.miuix.kmp.blur.LayerBackdrop? = null

@Composable
private fun DeviceDashboard(
    state: State,
    job: JobState,
    token: String,
    onTokenChange: (String) -> Unit,
    message: String,
    backendOnline: Boolean,
    onStartBackend: () -> Unit,
    onTestConnection: () -> Unit,
    onConnectDevice: () -> Unit,
    showConnectionSettings: Boolean,
    onToggleConnectionSettings: () -> Unit,
    onImportPreloader: () -> Unit,
    onImportLoader: () -> Unit,
    preloaderPath: String,
    loaderPath: String,
    serialPort: String,
    onSerialPortChange: (String) -> Unit,
    enabled: Boolean
) {
    val haptic = LocalHapticFeedback.current
    val deviceLabel = state.device.chip.ifBlank {
        state.device.hwcode.takeIf { it.isNotBlank() }?.let { "MTK HW " + it } ?: "尚未识别"
    }
    val stageLabel = when {
        state.device.stage.isNotBlank() -> state.device.stage
        state.device.mode.isNotBlank() -> state.device.mode
        !backendOnline -> "后端未连接"
        job.running -> "正在检测设备"
        else -> "等待设备连接"
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().overScrollVertical(
            onOffsetChanged = LocalMtkOverscrollOffset.current
        ).then(
            LocalMtkTopBarNestedScrollConnection.current?.let { Modifier.nestedScroll(it) } ?: Modifier
        ),
        overscrollEffect = null,
        contentPadding = PaddingValues(top = 4.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            BoxWithConstraints(modifier = Modifier.fillMaxWidth()) {
                // Keep the large left status card square. The right column uses the
                // exact same total height and splits it into two equally tall cards.
                val statusGap = 12.dp
                val metricGap = 8.dp
                // Equal columns put the divider exactly at the visual midpoint.
                // The left card uses that column width as its height, keeping it square.
                val leftCardSize = (maxWidth - statusGap) / 2

                Row(
                    modifier = Modifier.fillMaxWidth().height(leftCardSize),
                    horizontalArrangement = Arrangement.spacedBy(statusGap)
                ) {
                    MiuixCard(
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        insideMargin = PaddingValues(14.dp),
                        colors = MiuixCardDefaults.defaultColors(
                            color = MiuixTheme.colorScheme.secondaryContainer,
                            contentColor = MiuixTheme.colorScheme.onSecondaryContainer
                        ),
                        pressFeedbackType = PressFeedbackType.Sink,
                        onClick = { haptic.performHapticFeedback(HapticFeedbackType.ContextClick) }
                    ) {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(7.dp)
                        ) {
                            Text(
                                "Termux 后端",
                                style = MiuixTheme.textStyles.footnote1,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                            Spacer(Modifier.weight(1f))
                            Text(
                                if (backendOnline) "已连接" else "未连接",
                                style = MiuixTheme.textStyles.title2,
                                color = if (backendOnline) MiuixTheme.colorScheme.primary else MiuixTheme.colorScheme.error
                            )
                            Text(
                                "127.0.0.1:18765",
                                style = MiuixTheme.textStyles.footnote2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                    }

                    Column(
                        modifier = Modifier.weight(1f).fillMaxHeight(),
                        verticalArrangement = Arrangement.spacedBy(metricGap)
                    ) {
                        MiuixCard(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            insideMargin = PaddingValues(horizontal = 12.dp, vertical = 9.dp),
                            pressFeedbackType = PressFeedbackType.Tilt,
                            onClick = { haptic.performHapticFeedback(HapticFeedbackType.ContextClick) }
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    "当前芯片",
                                    style = MiuixTheme.textStyles.footnote2,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                                Text(deviceLabel, style = MiuixTheme.textStyles.title3, maxLines = 1)
                            }
                        }
                        MiuixCard(
                            modifier = Modifier.weight(1f).fillMaxWidth(),
                            insideMargin = PaddingValues(horizontal = 12.dp, vertical = 9.dp),
                            pressFeedbackType = PressFeedbackType.Tilt,
                            onClick = { haptic.performHapticFeedback(HapticFeedbackType.ContextClick) }
                        ) {
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(
                                    "连接阶段",
                                    style = MiuixTheme.textStyles.footnote2,
                                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                                )
                                Text(stageLabel, style = MiuixTheme.textStyles.body2, maxLines = 1)
                            }
                        }
                    }
                }
            }
        }

        item {
            MiuixCard(
                modifier = Modifier.fillMaxWidth(),
                cornerRadius = 20.dp,
                insideMargin = PaddingValues(12.dp),
                colors = MiuixCardDefaults.defaultColors(
                    color = MiuixTheme.colorScheme.primaryContainer,
                    contentColor = MiuixTheme.colorScheme.onPrimaryContainer
                ),
                pressFeedbackType = PressFeedbackType.Tilt,
                onClick = { haptic.performHapticFeedback(HapticFeedbackType.ContextClick) }
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MiuixIcon(
                            painter = rememberSymbolPainter(MiuixIcons.Symbol.Device),
                            contentDescription = null,
                            tint = MiuixTheme.colorScheme.onPrimaryContainer
                        )
                        Text("连接 / 添加设备", style = MiuixTheme.textStyles.subtitle)
                    }
                    MiuixTextField(
                        value = token,
                        onValueChange = onTokenChange,
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = "Termux 访问令牌"
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MiuixSecondaryButton(
                            onClick = onStartBackend,
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("启动后端", style = MiuixTheme.textStyles.body2)
                        }
                        MiuixSecondaryButton(
                            onClick = onTestConnection,
                            enabled = token.isNotBlank(),
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("测试连接", style = MiuixTheme.textStyles.body2)
                        }
                    }
                    MiuixButton(
                        onClick = onConnectDevice,
                        enabled = enabled && backendOnline,
                        modifier = Modifier.fillMaxWidth(),
                        colors = MiuixButtonDefaults.buttonColors(
                            color = MiuixTheme.colorScheme.surface,
                            contentColor = MiuixTheme.colorScheme.primary
                        )
                    ) {
                        Text("连接设备 / 读取 GPT")
                    }
                }
            }
        }

        item {
            MtkSectionTitle("连接参数")
            MiuixCard(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(0.dp)
            ) {
                ArrowPreference(
                    title = "高级连接参数",
                    summary = "Preloader、DA Loader、Serial Port",
                    onClick = onToggleConnectionSettings
                )
                if (showConnectionSettings) {
                    Column(
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(9.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            MiuixSecondaryButton(
                                onClick = onImportPreloader,
                                enabled = backendOnline && !job.running,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("选择 Preloader", style = MiuixTheme.textStyles.body2)
                            }
                            MiuixSecondaryButton(
                                onClick = onImportLoader,
                                enabled = backendOnline && !job.running,
                                modifier = Modifier.weight(1f)
                            ) {
                                Text("选择 DA Loader", style = MiuixTheme.textStyles.body2)
                            }
                        }
                        if (preloaderPath.isNotBlank()) {
                            Text(
                                "Preloader：" + preloaderPath,
                                style = MiuixTheme.textStyles.footnote2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                maxLines = 1
                            )
                        }
                        if (loaderPath.isNotBlank()) {
                            Text(
                                "DA Loader：" + loaderPath,
                                style = MiuixTheme.textStyles.footnote2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                maxLines = 1
                            )
                        }
                        MiuixTextField(
                            value = serialPort,
                            onValueChange = onSerialPortChange,
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = "Serial Port（可选）"
                        )
                    }
                }
            }
        }

        if (job.running) {
            item {
                MtkSectionTitle("当前任务")
                MiuixCard(
                    modifier = Modifier.fillMaxWidth(),
                    insideMargin = PaddingValues(14.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            job.kind + " · 步骤 " + job.step + "/" + job.totalSteps + " · " + job.progress + "%",
                            style = MiuixTheme.textStyles.subtitle
                        )
                        Text(
                            if (job.stopRequested) "正在终止任务…" else "任务正在执行，详细进度见底部任务栏。",
                            style = MiuixTheme.textStyles.footnote2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                        if (job.progressText.isNotBlank()) {
                            Text(
                                job.progressText,
                                style = MiuixTheme.textStyles.footnote2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                maxLines = 2
                            )
                        }
                    }
                }
            }
        }

        item {
            MtkSectionTitle("运行状态")
            MiuixCard(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(14.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(5.dp)) {
                    Text(
                        message,
                        style = MiuixTheme.textStyles.body2,
                        color = if (message.contains("失败") || message.contains("无效") || message.contains("未连接")) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.onSurface
                    )
                    Text(
                        "备份目录：" + state.backupDir,
                        style = MiuixTheme.textStyles.footnote2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    Text(
                        when {
                            job.running && job.stopRequested -> "正在停止当前任务"
                            job.running -> "任务执行中"
                            job.cancelled -> "上次任务已停止"
                            else -> "退出码 " + (job.exit?.toString() ?: "—")
                        },
                        style = MiuixTheme.textStyles.footnote2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
            }
        }

        if (state.logs.isNotEmpty()) {
            item {
                MtkSectionTitle("最近日志")
                MiuixCard(
                    modifier = Modifier.fillMaxWidth(),
                    insideMargin = PaddingValues(12.dp)
                ) {
                    state.logs.takeLast(3).forEach { line ->
                        Text(
                            line,
                            style = MiuixTheme.textStyles.footnote2,
                            maxLines = 2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ReadPage(
    state: State,
    gptRunning: Boolean,
    gptError: String,
    selected: Set<String>,
    onSelection: (Set<String>) -> Unit,
    dumpGpt: Boolean,
    onDumpGpt: (Boolean) -> Unit,
    enabled: Boolean,
    readSelected: () -> Unit,
    readGpt: () -> Unit,
    quickRead: (String) -> Unit
) {
    var query by remember { mutableStateOf("") }
    val visibleParts = remember(state.parts, query) {
        val normalized = query.trim()
        if (normalized.isEmpty()) state.parts else state.parts.filter { part ->
            part.name.contains(normalized, ignoreCase = true) ||
                part.offset.contains(normalized, ignoreCase = true) ||
                part.length.contains(normalized, ignoreCase = true)
        }
    }
    val visibleAllSelected = visibleParts.isNotEmpty() && visibleParts.all { it.name in selected }
    val selectedPartCount = state.parts.count { it.name in selected }

    LazyColumn(
        modifier = Modifier.fillMaxSize().overScrollVertical(
            onOffsetChanged = LocalMtkOverscrollOffset.current
        ).then(
            LocalMtkTopBarNestedScrollConnection.current?.let { Modifier.nestedScroll(it) } ?: Modifier
        ),
        overscrollEffect = null,
        contentPadding = PaddingValues(top = 4.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                MtkSectionTitle("分区列表")
                MiuixSecondaryButton(onClick = readGpt, enabled = enabled) {
                    Text("刷新 GPT", style = MiuixTheme.textStyles.body2)
                }
            }
            MiuixCard(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = visibleAllSelected,
                            onCheckedChange = { checked ->
                                val visibleNames = visibleParts.map { it.name }.toSet()
                                onSelection(if (checked) selected + visibleNames else selected - visibleNames)
                            }
                        )
                        Text(
                            if (query.isBlank()) "全选分区" else "选择当前搜索结果",
                            modifier = Modifier.weight(1f),
                            style = MiuixTheme.textStyles.body2
                        )
                        Text(
                            selectedPartCount.toString() + " / " + state.parts.size,
                            style = MiuixTheme.textStyles.footnote2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                    MiuixTextField(
                        value = query,
                        onValueChange = { query = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = "搜索分区名称或偏移"
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = dumpGpt, onCheckedChange = onDumpGpt)
                        Text("同时备份 GPT", style = MiuixTheme.textStyles.body2)
                        Spacer(Modifier.weight(1f))
                        MiuixTextButton(
                            text = "清空选择",
                            enabled = selected.isNotEmpty(),
                            onClick = { onSelection(emptySet()) }
                        )
                    }
                }
            }
        }

        item {
            MiuixButton(
                enabled = enabled && selectedPartCount > 0,
                onClick = readSelected,
                modifier = Modifier.fillMaxWidth(),
                colors = MiuixButtonDefaults.buttonColorsPrimary()
            ) {
                Text("读取已选分区（" + selectedPartCount + "）")
            }
        }

        if (gptError.isNotBlank() && state.parts.isNotEmpty()) {
            item {
                MiuixCard(
                    modifier = Modifier.fillMaxWidth(),
                    insideMargin = PaddingValues(12.dp)
                ) {
                    Text(
                        "本次 GPT 刷新失败，仍保留上次成功读取的 " +
                            state.parts.size + " 个分区。\n" + gptError,
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.error
                    )
                }
            }
        }

        if (state.parts.isEmpty()) {
            item {
                MiuixCard(
                    modifier = Modifier.fillMaxWidth(),
                    insideMargin = PaddingValues(16.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Text("尚未读取 GPT", style = MiuixTheme.textStyles.subtitle)
                        Text(
                            when {
                                gptError.isNotBlank() -> gptError
                                gptRunning -> "正在刷新 GPT。刷新期间保留上次成功读取的分区表。"
                                state.parts.isNotEmpty() -> "当前已有 " + state.parts.size + " 个分区。"
                                else -> "连接设备并进入 Preloader 后，点击「刷新 GPT」获取分区列表。"
                            },
                            style = MiuixTheme.textStyles.footnote1,
                            color = if (gptError.isNotBlank()) MiuixTheme.colorScheme.error else MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }
            }
        } else if (visibleParts.isEmpty()) {
            item {
                MiuixCard(
                    modifier = Modifier.fillMaxWidth(),
                    insideMargin = PaddingValues(16.dp)
                ) {
                    Text(
                        "没有匹配的分区。可尝试输入其他名称或偏移。",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
            }
        } else {
            items(
                visibleParts,
                key = { it.name + "@" + it.offset },
                contentType = { "partition-row" }
            ) { part ->
                MiuixCard(
                    modifier = Modifier.fillMaxWidth(),
                    insideMargin = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    pressFeedbackType = PressFeedbackType.Sink,
                    onClick = {
                        onSelection(if (part.name in selected) selected - part.name else selected + part.name)
                    }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = part.name in selected,
                            onCheckedChange = { checked ->
                                onSelection(if (checked) selected + part.name else selected - part.name)
                            }
                        )
                        Column(Modifier.weight(1f)) {
                            Text(part.name, style = MiuixTheme.textStyles.body2)
                            Text(
                                part.offset + " · " + part.length,
                                style = MiuixTheme.textStyles.footnote2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary,
                                maxLines = 1
                            )
                        }
                        Text(
                            formatSize(part.bytes),
                            style = MiuixTheme.textStyles.footnote2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }
            }
        }

        item {
            MtkSectionTitle("整区读取")
            MiuixCard(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(10.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        MiuixSecondaryButton(enabled = enabled, onClick = { quickRead("user") }, modifier = Modifier.weight(1f)) {
                            Text("User", style = MiuixTheme.textStyles.body2)
                        }
                        MiuixSecondaryButton(enabled = enabled, onClick = { quickRead("boot1") }, modifier = Modifier.weight(1f)) {
                            Text("Boot1", style = MiuixTheme.textStyles.body2)
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        MiuixSecondaryButton(enabled = enabled, onClick = { quickRead("boot2") }, modifier = Modifier.weight(1f)) {
                            Text("Boot2", style = MiuixTheme.textStyles.body2)
                        }
                        MiuixSecondaryButton(enabled = enabled, onClick = { quickRead("rpmb") }, modifier = Modifier.weight(1f)) {
                            Text("RPMB", style = MiuixTheme.textStyles.body2)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun MtkImportedFilePicker(
    title: String,
    uploadedFiles: List<RemoteFile>,
    selectedPath: String,
    onSelectPath: (String) -> Unit
) {
    val fileNames = remember(uploadedFiles) { uploadedFiles.map { it.name } }
    if (uploadedFiles.isEmpty()) {
        Text(
            "Termux 中暂无已导入文件，请先从手机选择镜像。",
            style = MiuixTheme.textStyles.footnote2,
            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
        )
    } else {
        val selectedIndex = uploadedFiles.indexOfFirst { it.path == selectedPath }
        OverlayDropdownPreference(
            title = title,
            summary = uploadedFiles.getOrNull(selectedIndex)?.name ?: "选择 Termux 中已导入的镜像",
            items = fileNames,
            selectedIndex = selectedIndex.coerceAtLeast(0),
            showValue = false,
            onSelectedIndexChange = { index ->
                uploadedFiles.getOrNull(index)?.let { onSelectPath(it.path) }
            }
        )
    }
}

@Composable
private fun WritePage(
    state: State,
    writeFiles: Map<String, String>,
    uploadedFiles: List<RemoteFile>,
    onSelectFile: (String) -> Unit,
    onSelectMany: () -> Unit,
    onPathChange: (String, String) -> Unit,
    enabled: Boolean,
    writeSelected: () -> Unit
) {
    val uploadedByPath = remember(uploadedFiles) { uploadedFiles.associateBy { it.path } }
    val configuredCount = remember(state.parts, writeFiles) {
        state.parts.count { !writeFiles[it.name].isNullOrBlank() }
    }
    val mappedUploadPaths = remember(state.parts, writeFiles) {
        state.parts.mapNotNull { part -> writeFiles[part.name]?.takeIf { it.isNotBlank() } }.toSet()
    }
    val mappedUploadCount = remember(state.parts, writeFiles, uploadedByPath) {
        state.parts.count { part -> uploadedByPath.containsKey(writeFiles[part.name]) }
    }
    val unmatchedUploadCount = remember(uploadedFiles, mappedUploadPaths) {
        uploadedFiles.count { it.path !in mappedUploadPaths }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().overScrollVertical(
            onOffsetChanged = LocalMtkOverscrollOffset.current
        ).then(
            LocalMtkTopBarNestedScrollConnection.current?.let { Modifier.nestedScroll(it) } ?: Modifier
        ),
        overscrollEffect = null,
        contentPadding = PaddingValues(top = 4.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            MtkSectionTitle("镜像映射")
            MiuixCard(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    Text(
                        "已配置 " + configuredCount + " / " + state.parts.size +
                            " 个分区 · 已匹配导入文件 " + mappedUploadCount + " 个",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    if (unmatchedUploadCount > 0) {
                        Text(
                            unmatchedUploadCount.toString() + " 个已导入文件尚未映射到分区。",
                            style = MiuixTheme.textStyles.footnote2,
                            color = MiuixTheme.colorScheme.error
                        )
                    }
                    MiuixSecondaryButton(
                        enabled = enabled,
                        onClick = onSelectMany,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("批量导入镜像 · 按文件名自动匹配分区", style = MiuixTheme.textStyles.body2)
                    }
                    MiuixButton(
                        enabled = enabled && configuredCount > 0,
                        onClick = writeSelected,
                        modifier = Modifier.fillMaxWidth(),
                        colors = MiuixButtonDefaults.buttonColorsPrimary()
                    ) {
                        Text("写入已配置分区（" + configuredCount + "）")
                    }
                }
            }
        }

        if (state.parts.isEmpty()) {
            item {
                MiuixCard(
                    modifier = Modifier.fillMaxWidth(),
                    insideMargin = PaddingValues(16.dp)
                ) {
                    Text(
                        "请先在「读取」页面刷新 GPT，获取分区列表后再选择镜像。",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
            }
        } else {
            item { MtkSectionTitle("分区镜像") }
            items(
                state.parts,
                key = { it.name + "@" + it.offset },
                contentType = { "write-partition-row" }
            ) { part ->
                val selectedPath = writeFiles[part.name].orEmpty()
                val selectedUpload = uploadedByPath[selectedPath]
                MiuixCard(
                    modifier = Modifier.fillMaxWidth(),
                    insideMargin = PaddingValues(12.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(part.name, style = MiuixTheme.textStyles.subtitle)
                            Text(
                                formatSize(part.bytes),
                                style = MiuixTheme.textStyles.footnote2,
                                color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                            )
                        }
                        Text(
                            when {
                                selectedPath.isBlank() -> "尚未配置镜像"
                                selectedUpload != null -> "已匹配导入文件：" + selectedUpload.name
                                else -> "已填写自定义路径，请确认文件存在"
                            },
                            style = MiuixTheme.textStyles.footnote2,
                            color = when {
                                selectedPath.isBlank() -> MiuixTheme.colorScheme.error
                                selectedUpload != null -> MiuixTheme.colorScheme.primary
                                else -> MiuixTheme.colorScheme.onSurfaceVariantSummary
                            }
                        )
                        MiuixTextField(
                            value = selectedPath,
                            onValueChange = { onPathChange(part.name, it) },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = "镜像路径"
                        )
                        MiuixSecondaryButton(
                            enabled = enabled,
                            onClick = { onSelectFile(part.name) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("从手机选择镜像", style = MiuixTheme.textStyles.body2)
                        }
                        MtkImportedFilePicker(
                            title = "从已导入文件选择",
                            uploadedFiles = uploadedFiles,
                            selectedPath = selectedPath,
                            onSelectPath = { onPathChange(part.name, it) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ErasePage(
    state: State,
    selected: Set<String>,
    onSelection: (Set<String>) -> Unit,
    enabled: Boolean,
    eraseSelected: () -> Unit,
    eraseArea: (String) -> Unit
) {
    val selectedPartCount = state.parts.count { it.name in selected }
    val allSelected = state.parts.isNotEmpty() && selectedPartCount == state.parts.size
    LazyColumn(
        modifier = Modifier.fillMaxSize().overScrollVertical(
            onOffsetChanged = LocalMtkOverscrollOffset.current
        ).then(
            LocalMtkTopBarNestedScrollConnection.current?.let { Modifier.nestedScroll(it) } ?: Modifier
        ),
        overscrollEffect = null,
        contentPadding = PaddingValues(top = 4.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            MtkSectionTitle("危险操作")
            MiuixCard(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "擦除会永久删除目标分区数据。请确认设备、分区名称和备份情况。",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.error
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = allSelected,
                            onCheckedChange = { checked ->
                                onSelection(if (checked) state.parts.map { it.name }.toSet() else emptySet())
                            }
                        )
                        Text("全选分区", modifier = Modifier.weight(1f), style = MiuixTheme.textStyles.body2)
                        Text(
                            "已选 " + selectedPartCount + " 项",
                            style = MiuixTheme.textStyles.footnote2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                    MiuixButton(
                        enabled = enabled && selectedPartCount > 0,
                        onClick = eraseSelected,
                        modifier = Modifier.fillMaxWidth(),
                        colors = MiuixButtonDefaults.buttonColors(
                            color = MiuixTheme.colorScheme.error,
                            contentColor = MiuixTheme.colorScheme.onError
                        )
                    ) {
                        Text("擦除已选分区")
                    }
                }
            }
        }

        if (state.parts.isEmpty()) {
            item {
                MiuixCard(
                    modifier = Modifier.fillMaxWidth(),
                    insideMargin = PaddingValues(16.dp)
                ) {
                    Text(
                        "尚未读取 GPT。请先连接设备并读取分区表。",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
            }
        } else {
            item { MtkSectionTitle("分区列表") }
            items(
                state.parts,
                key = { it.name + "@" + it.offset },
                contentType = { "erase-partition-row" }
            ) { part ->
                MiuixCard(
                    modifier = Modifier.fillMaxWidth(),
                    insideMargin = PaddingValues(horizontal = 12.dp, vertical = 8.dp),
                    pressFeedbackType = PressFeedbackType.Sink,
                    onClick = {
                        onSelection(if (part.name in selected) selected - part.name else selected + part.name)
                    }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(
                            checked = part.name in selected,
                            onCheckedChange = { checked ->
                                onSelection(if (checked) selected + part.name else selected - part.name)
                            }
                        )
                        Text(part.name, modifier = Modifier.weight(1f), style = MiuixTheme.textStyles.body2)
                        Text(
                            formatSize(part.bytes),
                            style = MiuixTheme.textStyles.footnote2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                }
            }
        }

        item {
            MtkSectionTitle("特殊存储区域")
            MiuixCard(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(10.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    MiuixSecondaryButton(
                        enabled = enabled,
                        onClick = { eraseArea("boot1") },
                        modifier = Modifier.weight(1f)
                    ) { Text("Preloader", style = MiuixTheme.textStyles.footnote1) }
                    MiuixSecondaryButton(
                        enabled = enabled,
                        onClick = { eraseArea("boot2") },
                        modifier = Modifier.weight(1f)
                    ) { Text("Boot2", style = MiuixTheme.textStyles.footnote1) }
                    MiuixSecondaryButton(
                        enabled = enabled,
                        onClick = { eraseArea("rpmb") },
                        modifier = Modifier.weight(1f)
                    ) { Text("RPMB", style = MiuixTheme.textStyles.footnote1) }
                }
            }
        }
    }
}

@Composable
private fun FlashToolsPage(
    writeFiles: Map<String, String>,
    updateFile: (String, String) -> Unit,
    importFile: (String) -> Unit,
    uploadedFiles: List<RemoteFile>,
    enabled: Boolean,
    quickRead: (String) -> Unit,
    quickWrite: (String, String) -> Unit,
    eraseArea: (String) -> Unit,
    lock: () -> Unit,
    unlock: () -> Unit,
    runReadOffset: (String, String, String) -> Unit,
    runWriteOffset: (String, String, String, String) -> Unit,
    runEraseOffset: (String, String, String) -> Unit
) {
    var offsetArea by remember { mutableStateOf("user") }
    var readOffsetValue by remember { mutableStateOf("0x0") }
    var readLengthValue by remember { mutableStateOf("0x200") }
    var writeOffsetValue by remember { mutableStateOf("0x0") }
    var writeLengthValue by remember { mutableStateOf("0x200") }
    var eraseStartSector by remember { mutableStateOf("0x0") }
    var eraseSectorCount by remember { mutableStateOf("1") }

    val readRangeValid = isValidNonNegativeRange(readOffsetValue, readLengthValue)
    val writeRangeValid = isValidNonNegativeRange(writeOffsetValue, writeLengthValue)
    val eraseRangeValid = isValidPositiveCountRange(eraseStartSector, eraseSectorCount)

    LazyColumn(
        modifier = Modifier.fillMaxSize().overScrollVertical(
            onOffsetChanged = LocalMtkOverscrollOffset.current
        ).then(
            LocalMtkTopBarNestedScrollConnection.current?.let { Modifier.nestedScroll(it) } ?: Modifier
        ),
        overscrollEffect = null,
        contentPadding = PaddingValues(top = 4.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            MtkSectionTitle("整区读取")
            MiuixCard(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(10.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MiuixSecondaryButton(enabled = enabled, onClick = { quickRead("user") }, modifier = Modifier.weight(1f)) {
                            Text("User Flash", style = MiuixTheme.textStyles.body2)
                        }
                        MiuixSecondaryButton(enabled = enabled, onClick = { quickRead("boot1") }, modifier = Modifier.weight(1f)) {
                            Text("Preloader", style = MiuixTheme.textStyles.body2)
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MiuixSecondaryButton(enabled = enabled, onClick = { quickRead("boot2") }, modifier = Modifier.weight(1f)) {
                            Text("Boot2", style = MiuixTheme.textStyles.body2)
                        }
                        MiuixSecondaryButton(enabled = enabled, onClick = { quickRead("rpmb") }, modifier = Modifier.weight(1f)) {
                            Text("RPMB", style = MiuixTheme.textStyles.body2)
                        }
                    }
                }
            }
        }

        item {
            MtkSectionTitle("整区写入")
            MiuixCard(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Text(
                        "写入会修改目标存储区域。每次执行前都会要求完整确认。",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.error
                    )
                    listOf(
                        "user" to "User Flash 镜像",
                        "boot1" to "Preloader / Boot1 镜像",
                        "boot2" to "Boot2 镜像",
                        "rpmb" to "RPMB 镜像"
                    ).forEach { (area, title) ->
                        MiuixTextField(
                            value = writeFiles["__flash_" + area] ?: "",
                            onValueChange = { updateFile("__flash_" + area, it) },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = title
                        )
                        MiuixSecondaryButton(
                            enabled = enabled,
                            onClick = { importFile(area) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("从手机选择镜像", style = MiuixTheme.textStyles.body2)
                        }
                        MtkImportedFilePicker(
                            title = "从已导入文件选择",
                            uploadedFiles = uploadedFiles,
                            selectedPath = writeFiles["__flash_" + area].orEmpty(),
                            onSelectPath = { updateFile("__flash_" + area, it) }
                        )
                        MiuixButton(
                            enabled = enabled && !writeFiles["__flash_" + area].isNullOrBlank(),
                            onClick = { quickWrite(area, writeFiles["__flash_" + area] ?: "") },
                            modifier = Modifier.fillMaxWidth(),
                            colors = MiuixButtonDefaults.buttonColorsPrimary()
                        ) {
                            Text("写入 " + area)
                        }
                        if (area != "rpmb") MiuixHorizontalDivider()
                    }
                }
            }
        }

        item {
            MtkSectionTitle("特殊区域擦除")
            MiuixCard(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "擦除不可撤销。确认已完成备份。",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.error
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MiuixSecondaryButton(enabled = enabled, onClick = { eraseArea("boot1") }, modifier = Modifier.weight(1f)) {
                            Text("Preloader", style = MiuixTheme.textStyles.footnote1)
                        }
                        MiuixSecondaryButton(enabled = enabled, onClick = { eraseArea("boot2") }, modifier = Modifier.weight(1f)) {
                            Text("Boot2", style = MiuixTheme.textStyles.footnote1)
                        }
                        MiuixSecondaryButton(enabled = enabled, onClick = { eraseArea("rpmb") }, modifier = Modifier.weight(1f)) {
                            Text("RPMB", style = MiuixTheme.textStyles.footnote1)
                        }
                    }
                }
            }
        }

        item {
            MtkSectionTitle("Bootloader")
            MiuixCard(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Lock / Unlock 会修改设备启动状态，必须核对设备并输入确认语句。",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.error
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        MiuixSecondaryButton(enabled = enabled, onClick = lock, modifier = Modifier.weight(1f)) {
                            Text("Lock", style = MiuixTheme.textStyles.body2)
                        }
                        MiuixButton(
                            enabled = enabled,
                            onClick = unlock,
                            modifier = Modifier.weight(1f),
                            colors = MiuixButtonDefaults.buttonColors(
                                color = MiuixTheme.colorScheme.error,
                                contentColor = MiuixTheme.colorScheme.onError
                            )
                        ) {
                            Text("Unlock")
                        }
                    }
                }
            }
        }

        item {
            MtkSectionTitle("Offset Tools")
            MiuixCard(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    OverlayDropdownPreference(
                        title = "存储区域",
                        summary = "偏移操作作用的存储区域",
                        items = listOf("user", "boot1", "boot2"),
                        selectedIndex = listOf("user", "boot1", "boot2").indexOf(offsetArea).coerceAtLeast(0),
                        onSelectedIndexChange = { index ->
                            offsetArea = listOf("user", "boot1", "boot2").getOrElse(index) { "user" }
                        }
                    )

                    MtkSectionTitle("按字节偏移读取")
                    MiuixTextField(
                        value = readOffsetValue,
                        onValueChange = { readOffsetValue = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = "起始字节偏移"
                    )
                    MiuixTextField(
                        value = readLengthValue,
                        onValueChange = { readLengthValue = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = "读取长度（字节）"
                    )
                    if (readOffsetValue.isNotBlank() && readLengthValue.isNotBlank() && !readRangeValid) {
                        Text("偏移和长度必须是非负整数，长度必须大于 0，支持十进制或 0x 十六进制。", style = MiuixTheme.textStyles.footnote2, color = MiuixTheme.colorScheme.error)
                    }
                    MiuixButton(
                        enabled = enabled && readRangeValid,
                        onClick = { runReadOffset(readOffsetValue, readLengthValue, offsetArea) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("读取指定范围")
                    }

                    MiuixHorizontalDivider()
                    MtkSectionTitle("按字节偏移写入")
                    MiuixTextField(
                        value = writeOffsetValue,
                        onValueChange = { writeOffsetValue = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = "起始字节偏移"
                    )
                    MiuixTextField(
                        value = writeLengthValue,
                        onValueChange = { writeLengthValue = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = "写入长度（字节）"
                    )
                    MiuixTextField(
                        value = writeFiles["__flash_offset"] ?: "",
                        onValueChange = { updateFile("__flash_offset", it) },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = "输入镜像路径"
                    )
                    MiuixSecondaryButton(
                        enabled = enabled,
                        onClick = { importFile("offset") },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("从手机选择镜像", style = MiuixTheme.textStyles.body2)
                    }
                    if (writeOffsetValue.isNotBlank() && writeLengthValue.isNotBlank() && !writeRangeValid) {
                        Text("偏移和长度格式无效，长度必须大于 0。", style = MiuixTheme.textStyles.footnote2, color = MiuixTheme.colorScheme.error)
                    }
                    MiuixButton(
                        enabled = enabled && !writeFiles["__flash_offset"].isNullOrBlank() &&
                            writeRangeValid,
                        onClick = {
                            runWriteOffset(
                                writeOffsetValue,
                                writeLengthValue,
                                writeFiles["__flash_offset"] ?: "",
                                offsetArea
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                        colors = MiuixButtonDefaults.buttonColorsPrimary()
                    ) {
                        Text("写入指定范围")
                    }

                    MiuixHorizontalDivider()
                    MtkSectionTitle("按扇区偏移擦除")
                    MiuixTextField(
                        value = eraseStartSector,
                        onValueChange = { eraseStartSector = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = "起始扇区"
                    )
                    MiuixTextField(
                        value = eraseSectorCount,
                        onValueChange = { eraseSectorCount = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = "扇区数量"
                    )
                    if (eraseStartSector.isNotBlank() && eraseSectorCount.isNotBlank() && !eraseRangeValid) {
                        Text("起始扇区必须是非负整数，扇区数量必须大于 0。", style = MiuixTheme.textStyles.footnote2, color = MiuixTheme.colorScheme.error)
                    }
                    MiuixButton(
                        enabled = enabled && eraseRangeValid,
                        onClick = { runEraseOffset(eraseStartSector, eraseSectorCount, offsetArea) },
                        modifier = Modifier.fillMaxWidth(),
                        colors = MiuixButtonDefaults.buttonColors(
                            color = MiuixTheme.colorScheme.error,
                            contentColor = MiuixTheme.colorScheme.onError
                        )
                    ) {
                        Text("擦除指定扇区")
                    }
                    Text(
                        "偏移地址和长度支持十进制或 0x 十六进制。写入与擦除均需要二次确认。",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.error
                    )
                }
            }
        }
    }
}

@Composable
private fun KeysPage(state: State, enabled: Boolean, generate: () -> Unit, onExport: (String) -> Unit) {
    val visibleKeyLogs = remember(state.logs) { state.logs.takeLast(100) }
    val keyRows = remember(state.logs) {
        state.logs.mapNotNull { line ->
            val match = KEY_LINE_REGEX.find(line)
            if (match != null) match.groupValues[1] to match.groupValues[2] else null
        }.distinctBy { it.first }
    }
    val hwParamFile = remember(state.backups) {
        state.backups.firstOrNull {
            it.name.startsWith("hwparam_") && it.name.endsWith(".json")
        }
    }

    LazyColumn(
        modifier = Modifier.fillMaxSize().overScrollVertical(
            onOffsetChanged = LocalMtkOverscrollOffset.current
        ).then(
            LocalMtkTopBarNestedScrollConnection.current?.let { Modifier.nestedScroll(it) } ?: Modifier
        ),
        overscrollEffect = null,
        contentPadding = PaddingValues(top = 4.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            MtkSectionTitle("密钥生成")
            MiuixCard(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "通过原版 DA 密钥流程生成 RPMB / FDE / Hardware Keys。",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    MiuixButton(
                        enabled = enabled,
                        onClick = generate,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("生成密钥")
                    }
                }
            }
        }

        item {
            MtkSectionTitle("密钥结果")
            if (keyRows.isEmpty()) {
                MiuixCard(
                    modifier = Modifier.fillMaxWidth(),
                    insideMargin = PaddingValues(12.dp)
                ) {
                    Text(
                        "密钥结果和保存信息会显示在日志中。",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
            } else {
                MiuixCard(
                    modifier = Modifier.fillMaxWidth(),
                    insideMargin = PaddingValues(10.dp)
                ) {
                    Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                        keyRows.forEach { (name, value) ->
                            Column(verticalArrangement = Arrangement.spacedBy(3.dp)) {
                                Text(name, style = MiuixTheme.textStyles.subtitle)
                                Text(
                                    value,
                                    fontFamily = FontFamily.Monospace,
                                    style = MiuixTheme.textStyles.footnote1
                                )
                            }
                            if (name != keyRows.last().first) MiuixHorizontalDivider()
                        }
                    }
                }
            }
        }

        if (hwParamFile != null) {
            item {
                MiuixSecondaryButton(
                    enabled = enabled,
                    onClick = { onExport(hwParamFile.name) },
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text("导出 hwparam.json · " + formatSize(hwParamFile.bytes))
                }
            }
        }

        item { MtkSectionTitle("最近日志") }
        if (state.logs.isEmpty()) {
            item {
                Text(
                    "暂无日志",
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }
        } else {
            itemsIndexed(
                visibleKeyLogs,
                key = { index, line -> "key-log-$index-$line" },
                contentType = { _, _ -> "log-line" }
            ) { _, line ->
                Text(
                    line,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp),
                    fontFamily = FontFamily.Monospace,
                    style = MiuixTheme.textStyles.footnote2
                )
            }
        }
    }
}

@Composable
private fun CommandPage(
    commandLine: String,
    onCommandChange: (String) -> Unit,
    confirmation: String,
    onConfirmationChange: (String) -> Unit,
    needsConfirmation: Boolean,
    enabled: Boolean,
    run: () -> Unit
) {
    LazyColumn(
        modifier = Modifier.fillMaxSize().overScrollVertical(
            onOffsetChanged = LocalMtkOverscrollOffset.current
        ).then(
            LocalMtkTopBarNestedScrollConnection.current?.let { Modifier.nestedScroll(it) } ?: Modifier
        ),
        overscrollEffect = null,
        contentPadding = PaddingValues(top = 4.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            MtkSectionTitle("原版命令")
            MiuixCard(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Text(
                        "执行当前 Termux 中的原版 mtk.py / stage2.py 命令。",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    MiuixTextField(
                        value = commandLine,
                        onValueChange = onCommandChange,
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                        maxLines = 4,
                        label = "命令和参数"
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        listOf(
                            "printgpt",
                            "devices",
                            "gettargetconfig",
                            "logs",
                            "da efuse",
                            "stage2 memread 0x200000 0x100"
                        ).forEach { suggestion ->
                            MiuixSecondaryButton(onClick = { onCommandChange(suggestion) }) {
                                Text(suggestion, style = MiuixTheme.textStyles.footnote2)
                            }
                        }
                    }
                    if (needsConfirmation) {
                        MiuixTextField(
                            value = confirmation,
                            onValueChange = onConfirmationChange,
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = "输入确认语句",
                            useLabelAsPlaceholder = true
                        )
                        Text(
                            BridgeApi.CONFIRM_PHRASE,
                            style = MiuixTheme.textStyles.footnote2,
                            color = MiuixTheme.colorScheme.error
                        )
                    }
                    MiuixButton(
                        enabled = enabled && commandLine.isNotBlank() &&
                            (!needsConfirmation || confirmation == BridgeApi.CONFIRM_PHRASE),
                        onClick = run,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("执行原版命令")
                    }
                }
            }
        }
        item {
            MtkSectionTitle("可用范围")
            MiuixCard(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(12.dp)
            ) {
                Text(
                    "完整 CLI 入口仍然可用：分区/闪存、DA、RPMB、BROM、Preloader、Meta、Payload、Stage2、脚本及多命令。",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }
        }
    }
}

@Composable
private fun LogPage(state: State, enabled: Boolean, onExport: (String) -> Unit) {
    val visibleLogs = remember(state.logs) { state.logs.takeLast(600) }
    LazyColumn(
        modifier = Modifier.fillMaxSize().overScrollVertical(
            onOffsetChanged = LocalMtkOverscrollOffset.current
        ).then(
            LocalMtkTopBarNestedScrollConnection.current?.let { Modifier.nestedScroll(it) } ?: Modifier
        ),
        overscrollEffect = null,
        contentPadding = PaddingValues(top = 4.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            MtkSectionTitle("运行日志")
            MiuixCard(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(12.dp)
            ) {
                Text(
                    state.logs.size.toString() + " 条日志 · " + state.backups.size + " 个备份文件",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }
        }
        if (state.logs.isEmpty()) {
            item {
                Text(
                    "暂无日志",
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                    style = MiuixTheme.textStyles.footnote2,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }
        } else {
            itemsIndexed(
                visibleLogs,
                key = { index, line -> "runtime-log-$index-$line" },
                contentType = { _, _ -> "log-line" }
            ) { _, line ->
                Text(
                    line,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 3.dp),
                    fontFamily = FontFamily.Monospace,
                    style = MiuixTheme.textStyles.footnote2
                )
            }
        }
        item {
            MtkSectionTitle("备份文件")
            if (state.backups.isEmpty()) {
                MiuixCard(
                    modifier = Modifier.fillMaxWidth(),
                    insideMargin = PaddingValues(12.dp)
                ) {
                    Text(
                        "暂无备份文件。",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                }
            }
        }
        items(
            state.backups,
            key = { it.name },
            contentType = { "backup-file-row" }
        ) { file ->
            MiuixCard(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(horizontal = 12.dp, vertical = 8.dp)
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(file.name, style = MiuixTheme.textStyles.body2)
                        Text(
                            formatSize(file.bytes),
                            style = MiuixTheme.textStyles.footnote2,
                            color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                        )
                    }
                    MiuixTextButton(
                        text = "导出",
                        enabled = enabled,
                        onClick = { onExport(file.name) }
                    )
                }
            }
        }
    }
}

@Composable
private fun MorePage(
    onOpen: (Page) -> Unit,
    themeMode: String,
    onThemeModeChange: (String) -> Unit,
    iot: Boolean,
    onIotChange: (Boolean) -> Unit,
    backupDir: String,
    onSaveBackupDir: (String) -> Unit,
    backupDirEnabled: Boolean
) {
    var backupDirDraft by remember(backupDir) { mutableStateOf(backupDir) }
    val themeOptions = listOf("跟随系统", "浅色", "深色")
    val themeValues = listOf("System", "Light", "Dark")
    val selectedThemeIndex = themeValues.indexOf(themeMode).coerceAtLeast(0)

    LazyColumn(
        modifier = Modifier.fillMaxSize().overScrollVertical(
            onOffsetChanged = LocalMtkOverscrollOffset.current
        ).then(
            LocalMtkTopBarNestedScrollConnection.current?.let { Modifier.nestedScroll(it) } ?: Modifier
        ),
        overscrollEffect = null,
        contentPadding = PaddingValues(top = 4.dp, bottom = 100.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            MtkSectionTitle("外观")
            MiuixCard(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(0.dp)
            ) {
                OverlayDropdownPreference(
                    title = "主题模式",
                    summary = "控制应用的明暗外观",
                    items = themeOptions,
                    selectedIndex = selectedThemeIndex,
                    onSelectedIndexChange = { index ->
                        themeValues.getOrNull(index)?.let(onThemeModeChange)
                    }
                )
            }
        }
        item {
            MtkSectionTitle("备份保存目录")
            MiuixCard(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(12.dp)
            ) {
                Column(verticalArrangement = Arrangement.spacedBy(9.dp)) {
                    Text(
                        "设置 Termux 中读取备份、GPT 导出和密钥参数的保存位置。",
                        style = MiuixTheme.textStyles.footnote1,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    MiuixTextField(
                        value = backupDirDraft,
                        onValueChange = { backupDirDraft = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        label = "Termux 保存目录"
                    )
                    Text(
                        "例如 ~/mtk-backup 或 ~/Backups/MTKClient。目录必须位于 Termux HOME 内。",
                        style = MiuixTheme.textStyles.footnote2,
                        color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                    )
                    MiuixButton(
                        enabled = backupDirEnabled && backupDirDraft.isNotBlank(),
                        onClick = { onSaveBackupDir(backupDirDraft.trim()) },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text("保存目录")
                    }
                }
            }
        }
        item {
            MtkSectionTitle("连接")
            MiuixCard(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(0.dp)
            ) {
                SwitchPreference(
                    title = "IoT 模式",
                    summary = "后续 MTKClient 连接使用 IoT 参数",
                    checked = iot,
                    onCheckedChange = onIotChange
                )
            }
        }
        item {
            MtkSectionTitle("功能工具")
            MiuixCard(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(0.dp)
            ) {
                ArrowPreference(
                    title = "擦除分区",
                    summary = "选择 GPT 分区或特殊存储区域",
                    onClick = { onOpen(Page.ERASE) }
                )
                ArrowPreference(
                    title = "Flash Tools",
                    summary = "整区读写、擦除、Bootloader 和偏移工具",
                    onClick = { onOpen(Page.TOOLS) }
                )
                ArrowPreference(
                    title = "Keys",
                    summary = "生成 RPMB、FDE 硬件密钥并导出参数",
                    onClick = { onOpen(Page.KEYS) }
                )
                ArrowPreference(
                    title = "高级命令",
                    summary = "原版 mtk.py / stage2.py 命令入口",
                    onClick = { onOpen(Page.COMMAND) }
                )
                ArrowPreference(
                    title = "Debug Log",
                    summary = "实时日志、任务进度和备份文件导出",
                    onClick = { onOpen(Page.LOG) }
                )
            }
        }
        item {
            MtkSectionTitle("安全")
            MiuixCard(
                modifier = Modifier.fillMaxWidth(),
                insideMargin = PaddingValues(14.dp)
            ) {
                Text(
                    "高风险写入、擦除和 Bootloader 操作仍要求输入完整确认语句。",
                    style = MiuixTheme.textStyles.footnote1,
                    color = MiuixTheme.colorScheme.onSurfaceVariantSummary
                )
            }
        }
    }
}

private fun queryDisplayName(context: Context, uri: Uri): String {
    val cursor = context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
    return cursor?.use {
        if (it.moveToFirst()) it.getString(0) else "upload_" + System.currentTimeMillis() + ".bin"
    } ?: "upload_" + System.currentTimeMillis() + ".bin"
}

private fun quoteArg(value: String): String = "'" + value.replace("'", "'\\''") + "'"

private fun parseNonNegativeInteger(value: String): Long? {
    val raw = value.trim()
    if (raw.isEmpty()) return null
    val isHex = raw.startsWith("0x", ignoreCase = true)
    val digits = if (isHex) raw.drop(2) else raw
    if (digits.isEmpty()) return null
    if (isHex) {
        if (digits.any { it.digitToIntOrNull(16) == null }) return null
        return digits.toLongOrNull(16)
    }
    if (digits.any { !it.isDigit() }) return null
    return digits.toLongOrNull()
}

private fun isValidNonNegativeRange(offset: String, length: String): Boolean {
    val start = parseNonNegativeInteger(offset) ?: return false
    val size = parseNonNegativeInteger(length) ?: return false
    return size > 0 && start <= Long.MAX_VALUE - (size - 1)
}

private fun isValidPositiveCountRange(startValue: String, countValue: String): Boolean {
    val start = parseNonNegativeInteger(startValue) ?: return false
    val count = parseNonNegativeInteger(countValue) ?: return false
    return count > 0 && start <= Long.MAX_VALUE - (count - 1)
}

private fun commandRisky(line: String): Boolean {
    val args = line.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
    if (args.isEmpty()) return false

    // Recognize direct calls and interpreter-wrapped calls such as:
    //   stage2 memwrite ...
    //   python3 -u /path/to/stage2.py memwrite ...
    //   python /path/to/mtk.py w ...
    fun scriptName(value: String): String =
        value.substringAfterLast('/').trim('"', '\'').lowercase(Locale.ROOT)

    val stage2Index = args.indexOfFirst { scriptName(it) == "stage2.py" || scriptName(it) == "stage2" }
    if (args.firstOrNull() == "stage2" || stage2Index >= 0) {
        val commandIndex = if (stage2Index >= 0) stage2Index + 1 else 1
        return args.getOrNull(commandIndex) in setOf("memwrite", "reboot", "seccfg")
    }

    val mtkScriptIndex = args.indexOfFirst { scriptName(it) == "mtk.py" }
    val parts = when {
        mtkScriptIndex >= 0 -> args.drop(mtkScriptIndex + 1)
        args.firstOrNull() in setOf("python", "python3") && args.size > 1 -> args.drop(2)
        else -> args
    }
    val commands = setOf(
        "printgpt", "gpt", "r", "rl", "rf", "rs", "ro", "w", "wf", "wl", "wo",
        "e", "es", "ess", "footer", "fs", "reset", "meta", "meta2", "dumpbrom",
        "dumpsram", "dumppreloader", "payload", "crash", "brute", "gettargetconfig",
        "logs", "peek", "stage", "plstage", "da", "devices", "script", "multi"
    )
    val index = parts.indexOfFirst { it in commands }
    if (index < 0) return false
    val command = parts[index]
    val tail = parts.drop(index + 1)
    if (command in setOf("w", "wf", "wl", "wo", "e", "es", "ess", "reset", "meta", "meta2", "payload", "crash", "brute", "stage", "plstage", "dumpbrom", "dumppreloader", "script", "multi")) return true
    if (command == "fs" && "--rw" in tail) return true
    if (command == "da" && tail.isNotEmpty()) {
        if (tail[0] in setOf("poke", "seccfg", "patchmodem", "vbmeta")) return true
        if (tail[0] == "rpmb" && tail.size > 1 && tail[1] in setOf("w", "e", "a")) return true
        if (tail[0] == "imei" && "--write" in tail) return true
    }
    return false
}

private fun formatSize(n: Long): String = when {
    n >= 1024L * 1024L * 1024L -> "%.2f GiB".format(n / (1024.0 * 1024.0 * 1024.0))
    n >= 1024L * 1024L -> "%.2f MiB".format(n / (1024.0 * 1024.0))
    n >= 1024L -> "%.1f KiB".format(n / 1024.0)
    else -> n.toString() + " B"
}
