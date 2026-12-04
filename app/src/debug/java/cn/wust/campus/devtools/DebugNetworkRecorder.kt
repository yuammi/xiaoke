package cn.wust.campus.devtools

import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import okhttp3.Interceptor
import okhttp3.MediaType
import okhttp3.Response
import okio.Buffer
import java.nio.charset.Charset
import java.util.concurrent.atomic.AtomicLong

class DebugNetworkRecorder(
    private val logStore: DebugLogStore,
    private val maxRecords: Int = 500,
    private val maxBodyBytes: Long = 512 * 1024L
) {
    private val seq = AtomicLong(1L)
    private val lock = Any()
    private val buffer = ArrayDeque<DevNetworkRecord>(maxRecords)
    private val _records = MutableStateFlow<List<DevNetworkRecord>>(emptyList())
    val records: StateFlow<List<DevNetworkRecord>> = _records.asStateFlow()

    fun createOkHttpInterceptor(): Interceptor = Interceptor { chain ->
        val req = chain.request()
        val startedAt = System.currentTimeMillis()
        val reqHeaders = req.headers.map { (k, v) -> DevHeader(k, v) }
        val (reqBodyText, reqBodySize) = readRequestBody(req.body)

        try {
            val response = chain.proceed(req)
            val durationMs = (System.currentTimeMillis() - startedAt).coerceAtLeast(0L)
            val resHeaders = response.headers.map { (k, v) -> DevHeader(k, v) }
            val mimeType = response.body?.contentType()?.toString() ?: "application/octet-stream"
            val (resBodyText, resBodySize) = peekResponseBody(response)

            val record = DevNetworkRecord(
                id = seq.getAndIncrement(),
                startedAtMs = startedAt,
                durationMs = durationMs,
                source = "okhttp",
                method = req.method,
                url = req.url.toString(),
                statusCode = response.code,
                statusMessage = response.message.ifBlank { "HTTP ${response.code}" },
                requestHeaders = reqHeaders,
                requestBody = reqBodyText,
                requestBodySize = reqBodySize,
                responseHeaders = resHeaders,
                responseBody = resBodyText,
                responseBodySize = resBodySize,
                mimeType = mimeType
            )
            appendRecord(record)
            logStore.append(
                level = if (response.code >= 400) DevLogLevel.WARN else DevLogLevel.DEBUG,
                tag = "Net/OkHttp",
                message = "${req.method} ${response.code} ${req.url.host}${req.url.encodedPath} (${durationMs}ms, ${resBodySize}B)"
            )
            response
        } catch (t: Throwable) {
            val durationMs = (System.currentTimeMillis() - startedAt).coerceAtLeast(0L)
            val record = DevNetworkRecord(
                id = seq.getAndIncrement(),
                startedAtMs = startedAt,
                durationMs = durationMs,
                source = "okhttp",
                method = req.method,
                url = req.url.toString(),
                statusCode = 0,
                statusMessage = "NETWORK_ERROR",
                requestHeaders = reqHeaders,
                requestBody = reqBodyText,
                requestBodySize = reqBodySize,
                responseHeaders = emptyList(),
                responseBody = null,
                responseBodySize = 0L,
                mimeType = "text/plain",
                error = "${t::class.java.simpleName}: ${t.message}"
            )
            appendRecord(record)
            logStore.append(
                level = DevLogLevel.ERROR,
                tag = "Net/OkHttp",
                message = "${req.method} FAIL ${req.url.host}${req.url.encodedPath} (${durationMs}ms): ${t.message}",
                throwable = t
            )
            throw t
        }
    }

    fun recordWebViewEvent(
        method: String,
        url: String,
        statusCode: Int,
        statusMessage: String,
        durationMs: Long,
        detail: String?,
        error: String?
    ) {
        val now = System.currentTimeMillis()
        val record = DevNetworkRecord(
            id = seq.getAndIncrement(),
            startedAtMs = now,
            durationMs = durationMs,
            source = "webview",
            method = method,
            url = url,
            statusCode = statusCode,
            statusMessage = statusMessage,
            requestHeaders = emptyList(),
            requestBody = null,
            requestBodySize = 0L,
            responseHeaders = emptyList(),
            responseBody = detail,
            responseBodySize = detail?.toByteArray()?.size?.toLong() ?: 0L,
            mimeType = "text/html",
            error = error
        )
        appendRecord(record)
        logStore.append(
            level = if (error != null || statusCode >= 400) DevLogLevel.WARN else DevLogLevel.INFO,
            tag = "Net/WebView",
            message = "$method $statusCode $url ${error ?: detail.orEmpty()}".trim()
        )
    }

    fun appendRecord(record: DevNetworkRecord) {
        val snapshot: List<DevNetworkRecord>
        synchronized(lock) {
            if (buffer.size >= maxRecords) buffer.removeFirst()
            buffer.addLast(record)
            snapshot = buffer.toList()
        }
        _records.value = snapshot
    }

    fun clear() {
        synchronized(lock) { buffer.clear() }
        _records.value = emptyList()
    }

    private fun readRequestBody(body: okhttp3.RequestBody?): Pair<String?, Long> {
        if (body == null) return null to 0L
        return runCatching {
            val contentLength = body.contentLength()
            if (body.isOneShot() || body.isDuplex()) {
                return "<stream body>" to contentLength.coerceAtLeast(0L)
            }
            val buffer = Buffer()
            body.writeTo(buffer)
            val total = buffer.size
            val charset = body.contentType()?.charset(Charsets.UTF_8) ?: Charsets.UTF_8
            val text = if (total > maxBodyBytes) {
                buffer.readString(maxBodyBytes, charset) + "\n...[truncated, total=${total}B]"
            } else {
                buffer.readString(charset)
            }
            text to total
        }.getOrElse { "<unreadable body: ${it.message}>" to 0L }
    }

    private fun peekResponseBody(response: Response): Pair<String?, Long> {
        val body = response.body ?: return null to 0L
        val mediaType = body.contentType()
        if (!isTextLike(mediaType)) {
            val len = body.contentLength().coerceAtLeast(0L)
            return "<binary ${mediaType ?: "unknown"}, ${len}B>" to len
        }
        return runCatching {
            val peeked = response.peekBody(maxBodyBytes + 1)
            val bytes = peeked.bytes()
            val charset = mediaType?.charset(Charsets.UTF_8) ?: Charsets.UTF_8
            val truncated = bytes.size > maxBodyBytes
            val slice = if (truncated) bytes.copyOf(maxBodyBytes.toInt()) else bytes
            val text = String(slice, charset) + if (truncated) "\n...[truncated at ${maxBodyBytes}B]" else ""
            text to bytes.size.toLong()
        }.getOrElse { "<unreadable response: ${it.message}>" to 0L }
    }

    private fun isTextLike(mediaType: MediaType?): Boolean {
        if (mediaType == null) return true
        val type = mediaType.type.lowercase()
        val sub = mediaType.subtype.lowercase()
        if (type == "text") return true
        return sub.contains("json") || sub.contains("xml") || sub.contains("html") ||
            sub.contains("javascript") || sub.contains("x-www-form-urlencoded")
    }
}
