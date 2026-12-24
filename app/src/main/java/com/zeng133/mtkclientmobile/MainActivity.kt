package com.zeng133.mtkclientmobile

import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { MtkApp() }
    }
}

private data class Part(val name: String, val offset: String, val length: String, val bytes: Long)
private data class State(
    val running: Boolean = false,
    val kind: String = "空闲",
    val exit: Int? = null,
    val cancelled: Boolean = false,
    val stopRequested: Boolean = false,
    val parts: List<Part> = emptyList(),
    val logs: List<String> = emptyList(),
    val backupDir: String = "~/mtk-backup"
)

private object BridgeApi {
    private const val BASE = "http://127.0.0.1:18765"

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

    fun state(token: String): State {
        val j = request("/api/state", token, "GET")
        val job = j.optJSONObject("job") ?: JSONObject()
        val a = j.optJSONArray("partitions") ?: JSONArray()
        val parts = buildList {
            for (i in 0 until a.length()) {
                val p = a.optJSONObject(i) ?: continue
                add(Part(p.optString("name"), p.optString("offset"), p.optString("length"), p.optLong("size_bytes")))
            }
        }
        val l = j.optJSONArray("logs") ?: JSONArray()
        val logs = buildList { for (i in 0 until l.length()) add(l.optString(i)) }
        return State(
            running = job.optBoolean("running"),
            kind = job.optString("kind", "空闲"),
            exit = if (job.has("exit_code") && !job.isNull("exit_code")) job.optInt("exit_code") else null,
            cancelled = job.optBoolean("cancelled"),
            stopRequested = job.optBoolean("stop_requested"),
            parts = parts, logs = logs, backupDir = j.optString("backup_dir", "~/mtk-backup")
        )
    }

    fun connect(token: String) = request("/api/connect", token, "POST", JSONObject())
    fun stop(token: String) = request("/api/stop", token, "POST", JSONObject())
    fun backup(token: String, name: String) =
        request("/api/backup", token, "POST", JSONObject().put("partition", name))
}

private object TermuxCommand {
    fun start(context: Context) {
        val command = "bash \"\$HOME/mtkclient-gui/start_backend.sh\" >/dev/null 2>&1"
        val intent = Intent("com.termux.RUN_COMMAND").apply {
            setClassName("com.termux", "com.termux.app.RunCommandService")
            putExtra("com.termux.RUN_COMMAND_PATH", "/data/data/com.termux/files/usr/bin/bash")
            putExtra("com.termux.RUN_COMMAND_ARGUMENTS", arrayOf("-lc", command))
            putExtra("com.termux.RUN_COMMAND_WORKDIR", "/data/data/com.termux/files/home")
            putExtra("com.termux.RUN_COMMAND_BACKGROUND", true)
            putExtra("com.termux.RUN_COMMAND_SESSION_ACTION", "0")
        }
        context.startService(intent)
    }
}

