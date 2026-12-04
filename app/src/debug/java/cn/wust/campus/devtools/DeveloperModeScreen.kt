package cn.wust.campus.devtools

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Share
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import cn.wust.campus.BuildConfig
import cn.wust.campus.ui.components.AppCompactTabRow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DebugDeveloperModeScreen(
    bridge: DevToolsBridge,
    onBack: () -> Unit,
    onTriggerLiveNotification: (fallback: Boolean) -> Unit,
    onTestWustParser: (html: String) -> String,
    onSimulateExpiredPlatform: () -> Unit
) {
    val context = LocalContext.current
    val logs by bridge.logs.collectAsState()
    val records by bridge.networkRecords.collectAsState()

    var selectedTab by remember { mutableIntStateOf(0) }
    var redactSensitive by remember { mutableStateOf(true) }
    var searchQuery by remember { mutableStateOf("") }
    var selectedLevel by remember { mutableStateOf<DevLogLevel?>(null) }
    var inspectingRecord by remember { mutableStateOf<DevNetworkRecord?>(null) }
    var pendingSaveContent by remember { mutableStateOf<String?>(null) }
    var parserInput by remember { mutableStateOf("") }
    var parserOutput by remember { mutableStateOf("") }

    val saveTextLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        val content = pendingSaveContent
        pendingSaveContent = null
        if (uri != null && content != null) {
            runCatching {
                context.contentResolver.openOutputStream(uri)?.use { out ->
                    out.write(content.toByteArray(Charsets.UTF_8))
                }
            }.onSuccess {
                Toast.makeText(context, "已保存调试文件", Toast.LENGTH_SHORT).show()
            }.onFailure { err ->
                Toast.makeText(context, "保存失败：${err.message}", Toast.LENGTH_SHORT).show()
            }
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("开发者模式（Debug）") },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "返回")
                    }
                },
                actions = {
                    IconButton(onClick = {
                        val zipFile = bridge.writeDebugZipBundle(context, redactSensitive)
                        if (zipFile != null) {
                            shareFile(context, zipFile, "application/zip", "分享调试压缩包")
                        }
                    }) {
                        Icon(Icons.Default.Share, contentDescription = "分享完整调试包")
                    }
                }
            )
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("导出时隐藏 Cookie 与密码", style = MaterialTheme.typography.labelLarge)
                            Text(
                                if (redactSensitive) "当前为脱敏模式，可安全发给他人排查" else "当前为完整诊断模式，含原始 Cookie",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = redactSensitive, onCheckedChange = { redactSensitive = it })
                    }

                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        AssistChip(
                            onClick = {
                                val text = bridge.exportLogsText(context)
                                pendingSaveContent = text
                                saveTextLauncher.launch("xiaoke-logs-${fileStamp()}.log")
                            },
                            label = { Text("保存日志 .log") },
                            leadingIcon = { Icon(Icons.Default.Download, contentDescription = null) }
                        )
                        AssistChip(
                            onClick = {
                                val har = bridge.exportHarJson(redactSensitive)
                                pendingSaveContent = har
                                saveTextLauncher.launch("xiaoke-network-${fileStamp()}.har")
                            },
                            label = { Text("导出网络 .har") },
                            leadingIcon = { Icon(Icons.Default.Download, contentDescription = null) }
                        )
                        AssistChip(
                            onClick = {
                                val json = bridge.exportNetworkJson(redactSensitive)
                                pendingSaveContent = json
                                saveTextLauncher.launch("xiaoke-network-${fileStamp()}.json")
                            },
                            label = { Text("导出网络 .json") },
                            leadingIcon = { Icon(Icons.Default.Download, contentDescription = null) }
                        )
                        AssistChip(
                            onClick = {
                                val zip = bridge.writeDebugZipBundle(context, redactSensitive)
                                if (zip != null) {
                                    shareFile(context, zip, "application/zip", "分享调试包（日志 + HAR）")
                                }
                            },
                            label = { Text("分享 ZIP 包") },
                            leadingIcon = { Icon(Icons.Default.Share, contentDescription = null) }
                        )
                    }
                }
            }

            AppCompactTabRow(
                selectedTabIndex = selectedTab,
                tabs = listOf("网络 (${records.size})", "日志 (${logs.size})", "工具"),
                onSelect = { selectedTab = it }
            )

            when (selectedTab) {
                0 -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        OutlinedTextField(
                            value = searchQuery,
                            onValueChange = { searchQuery = it },
                            placeholder = { Text("筛选 URL / 方法 / 状态码") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { bridge.clearNetworkRecords() }) {
                            Icon(Icons.Default.Delete, contentDescription = "清空网络记录")
                        }
                    }

                    val filtered = remember(records, searchQuery) {
                        records.asReversed().filter { r ->
                            searchQuery.isBlank() ||
                                r.url.contains(searchQuery, ignoreCase = true) ||
                                r.method.contains(searchQuery, ignoreCase = true) ||
                                r.statusCode.toString().contains(searchQuery)
                        }
                    }

                    if (filtered.isEmpty()) {
                        BoxEmptyHint("暂无网络请求记录，登录教务或同步平台后将自动捕获")
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            items(filtered, key = { it.id }) { rec ->
                                Card(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .clickable { inspectingRecord = rec },
                                    shape = RoundedCornerShape(14.dp)
                                ) {
                                    Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.SpaceBetween
                                        ) {
                                            Text(
                                                "${rec.method} ${rec.statusCode} · ${rec.source}",
                                                fontWeight = FontWeight.SemiBold,
                                                fontSize = 12.sp,
                                                color = if (rec.statusCode in 200..399) {
                                                    MaterialTheme.colorScheme.primary
                                                } else {
                                                    MaterialTheme.colorScheme.error
                                                }
                                            )
                                            Text(
                                                "${rec.durationMs} ms · ${rec.responseBodySize} B",
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        Text(
                                            if (redactSensitive) HarExporter.redactUrlQuery(rec.url) else rec.url,
                                            fontSize = 12.sp,
                                            fontFamily = FontFamily.Monospace,
                                            maxLines = 2,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                        if (rec.error != null) {
                                            Text(
                                                rec.error,
                                                fontSize = 11.sp,
                                                color = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                1 -> {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 16.dp, vertical = 6.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            modifier = Modifier
                                .weight(1f)
                                .horizontalScroll(rememberScrollState()),
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            FilterChip(
                                selected = selectedLevel == null,
                                onClick = { selectedLevel = null },
                                label = { Text("全部", maxLines = 1, softWrap = false) }
                            )
                            DevLogLevel.entries.forEach { lvl ->
                                FilterChip(
                                    selected = selectedLevel == lvl,
                                    onClick = { selectedLevel = if (selectedLevel == lvl) null else lvl },
                                    label = { Text(lvl.name, maxLines = 1, softWrap = false) }
                                )
                            }
                        }
                        IconButton(onClick = { bridge.clearLogs() }) {
                            Icon(Icons.Default.Delete, contentDescription = "清空日志")
                        }
                    }

                    val filteredLogs = remember(logs, selectedLevel, searchQuery) {
                        logs.asReversed().filter { e ->
                            (selectedLevel == null || e.level == selectedLevel) &&
                                (searchQuery.isBlank() ||
                                    e.tag.contains(searchQuery, true) ||
                                    e.message.contains(searchQuery, true))
                        }
                    }

                    if (filteredLogs.isEmpty()) {
                        BoxEmptyHint("暂无日志记录")
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            items(filteredLogs, key = { it.id }) { entry ->
                                Card(
                                    modifier = Modifier.fillMaxWidth(),
                                    shape = RoundedCornerShape(12.dp),
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                                ) {
                                    Column(modifier = Modifier.padding(10.dp)) {
                                        Text(
                                            "[${entry.level.name}] ${entry.tag} · ${shortTime(entry.timestampMs)}",
                                            fontSize = 11.sp,
                                            fontWeight = FontWeight.SemiBold,
                                            color = if (entry.level == DevLogLevel.ERROR) {
                                                MaterialTheme.colorScheme.error
                                            } else {
                                                MaterialTheme.colorScheme.primary
                                            }
                                        )
                                        Text(
                                            entry.message,
                                            fontSize = 12.sp,
                                            fontFamily = FontFamily.Monospace
                                        )
                                        if (!entry.throwable.isNullOrBlank()) {
                                            Text(
                                                entry.throwable.take(500),
                                                fontSize = 10.sp,
                                                fontFamily = FontFamily.Monospace,
                                                color = MaterialTheme.colorScheme.error
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }

                2 -> {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .verticalScroll(rememberScrollState())
                            .padding(16.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        Text(
                            "构建信息：${BuildConfig.APPLICATION_ID} · v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            Button(
                                onClick = { onTriggerLiveNotification(false) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                            ) {
                                Text("测试实况通知", maxLines = 1, softWrap = false)
                            }
                            OutlinedButton(
                                onClick = { onTriggerLiveNotification(true) },
                                shape = RoundedCornerShape(14.dp),
                                modifier = Modifier
                                    .weight(1f)
                                    .height(44.dp)
                            ) {
                                Text("测试通知栏回退", maxLines = 1, softWrap = false)
                            }
                        }

                        OutlinedButton(
                            onClick = onSimulateExpiredPlatform,
                            shape = RoundedCornerShape(14.dp),
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(44.dp)
                        ) {
                            Text("模拟雨课堂登录过期", maxLines = 1, softWrap = false)
                        }

                        HorizontalDivider()

                        Text("教务课表 HTML 解析测试", style = MaterialTheme.typography.titleSmall)
                        OutlinedTextField(
                            value = parserInput,
                            onValueChange = { parserInput = it },
                            placeholder = { Text("粘贴 xskb_list.do HTML 片段") },
                            minLines = 4,
                            maxLines = 8,
                            modifier = Modifier.fillMaxWidth()
                        )
                        Button(
                            onClick = { parserOutput = onTestWustParser(parserInput) },
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            Text("运行解析器")
                        }
                        if (parserOutput.isNotBlank()) {
                            Card(
                                modifier = Modifier.fillMaxWidth(),
                                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow)
                            ) {
                                Text(
                                    parserOutput,
                                    modifier = Modifier.padding(12.dp),
                                    fontFamily = FontFamily.Monospace,
                                    fontSize = 11.sp
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    inspectingRecord?.let { rec ->
        val reqHeaders = if (redactSensitive) HarExporter.redactHeaders(rec.requestHeaders) else rec.requestHeaders
        val resHeaders = if (redactSensitive) HarExporter.redactHeaders(rec.responseHeaders) else rec.responseHeaders
        val reqBody = if (redactSensitive) HarExporter.redactBody(rec.requestBody) else rec.requestBody
        val resBody = if (redactSensitive) HarExporter.redactBody(rec.responseBody) else rec.responseBody
        AlertDialog(
            onDismissRequest = { inspectingRecord = null },
            title = { Text("${rec.method} ${rec.statusCode}") },
            text = {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text(
                        if (redactSensitive) HarExporter.redactUrlQuery(rec.url) else rec.url,
                        fontFamily = FontFamily.Monospace,
                        fontSize = 11.sp
                    )
                    Text("耗时：${rec.durationMs} ms · MIME：${rec.mimeType}", fontSize = 11.sp)
                    if (reqHeaders.isNotEmpty()) {
                        Text("请求头", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                        Text(
                            reqHeaders.joinToString("\n") { "${it.name}: ${it.value}" },
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp
                        )
                    }
                    if (!reqBody.isNullOrBlank()) {
                        Text("请求体", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                        Text(reqBody.take(2000), fontFamily = FontFamily.Monospace, fontSize = 10.sp)
                    }
                    if (resHeaders.isNotEmpty()) {
                        Text("响应头", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                        Text(
                            resHeaders.joinToString("\n") { "${it.name}: ${it.value}" },
                            fontFamily = FontFamily.Monospace,
                            fontSize = 10.sp
                        )
                    }
                    if (!resBody.isNullOrBlank()) {
                        Text("响应体预览", fontWeight = FontWeight.SemiBold, fontSize = 12.sp)
                        Text(resBody.take(3000), fontFamily = FontFamily.Monospace, fontSize = 10.sp)
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { inspectingRecord = null }) {
                    Text("关闭")
                }
            }
        )
    }
}

@Composable
private fun BoxEmptyHint(text: String) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(modifier = Modifier.height(16.dp))
        Text(text, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun shareFile(context: Context, file: File, mimeType: String, chooserTitle: String) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
    val intent = Intent(Intent.ACTION_SEND).apply {
        type = mimeType
        putExtra(Intent.EXTRA_STREAM, uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(intent, chooserTitle))
}

private fun fileStamp(): String = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())

private fun shortTime(ms: Long): String = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date(ms))
