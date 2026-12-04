package cn.wust.campus.devtools

import android.content.Context
import androidx.compose.runtime.Composable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import okhttp3.Interceptor
import java.io.File

internal class DevToolsBridgeImpl : DevToolsBridge {
    override val isEnabled: Boolean = false
    override val logs: StateFlow<List<DevLogEntry>> = MutableStateFlow(emptyList())
    override val networkRecords: StateFlow<List<DevNetworkRecord>> = MutableStateFlow(emptyList())

    override fun init(context: Context) = Unit
    override fun log(level: DevLogLevel, tag: String, message: String, throwable: Throwable?) = Unit
    override fun createOkHttpInterceptor(): Interceptor? = null
    override fun recordWebViewEvent(
        method: String,
        url: String,
        statusCode: Int,
        statusMessage: String,
        durationMs: Long,
        detail: String?,
        error: String?
    ) = Unit

    override fun clearLogs() = Unit
    override fun clearNetworkRecords() = Unit
    override fun exportLogsText(context: Context): String = ""
    override fun exportHarJson(redactSensitive: Boolean): String = "{}"
    override fun exportNetworkJson(redactSensitive: Boolean): String = "[]"
    override fun writeDebugZipBundle(context: Context, redactSensitive: Boolean): File? = null

    @Composable
    override fun DeveloperModeScreen(
        onBack: () -> Unit,
        onTriggerLiveNotification: (fallback: Boolean) -> Unit,
        onTestWustParser: (html: String) -> String,
        onSimulateExpiredPlatform: () -> Unit
    ) = Unit
}