@Composable
private fun MtkApp() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("mtkclient_mobile", Context.MODE_PRIVATE) }
    var token by remember { mutableStateOf(prefs.getString("token", "") ?: "") }
    var state by remember { mutableStateOf(State()) }
    var selected by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("先启动 Termux 后端。") }
    var tab by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(token) {
        if (token.isBlank()) return@LaunchedEffect
        while (true) {
            try {
                state = withContext(Dispatchers.IO) { BridgeApi.state(token.trim()) }
                message = when { state.running && state.stopRequested -> "正在停止：" + state.kind; state.running -> "任务运行中：" + state.kind; else -> "后端在线" }
            } catch (_: Exception) { message = "后端未连接，请启动 Termux 后端并检查令牌。" }
            delay(1500)
        }
    }

    MaterialTheme(colorScheme = darkColorScheme()) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(
                Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("MTKClient Mobile", style = MaterialTheme.typography.headlineSmall)
                Text("Android 原生控制台 · 只读模式", color = MaterialTheme.colorScheme.secondary)
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("Termux 后端", style = MaterialTheme.typography.titleMedium)
                        Text(message, style = MaterialTheme.typography.bodySmall)
                        OutlinedTextField(
                            value = token,
                            onValueChange = { token = it; prefs.edit().putString("token", it).apply() },
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true,
                            label = { Text("访问令牌") }
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(onClick = {
                                try { TermuxCommand.start(context); message = "已请求启动后端。" }
                                catch (e: Exception) { message = "启动失败：" + e.message }
                            }) { Text("启动后端") }
                            Button(onClick = {
                                scope.launch {
                                    try { state = withContext(Dispatchers.IO) { BridgeApi.state(token.trim()) }; message = "后端在线" }
                                    catch (e: Exception) { message = "连接失败：" + e.message }
                                }
                            }) { Text("测试连接") }
                        }
                    }
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        enabled = !busy && !state.running && token.isNotBlank(),
                        onClick = {
                            scope.launch {
                                busy = true
                                try {
                                    withContext(Dispatchers.IO) { BridgeApi.connect(token.trim()) }
                                    message = "已启动 GPT 读取，请让词典笔进入 Preloader。"
                                } catch (e: Exception) { message = "启动失败：" + e.message }
                                finally { busy = false }
                            }
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("连接设备 / 读取 GPT") }
                    Button(
                        enabled = state.running && !state.stopRequested && token.isNotBlank(),
                        onClick = {
                            scope.launch {
                                try {
                                    withContext(Dispatchers.IO) { BridgeApi.stop(token.trim()) }
                                    message = "已请求停止当前任务，正在等待进程退出。"
                                } catch (e: Exception) { message = "停止失败：" + e.message }
                            }
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error)
                    ) { Text(if (state.stopRequested) "正在停止" else "停止") }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(onClick = { tab = false }) { Text("分区") }
                    Button(onClick = { tab = true }) { Text("日志") }
                }
                HorizontalDivider()

                if (!tab) {
                    Text("GPT 分区：" + state.parts.size + " 项", style = MaterialTheme.typography.titleMedium)
                    if (state.parts.isEmpty()) {
                        Text("尚无分区表，请先读取 GPT。", color = MaterialTheme.colorScheme.secondary)
                    } else {
                        LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                            items(state.parts, key = { it.name }) { p ->
                                Card(Modifier.fillMaxWidth().clickable { selected = p.name }) {
                                    Column(Modifier.padding(10.dp)) {
                                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                            Text(p.name, style = MaterialTheme.typography.titleSmall)
                                            Text(formatSize(p.bytes), style = MaterialTheme.typography.bodySmall)
                                        }
                                        Text("Offset " + p.offset + " · Length " + p.length, style = MaterialTheme.typography.bodySmall)
                                        if (selected == p.name) Text("已选择", color = MaterialTheme.colorScheme.primary)
                                    }
                                }
                            }
                        }
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text("选择：" + if (selected.isBlank()) "未选择" else selected)
                            Button(enabled = selected.isNotBlank() && !state.running && token.isNotBlank(), onClick = {
                                scope.launch {
                                    try {
                                        withContext(Dispatchers.IO) { BridgeApi.backup(token.trim(), selected) }
                                        message = "已启动 " + selected + " 只读备份。"
                                    } catch (e: Exception) { message = "备份失败：" + e.message }
                                }
                            }) { Text("备份所选分区") }
                        }
                    }
                } else {
                    Text("运行日志", style = MaterialTheme.typography.titleMedium)
                    Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())) {
                        state.logs.takeLast(350).forEach { line ->
                            Text(line, fontFamily = FontFamily.Monospace, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
                Text("备份目录：" + state.backupDir, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.secondary)
                Text(
                    when {
                        state.running && state.stopRequested -> "正在停止：" + state.kind
                        state.running -> "任务运行中：" + state.kind
                        state.cancelled -> "最近任务：已停止 · " + state.kind
                        else -> "最近任务：" + state.kind + " · 退出码：" + (state.exit?.toString() ?: "—")
                    },
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

private fun formatSize(n: Long): String = when {
    n >= 1024L * 1024L * 1024L -> "%.2f GiB".format(n / (1024.0 * 1024.0 * 1024.0))
    n >= 1024L * 1024L -> "%.2f MiB".format(n / (1024.0 * 1024.0))
    n >= 1024L -> "%.1f KiB".format(n / 1024.0)
    else -> n.toString() + " B"
}
