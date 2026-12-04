package cn.wust.campus.devtools

import android.content.Context
import android.os.Build
import android.util.Log
import cn.wust.campus.BuildConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicLong

class DebugLogStore(private val maxEntries: Int = 2000) {
    private val seq = AtomicLong(1L)
    private val lock = Any()
    private val buffer = ArrayDeque<DevLogEntry>(maxEntries)
    private val _logs = MutableStateFlow<List<DevLogEntry>>(emptyList())
    val logs: StateFlow<List<DevLogEntry>> = _logs.asStateFlow()

    @Volatile
    private var logFile: File? = null

    fun init(context: Context) {
        val dir = File(context.cacheDir, "debug_exports").apply { mkdirs() }
        logFile = File(dir, "app_runtime.log")
        val prevHandler = Thread.getDefaultUncaughtExceptionHandler()
        Thread.setDefaultUncaughtExceptionHandler { thread, throwable ->
            append(
                level = DevLogLevel.ERROR,
                tag = "UncaughtException",
                message = "Thread=${thread.name} crashed: ${throwable.message}",
                throwable = throwable
            )
            prevHandler?.uncaughtException(thread, throwable)
        }
        append(
            level = DevLogLevel.INFO,
            tag = "AppBoot",
            message = "Debug DevTools initialized (${BuildConfig.APPLICATION_ID} v${BuildConfig.VERSION_NAME}, SDK ${Build.VERSION.SDK_INT})"
        )
    }

    fun append(level: DevLogLevel, tag: String, message: String, throwable: Throwable? = null) {
        val stack = throwable?.stackTraceToString()
        val entry = DevLogEntry(
            id = seq.getAndIncrement(),
            timestampMs = System.currentTimeMillis(),
            level = level,
            tag = tag,
            message = message,
            throwable = stack
        )
        runCatching {
            when (level) {
                DevLogLevel.DEBUG -> Log.d(tag, message, throwable)
                DevLogLevel.INFO -> Log.i(tag, message, throwable)
                DevLogLevel.WARN -> Log.w(tag, message, throwable)
                DevLogLevel.ERROR -> Log.e(tag, message, throwable)
            }
        }
        val snapshot: List<DevLogEntry>
        synchronized(lock) {
            if (buffer.size >= maxEntries) buffer.removeFirst()
            buffer.addLast(entry)
            snapshot = buffer.toList()
        }
        _logs.value = snapshot
        runCatching {
            logFile?.let { file ->
                if (file.length() > 2 * 1024 * 1024) {
                    file.writeText("")
                }
                file.appendText(formatLine(entry) + "\n")
            }
        }
    }

    fun clear() {
        synchronized(lock) { buffer.clear() }
        _logs.value = emptyList()
        runCatching { logFile?.writeText("") }
    }

    fun exportAsText(context: Context): String {
        val header = buildString {
            appendLine("=== WUST Campus Debug Logs ===")
            appendLine("App: ${BuildConfig.APPLICATION_ID} ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
            appendLine("Device: ${Build.MANUFACTURER} ${Build.MODEL} (Android ${Build.VERSION.RELEASE}, API ${Build.VERSION.SDK_INT})")
            appendLine("ExportedAt: ${formatTimestamp(System.currentTimeMillis())}")
            appendLine("Entries: ${_logs.value.size}")
            appendLine("==============================")
            appendLine()
        }
        val body = _logs.value.joinToString("\n") { formatLine(it) }
        return header + body
    }

    companion object {
        private fun formatTimestamp(ms: Long): String {
            val fmt = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.US)
            return fmt.format(Date(ms))
        }

        fun formatLine(entry: DevLogEntry): String {
            val base = "${formatTimestamp(entry.timestampMs)} [${entry.level.name}] [${entry.tag}] ${entry.message}"
            return if (entry.throwable.isNullOrBlank()) base else "$base\n${entry.throwable}"
        }
    }
}
