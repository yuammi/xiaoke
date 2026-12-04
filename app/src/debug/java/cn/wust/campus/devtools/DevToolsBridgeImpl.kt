package cn.wust.campus.devtools

import android.content.Context
import androidx.compose.runtime.Composable
import kotlinx.coroutines.flow.StateFlow
import okhttp3.Interceptor
import java.io.File

internal class DevToolsBridgeImpl : DevToolsBridge {
    private val logStore = DebugLogStore()
    private val networkRecorder = DebugNetworkRecorder(logStore)

    override val isEnabled: Boolean = true
    override val logs: StateFlow<List<DevLogEntry>> = logStore.logs
    override val networkRecords: StateFlow<List<DevNetworkRecord>> = networkRecorder.records

    override fun init(context: Context) {
        logStore.init(context)
    }

    override fun log(level: DevLogLevel, tag: String, message: String, throwable: Throwable?) {
        logStore.append(level, tag, message, throwable)
    }

    override fun createOkHttpInterceptor(): Interceptor = networkRecorder.createOkHttpInterceptor()

    override fun recordWebViewEvent(
        method: String,
        url: String,
        statusCode: Int,
        statusMessage: String,
        durationMs: Long,
        detail: String?,
        error: String?
    ) {
        networkRecorder.recordWebViewEvent(
            method = method,
            url = url,
            statusCode = statusCode,
            statusMessage = statusMessage,
            durationMs = durationMs,
            detail = detail,
            error = error
        )
    }

    override fun clearLogs() = logStore.clear()
    override fun clearNetworkRecords() = networkRecorder.clear()
    override fun exportLogsText(context: Context): String = logStore.exportAsText(context)
    override fun exportHarJson(redactSensitive: Boolean): String =
        HarExporter.buildHarJson(networkRecorder.records.value, redactSensitive)

    override fun exportNetworkJson(redactSensitive: Boolean): String =
        HarExporter.buildNetworkRecordsJson(networkRecorder.records.value, redactSensitive)

    override fun writeDebugZipBundle(context: Context, redactSensitive: Boolean): File =
        HarExporter.writeZipBundle(
            context = context,
            logsText = exportLogsText(context),
            records = networkRecorder.records.value,
            redactSensitive = redactSensitive
        )

    @Composable
    override fun DeveloperModeScreen(
        onBack: () -> Unit,
        onTriggerLiveNotification: (fallback: Boolean) -> Unit,
        onTestWustParser: (html: String) -> String,
        onSimulateExpiredPlatform: () -> Unit
    ) {
        DebugDeveloperModeScreen(
            bridge = this,
            onBack = onBack,
            onTriggerLiveNotification = onTriggerLiveNotification,
            onTestWustParser = onTestWustParser,
            onSimulateExpiredPlatform = onSimulateExpiredPlatform
        )
    }
}
