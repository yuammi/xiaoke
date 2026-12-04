package cn.wust.campus.devtools

import android.content.Context
import androidx.compose.runtime.Composable
import kotlinx.coroutines.flow.StateFlow
import okhttp3.Interceptor
import java.io.File

enum class DevLogLevel {
    DEBUG, INFO, WARN, ERROR
}

data class DevLogEntry(
    val id: Long,
    val timestampMs: Long,
    val level: DevLogLevel,
    val tag: String,
    val message: String,
    val throwable: String? = null
)

data class DevHeader(
    val name: String,
    val value: String
)

data class DevNetworkRecord(
    val id: Long,
    val startedAtMs: Long,
    val durationMs: Long,
    val source: String, // "okhttp" | "webview"
    val method: String,
    val url: String,
    val statusCode: Int,
    val statusMessage: String,
    val requestHeaders: List<DevHeader>,
    val requestBody: String?,
    val requestBodySize: Long,
    val responseHeaders: List<DevHeader>,
    val responseBody: String?,
    val responseBodySize: Long,
    val mimeType: String,
    val error: String? = null
)

interface DevToolsBridge {
    val isEnabled: Boolean
    val logs: StateFlow<List<DevLogEntry>>
    val networkRecords: StateFlow<List<DevNetworkRecord>>

    fun init(context: Context)
    fun log(level: DevLogLevel, tag: String, message: String, throwable: Throwable? = null)
    fun createOkHttpInterceptor(): Interceptor?
    fun recordWebViewEvent(
        method: String,
        url: String,
        statusCode: Int = 200,
        statusMessage: String = "OK",
        durationMs: Long = 0L,
        detail: String? = null,
        error: String? = null
    )
    fun clearLogs()
    fun clearNetworkRecords()
    fun exportLogsText(context: Context): String
    fun exportHarJson(redactSensitive: Boolean): String
    fun exportNetworkJson(redactSensitive: Boolean): String
    fun writeDebugZipBundle(context: Context, redactSensitive: Boolean): File?

    @Composable
    fun DeveloperModeScreen(
        onBack: () -> Unit,
        onTriggerLiveNotification: (fallback: Boolean) -> Unit,
        onTestWustParser: (html: String) -> String,
        onSimulateExpiredPlatform: () -> Unit
    )
}

object DevTools : DevToolsBridge by DevToolsBridgeImpl()
