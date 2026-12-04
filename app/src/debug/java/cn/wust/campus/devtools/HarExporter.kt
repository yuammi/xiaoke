package cn.wust.campus.devtools

import android.content.Context
import android.os.Build
import cn.wust.campus.BuildConfig
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import java.io.File
import java.io.FileOutputStream
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

object HarExporter {
    private val prettyJson = Json { prettyPrint = true }

    private val sensitiveHeaderNames = setOf(
        "cookie",
        "set-cookie",
        "authorization",
        "proxy-authorization",
        "x-auth-token",
        "x-csrf-token"
    )

    private val sensitiveBodyRegex = Regex(
        pattern = """(?i)((?:password|passwd|pwd|token|cookie|sessionid|jsessionid|ticket|secret)\s*[=:]\s*"?)([^&"\s,}\]]+)"""
    )

    fun redactBody(body: String?): String? {
        if (body == null) return null
        return sensitiveBodyRegex.replace(body) { m -> "${m.groupValues[1]}[REDACTED]" }
    }

    fun redactHeaders(headers: List<DevHeader>): List<DevHeader> = headers.map { h ->
        if (h.name.lowercase(Locale.US) in sensitiveHeaderNames) {
            h.copy(value = "[REDACTED]")
        } else {
            h
        }
    }

    fun buildHarJson(
        records: List<DevNetworkRecord>,
        redactSensitive: Boolean = true,
        creatorVersion: String = BuildConfig.VERSION_NAME
    ): String {
        val har = buildJsonObject {
            put("log", buildJsonObject {
                put("version", "1.2")
                put("creator", buildJsonObject {
                    put("name", "WustCampus Debug DevTools")
                    put("version", creatorVersion)
                })
                put("entries", buildJsonArray {
                    for (rec in records) {
                        add(recordToHarEntry(rec, redactSensitive))
                    }
                })
            })
        }
        return prettyJson.encodeToString(JsonObject.serializer(), har)
    }

    fun buildNetworkRecordsJson(
        records: List<DevNetworkRecord>,
        redactSensitive: Boolean = true
    ): String {
        val arr = buildJsonArray {
            for (rec in records) {
                val reqHeaders = if (redactSensitive) redactHeaders(rec.requestHeaders) else rec.requestHeaders
                val resHeaders = if (redactSensitive) redactHeaders(rec.responseHeaders) else rec.responseHeaders
                val reqBody = if (redactSensitive) redactBody(rec.requestBody) else rec.requestBody
                val resBody = if (redactSensitive) redactBody(rec.responseBody) else rec.responseBody
                add(buildJsonObject {
                    put("id", rec.id)
                    put("startedAt", isoUtc(rec.startedAtMs))
                    put("durationMs", rec.durationMs)
                    put("source", rec.source)
                    put("method", rec.method)
                    put("url", if (redactSensitive) redactUrlQuery(rec.url) else rec.url)
                    put("statusCode", rec.statusCode)
                    put("statusMessage", rec.statusMessage)
                    put("mimeType", rec.mimeType)
                    put("requestHeaders", headersJson(reqHeaders))
                    put("requestBody", reqBody ?: "")
                    put("responseHeaders", headersJson(resHeaders))
                    put("responseBody", resBody ?: "")
                    if (rec.error != null) put("error", rec.error)
                })
            }
        }
        return prettyJson.encodeToString(JsonArray.serializer(), arr)
    }

    fun writeZipBundle(
        context: Context,
        logsText: String,
        records: List<DevNetworkRecord>,
        redactSensitive: Boolean
    ): File {
        val dir = File(context.cacheDir, "debug_exports").apply { mkdirs() }
        val stamp = SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date())
        val suffix = if (redactSensitive) "redacted" else "full"
        val outFile = File(dir, "xiaoke-debug-$stamp-$suffix.zip")
        val envJson = prettyJson.encodeToString(
            JsonObject.serializer(),
            buildJsonObject {
                put("applicationId", BuildConfig.APPLICATION_ID)
                put("versionName", BuildConfig.VERSION_NAME)
                put("versionCode", BuildConfig.VERSION_CODE)
                put("buildType", BuildConfig.BUILD_TYPE)
                put("manufacturer", Build.MANUFACTURER)
                put("model", Build.MODEL)
                put("androidRelease", Build.VERSION.RELEASE)
                put("sdkInt", Build.VERSION.SDK_INT)
                put("redacted", redactSensitive)
                put("exportedAt", isoUtc(System.currentTimeMillis()))
            }
        )
        val harJson = buildHarJson(records, redactSensitive)
        ZipOutputStream(FileOutputStream(outFile)).use { zip ->
            zip.putNextEntry(ZipEntry("app_logs.txt"))
            zip.write(logsText.toByteArray(Charsets.UTF_8))
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("network_capture.har"))
            zip.write(harJson.toByteArray(Charsets.UTF_8))
            zip.closeEntry()

