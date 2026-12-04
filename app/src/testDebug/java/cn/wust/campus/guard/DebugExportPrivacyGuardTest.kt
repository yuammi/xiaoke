package cn.wust.campus.guard

import cn.wust.campus.devtools.DebugLogStore
import cn.wust.campus.devtools.DebugNetworkRecorder
import cn.wust.campus.devtools.DevLogLevel
import cn.wust.campus.devtools.DevTools
import cn.wust.campus.devtools.HarExporter
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DebugExportPrivacyGuardTest {

    @Test
    fun debugBuild_enablesDevToolsAndOkHttpInterceptor() {
        assertTrue(DevTools.isEnabled)
        assertNotNull(DevTools.createOkHttpInterceptor())
    }

    @Test
    fun networkRecorderAndHarExporter_captureOkHttpTraffic_andRedactSensitiveByDefault() {
        val logStore = DebugLogStore(maxEntries = 100)
        val recorder = DebugNetworkRecorder(logStore = logStore, maxRecords = 50)
        val server = MockWebServer()
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .addHeader("Content-Type", "text/html; charset=utf-8")
                .addHeader("Set-Cookie", "JSESSIONID=SYNTHETIC_SECRET_SESSION_999; Path=/")
                .setBody("<html><body>OK token=SYNTHETIC_RES_TOKEN</body></html>")
        )
        server.start()
        try {
            val client = OkHttpClient.Builder()
                .addInterceptor(recorder.createOkHttpInterceptor())
                .build()

            val form = FormBody.Builder()
                .add("username", "202400000001")
                .add("password", "SYNTHETIC_PASS_123")
                .build()
            val req = Request.Builder()
                .url(server.url("/jsxsd/sso.jsp?ticket=ST-SYNTHETIC-TICKET-42&view=1"))
                .header("Cookie", "JSESSIONID=SYNTHETIC_REQ_COOKIE_777")
                .header("Authorization", "Bearer SYNTHETIC_BEARER_888")
                .post(form)
                .build()

            client.newCall(req).execute().use { res ->
                assertEquals(200, res.code)
                assertTrue(res.body?.string().orEmpty().contains("OK"))
            }

            recorder.recordWebViewEvent(
                method = "NAVIGATE",
                url = "https://bkjx.wust.edu.cn/jsxsd/sso.jsp?ticket=ST-WEBVIEW-999",
                statusCode = 200,
                statusMessage = "FINISHED",
                durationMs = 120L,
                detail = "loaded",
                error = null
            )

            val captured = recorder.records.value
            assertEquals(2, captured.size)
            assertEquals("okhttp", captured[0].source)
            assertEquals("webview", captured[1].source)
            assertTrue(logStore.logs.value.isNotEmpty())

            // Default redacted HAR 1.2 export
            val redactedHar = HarExporter.buildHarJson(captured, redactSensitive = true, creatorVersion = "0.3.0")
            val harObj = Json.parseToJsonElement(redactedHar).jsonObject
            val logObj = harObj["log"]!!.jsonObject
            assertEquals("1.2", logObj["version"]!!.jsonPrimitive.content)
            assertEquals(2, logObj["entries"]!!.jsonArray.size)

            assertFalse(redactedHar.contains("SYNTHETIC_REQ_COOKIE_777"))
            assertFalse(redactedHar.contains("SYNTHETIC_SECRET_SESSION_999"))
            assertFalse(redactedHar.contains("SYNTHETIC_BEARER_888"))
            assertFalse(redactedHar.contains("SYNTHETIC_PASS_123"))
            assertFalse(redactedHar.contains("ST-SYNTHETIC-TICKET-42"))
            assertFalse(redactedHar.contains("ST-WEBVIEW-999"))
            assertFalse(redactedHar.contains("SYNTHETIC_RES_TOKEN"))
            assertTrue(redactedHar.contains("[REDACTED]"))

            // Full unredacted HAR export when user explicitly turns off redaction
            val fullHar = HarExporter.buildHarJson(captured, redactSensitive = false, creatorVersion = "0.3.0")
            assertTrue(fullHar.contains("SYNTHETIC_REQ_COOKIE_777"))
            assertTrue(fullHar.contains("SYNTHETIC_SECRET_SESSION_999"))
            assertTrue(fullHar.contains("ST-SYNTHETIC-TICKET-42"))

            // JSON network export
            val redactedJson = HarExporter.buildNetworkRecordsJson(captured, redactSensitive = true)
            assertFalse(redactedJson.contains("SYNTHETIC_REQ_COOKIE_777"))
            assertTrue(redactedJson.contains("[REDACTED]"))
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun debugLogStore_respectsRingBufferCapacity() {
        val store = DebugLogStore(maxEntries = 3)
        repeat(5) { idx ->
            store.append(DevLogLevel.INFO, "TestTag", "msg-$idx")
        }
        val entries = store.logs.value
        assertEquals(3, entries.size)
        assertEquals("msg-2", entries.first().message)
        assertEquals("msg-4", entries.last().message)
    }
}