            zip.putNextEntry(ZipEntry("device_env.json"))
            zip.write(envJson.toByteArray(Charsets.UTF_8))
            zip.closeEntry()
        }
        return outFile
    }

    private fun recordToHarEntry(rec: DevNetworkRecord, redactSensitive: Boolean): JsonObject {
        val reqHeaders = if (redactSensitive) redactHeaders(rec.requestHeaders) else rec.requestHeaders
        val resHeaders = if (redactSensitive) redactHeaders(rec.responseHeaders) else rec.responseHeaders
        val reqBody = if (redactSensitive) redactBody(rec.requestBody) else rec.requestBody
        val resBody = if (redactSensitive) redactBody(rec.responseBody) else rec.responseBody
        val safeUrl = if (redactSensitive) redactUrlQuery(rec.url) else rec.url

        return buildJsonObject {
            put("startedDateTime", isoUtc(rec.startedAtMs))
            put("time", rec.durationMs)
            put("_source", rec.source)
            if (rec.error != null) put("_error", rec.error)
            put("request", buildJsonObject {
                put("method", rec.method)
                put("url", safeUrl)
                put("httpVersion", "HTTP/1.1")
                put("cookies", buildJsonArray {})
                put("headers", headersJson(reqHeaders))
                put("queryString", queryStringJson(safeUrl))
                put("headersSize", -1)
                put("bodySize", rec.requestBodySize)
                if (!reqBody.isNullOrEmpty()) {
                    put("postData", buildJsonObject {
                        put("mimeType", reqHeaders.firstOrNull { it.name.equals("Content-Type", true) }?.value ?: "text/plain")
                        put("text", reqBody)
                    })
                }
            })
            put("response", buildJsonObject {
                put("status", rec.statusCode)
                put("statusText", rec.statusMessage)
                put("httpVersion", "HTTP/1.1")
                put("cookies", buildJsonArray {})
                put("headers", headersJson(resHeaders))
                put("content", buildJsonObject {
                    put("size", rec.responseBodySize)
                    put("mimeType", rec.mimeType)
                    put("text", resBody ?: "")
                })
                put("redirectURL", resHeaders.firstOrNull { it.name.equals("Location", true) }?.value ?: "")
                put("headersSize", -1)
                put("bodySize", rec.responseBodySize)
            })
            put("cache", buildJsonObject {})
            put("timings", buildJsonObject {
                put("send", 0)
                put("wait", rec.durationMs)
                put("receive", 0)
            })
        }
    }

    private fun headersJson(headers: List<DevHeader>): JsonArray = buildJsonArray {
        for (h in headers) {
            add(buildJsonObject {
                put("name", h.name)
                put("value", h.value)
            })
        }
    }

    private fun queryStringJson(url: String): JsonArray = buildJsonArray {
        val rawQuery = runCatching { URI(url).rawQuery }.getOrNull().orEmpty()
        if (rawQuery.isBlank()) return@buildJsonArray
        rawQuery.split("&").forEach { pair ->
            if (pair.isBlank()) return@forEach
            val idx = pair.indexOf('=')
            val name = if (idx >= 0) pair.substring(0, idx) else pair
            val value = if (idx >= 0) pair.substring(idx + 1) else ""
            add(buildJsonObject {
                put("name", name)
                put("value", value)
            })
        }
    }

    fun redactUrlQuery(url: String): String {
        val idx = url.indexOf('?')
        if (idx < 0) return url
        val base = url.substring(0, idx)
        val query = url.substring(idx + 1)
        val safeQuery = query.split("&").joinToString("&") { part ->
            val eq = part.indexOf('=')
            if (eq < 0) part else {
                val key = part.substring(0, eq)
                if (key.lowercase(Locale.US) in setOf("ticket", "token", "password", "pwd", "cookie", "sessionid")) {
                    "$key=[REDACTED]"
                } else {
                    part
                }
            }
        }
        return "$base?$safeQuery"
    }

    private fun isoUtc(ms: Long): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        return fmt.format(Date(ms))
    }
}
