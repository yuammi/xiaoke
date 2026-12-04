package cn.wust.campus.ui.components

import android.annotation.SuppressLint
import android.graphics.Bitmap
import android.graphics.Color as AndroidColor
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.view.ViewGroup
import android.webkit.ConsoleMessage
import android.webkit.CookieManager
import android.webkit.JavascriptInterface
import android.webkit.WebChromeClient
import android.webkit.WebResourceError
import android.webkit.WebResourceRequest
import android.webkit.WebResourceResponse
import android.webkit.WebSettings
import android.webkit.WebView
import android.webkit.WebViewClient
import android.widget.FrameLayout
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import cn.wust.campus.devtools.DevTools
import org.json.JSONObject
import java.net.URI
import java.util.concurrent.atomic.AtomicBoolean

data class WebLoginTarget(
    val platformId: String,
    val title: String,
    val startUrl: String,
    val cookieDomain: String,
    val cookieDomains: List<String> = listOf(cookieDomain),
    val successUrlHints: List<String>,
    val blockedLoginHints: List<String> = emptyList(),
    val requiredCookieKeys: List<String> = emptyList(),
    val autoCaptureOnCookieOnly: Boolean = false,
    val preferDesktopUa: Boolean = false,
    val prefetchUrls: Map<String, String> = emptyMap(),
    val extraCookieBuckets: Map<String, List<String>> = emptyMap(),
    val hintText: String
)

/**
 * 纯 Kotlin 可单测的网页登录成功判定与多域 Cookie 合并工具：
 * - 严格剥离 ?query 和 #fragment 后匹配 host + path，避免查询串中的跳转目标误触发自动捕获；
 * - 命中 blockedLoginHints（登录页域名/路径）时绝不自动捕获；
 * - 支持校验目标站点必填会话 Cookie。
 */
object WebLoginMatcher {
    const val MOBILE_CHROME_UA =
        "Mozilla/5.0 (Linux; Android 15; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.6778.200 Mobile Safari/537.36"
    const val DESKTOP_CHROME_UA =
        "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"

    fun extractHostAndPath(url: String): String {
        if (url.isBlank()) return ""
        return runCatching {
            val uri = URI(url)
            val host = uri.host.orEmpty().lowercase()
            val path = uri.rawPath.orEmpty().lowercase()
            if (host.isNotBlank()) "$host$path" else fallbackStripQuery(url)
        }.getOrElse { fallbackStripQuery(url) }
    }

    private fun fallbackStripQuery(url: String): String =
        url.substringAfter("://", url)
            .substringBefore("?")
            .substringBefore("#")
            .lowercase()

    fun isBlockedLoginPage(url: String, blockedHints: List<String>): Boolean {
        val hp = extractHostAndPath(url)
        if (hp.isBlank()) return false
        return blockedHints.any { hint -> hp.contains(hint.lowercase()) }
    }

    fun matchesSuccessUrl(
        url: String,
        successHints: List<String>,
        blockedHints: List<String>
    ): Boolean {
        val hp = extractHostAndPath(url)
        if (hp.isBlank()) return false
        if (isBlockedLoginPage(url, blockedHints)) return false
        return successHints.any { hint -> hp.contains(hint.lowercase()) }
    }

    fun mergeCookies(rawCookieHeaders: List<String?>): String {
        val merged = LinkedHashMap<String, String>()
        for (raw in rawCookieHeaders) {
            if (raw.isNullOrBlank()) continue
            raw.split(";").forEach { part ->
                val trimmed = part.trim()
                val eq = trimmed.indexOf('=')
                if (eq > 0) {
                    val key = trimmed.substring(0, eq).trim()
                    val value = trimmed.substring(eq + 1).trim()
                    if (key.isNotBlank() && value.isNotBlank()) {
                        merged[key] = value
                    }
                }
            }
        }
        return merged.entries.joinToString("; ") { "${it.key}=${it.value}" }
    }

    fun extractCookieKeys(cookieHeader: String): List<String> {
        if (cookieHeader.isBlank()) return emptyList()
        return cookieHeader.split(";")
            .mapNotNull { part ->
                val eq = part.indexOf('=')
                if (eq > 0) {
                    val k = part.substring(0, eq).trim()
                    val v = part.substring(eq + 1).trim()
                    if (k.isNotBlank() && v.isNotBlank()) k else null
                } else null
            }
            .distinct()
    }

    fun hasRequiredCookies(cookieHeader: String, requiredAnyKeys: List<String>): Boolean {
        if (cookieHeader.isBlank()) return false
        if (requiredAnyKeys.isEmpty()) return true
        val presentKeys = extractCookieKeys(cookieHeader)
        return requiredAnyKeys.any { req -> presentKeys.any { it.equals(req, ignoreCase = true) } }
    }
}

internal class WebPrefetchBridge(
    private val onResult: (String) -> Unit
) {
    @JavascriptInterface
    fun onPrefetchDone(payloadJson: String) {
        onResult(payloadJson)
    }
}

/**
 * 主 Activity 窗口内全屏网页登录容器（不使用独立 Dialog 窗口，彻底规避 ColorOS / Android 16 下 WebView 空白与安全区错位）：
 * - 外层 Box/AndroidView 强制 clipToBounds() + 裁剪 FrameLayout + WebView.clipToOutline=true（规避 Compose Issue #242463987/#314821744）；
 * - 显式设置 LayoutParams(MATCH_PARENT, MATCH_PARENT)，防止 html,body{height:100%} 页面折叠为 0px；
 * - 登录成功后若配置了 prefetchUrls（如武科大教务课表），直接在同源 Chromium WebView 内完成只读预拉取并显示导入提示，避免闪退无反馈或 WAF/HTTP2 超时。
 */
@SuppressLint("SetJavaScriptEnabled", "AddJavascriptInterface")
@Composable
fun WebLoginDialog(
    target: WebLoginTarget,
    onDismiss: () -> Unit,
    onCookieCaptured: (cookie: String, prefetchedHtml: Map<String, String>, extraCookies: Map<String, String>) -> Unit
) {
    val mainHandler = remember { Handler(Looper.getMainLooper()) }
    var progress by remember { mutableFloatStateOf(0f) }
    var currentUrl by remember(target.startUrl) { mutableStateOf(target.startUrl) }
    var desktopMode by remember(target.platformId) { mutableStateOf(target.preferDesktopUa) }
    var captured by remember(target.platformId) { mutableStateOf(false) }
    var isPrefetching by remember(target.platformId) { mutableStateOf(false) }
    var canGoBack by remember { mutableStateOf(false) }
    var statusNotice by remember { mutableStateOf<String?>(null) }
    var webViewRef by remember { mutableStateOf<WebView?>(null) }

    val captureDelivered = remember(target.platformId) { AtomicBoolean(false) }
    var pendingCookie by remember(target.platformId) { mutableStateOf("") }
    var timeoutRunnable by remember(target.platformId) { mutableStateOf<Runnable?>(null) }

    fun collectExtraCookies(): Map<String, String> {
        if (target.extraCookieBuckets.isEmpty()) return emptyMap()
        val cm = CookieManager.getInstance()
        cm.flush()
        val out = LinkedHashMap<String, String>()
        for ((bucketKey, domains) in target.extraCookieBuckets) {
            val merged = WebLoginMatcher.mergeCookies(domains.map { cm.getCookie(it) })
            if (merged.isNotBlank()) out[bucketKey] = merged
        }
        return out
    }

    fun deliverCapturedResult(cookie: String, prefetched: Map<String, String>) {
        if (!captureDelivered.compareAndSet(false, true)) return
        timeoutRunnable?.let { mainHandler.removeCallbacks(it) }
        timeoutRunnable = null
        val extras = collectExtraCookies()
        mainHandler.post {
            isPrefetching = false
            onCookieCaptured(cookie, prefetched, extras)
        }
    }

    DisposableEffect(target.platformId) {
        onDispose {
            timeoutRunnable?.let { mainHandler.removeCallbacks(it) }
            timeoutRunnable = null
        }
    }

    fun handlePrefetchPayload(jsonText: String) {
        val parsed = LinkedHashMap<String, String>()
        runCatching {
            val obj = JSONObject(jsonText)
            val keys = obj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val v = obj.optString(k, "")
                if (v.isNotBlank()) parsed[k] = v
            }
        }
        val summary = parsed.entries.joinToString(", ") { "${it.key}=${it.value.length}B" }
        DevTools.recordWebViewEvent(
            method = "PREFETCH",
            url = currentUrl,
            statusCode = 200,
            statusMessage = if (parsed.isNotEmpty()) "OK" else "EMPTY",
            detail = "In-WebView prefetch for ${target.platformId}: ${summary.ifBlank { "none" }}"
        )
        deliverCapturedResult(pendingCookie, parsed)
    }

    fun collectTargetCookies(): String {
        val cm = CookieManager.getInstance()
        cm.flush()
        val domains = target.cookieDomains.ifEmpty { listOf(target.cookieDomain) }
        return WebLoginMatcher.mergeCookies(domains.map { cm.getCookie(it) })
    }

    fun startInWebViewPrefetch(mergedCookie: String) {
        val wv = webViewRef
        if (wv == null || target.prefetchUrls.isEmpty()) {
            deliverCapturedResult(mergedCookie, emptyMap())
            return
        }
        pendingCookie = mergedCookie
        isPrefetching = true
        statusNotice = null

        val fallback = Runnable {
            DevTools.recordWebViewEvent(
                method = "PREFETCH",
                url = currentUrl,
                statusCode = 0,
                statusMessage = "TIMEOUT_FALLBACK",
                detail = "In-WebView prefetch timed out after 12s; falling back to OkHttp client"
            )
            deliverCapturedResult(mergedCookie, emptyMap())
        }
        timeoutRunnable = fallback
        mainHandler.postDelayed(fallback, 12_000L)

        val urlsJson = JSONObject(target.prefetchUrls).toString()
        val script = """
            (async function() {
              var urls = $urlsJson;
              var out = {};
              for (var k in urls) {
                try {
                  var resp = await fetch(urls[k], { credentials: 'include' });
                  if (resp && resp.ok) {
                    out[k] = await resp.text();
                  }
                } catch (e) {}
              }
              if (window.$PREFETCH_BRIDGE_NAME) {
                window.$PREFETCH_BRIDGE_NAME.onPrefetchDone(JSON.stringify(out));
              }
            })();
        """.trimIndent()
        wv.evaluateJavascript(script, null)
    }

    fun tryCaptureCookie(manualTrigger: Boolean) {
        if (captured) return
        val onBlockedPage = WebLoginMatcher.isBlockedLoginPage(currentUrl, target.blockedLoginHints)
        val urlMatched = WebLoginMatcher.matchesSuccessUrl(
            url = currentUrl,
            successHints = target.successUrlHints,
            blockedHints = target.blockedLoginHints
        )
        val mergedCookie = collectTargetCookies()
        val cookieKeys = WebLoginMatcher.extractCookieKeys(mergedCookie)
        val cookiesValid = WebLoginMatcher.hasRequiredCookies(mergedCookie, target.requiredCookieKeys)

        val shouldCapture = if (manualTrigger) {
            !onBlockedPage && cookiesValid
        } else {
            val spaCookieSatisfied = target.autoCaptureOnCookieOnly &&
                target.requiredCookieKeys.isNotEmpty() &&
                !onBlockedPage &&
                cookiesValid
            (urlMatched && cookiesValid) || spaCookieSatisfied
        }

        if (shouldCapture) {
            captured = true
            statusNotice = null
            DevTools.recordWebViewEvent(
                method = "COOKIE_CAPTURE",
                url = currentUrl,
                statusCode = 200,
                statusMessage = "CAPTURED",
                detail = "Captured session cookie for ${target.platformId} (length=${mergedCookie.length}, keys=$cookieKeys, manual=$manualTrigger)"
            )
            if (target.prefetchUrls.isNotEmpty()) {
                startInWebViewPrefetch(mergedCookie)
            } else {
                deliverCapturedResult(mergedCookie, emptyMap())
            }
        } else if (manualTrigger) {
            statusNotice = when {
                onBlockedPage -> "请先完成登录，再点「完成」"
                !cookiesValid -> "还没检测到登录成功，请稍后再试"
                else -> "还没检测到登录状态"
            }
        }
    }

    fun applyUaAndReload(useDesktop: Boolean) {
        desktopMode = useDesktop
        webViewRef?.let { wv ->
            wv.settings.userAgentString = if (useDesktop) {
                WebLoginMatcher.DESKTOP_CHROME_UA
            } else {
                WebLoginMatcher.MOBILE_CHROME_UA
            }
            wv.settings.useWideViewPort = true
            wv.settings.loadWithOverviewMode = true
            wv.setInitialScale(if (useDesktop) 1 else 0)
            if (WebLoginMatcher.isBlockedLoginPage(currentUrl, target.blockedLoginHints)) {
                wv.loadUrl(target.startUrl)
            } else {
                wv.reload()
            }
        }
    }

    BackHandler {
        if (isPrefetching) return@BackHandler
        val wv = webViewRef
        if (wv != null && wv.canGoBack()) {
            wv.goBack()
        } else {
            onDismiss()
        }
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.surface
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
        ) {
            // 单行紧凑顶栏，无底部遮挡条
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(54.dp)
                    .padding(horizontal = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                IconButton(
                    onClick = {
                        val wv = webViewRef
                        if (wv != null && wv.canGoBack() && !isPrefetching) wv.goBack() else onDismiss()
                    },
                    modifier = Modifier.size(38.dp)
                ) {
                    Icon(
                        imageVector = if (canGoBack && !isPrefetching) Icons.AutoMirrored.Filled.ArrowBack else Icons.Default.Close,
                        contentDescription = if (canGoBack && !isPrefetching) "网页返回" else "关闭"
                    )
                }
                if (canGoBack && !isPrefetching) {
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.size(34.dp)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "关闭登录", modifier = Modifier.size(20.dp))
                    }
                }

                Column(
                    modifier = Modifier
                        .weight(1f)
                        .padding(horizontal = 4.dp)
                ) {
                    Text(
                        text = target.title,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = runCatching { Uri.parse(currentUrl).host.orEmpty() }.getOrDefault(""),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier.clickable(enabled = !isPrefetching) { applyUaAndReload(!desktopMode) }
                ) {
                    Text(
                        text = if (desktopMode) "电脑版" else "手机版",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        softWrap = false,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
                    )
                }

                IconButton(
                    onClick = { webViewRef?.reload() },
                    enabled = !isPrefetching,
                    modifier = Modifier.size(36.dp)
                ) {
                    Icon(Icons.Default.Refresh, contentDescription = "刷新", modifier = Modifier.size(19.dp))
                }

                FilledTonalButton(
                    onClick = { tryCaptureCookie(manualTrigger = true) },
                    enabled = !isPrefetching,
                    shape = RoundedCornerShape(12.dp),
                    contentPadding = PaddingValues(horizontal = 12.dp, vertical = 0.dp),
                    modifier = Modifier.height(34.dp)
                ) {
                    Text(
                        if (isPrefetching) "导入中" else "完成",
                        style = MaterialTheme.typography.labelMedium,
                        maxLines = 1,
                        softWrap = false
                    )
                }
            }

            if (isPrefetching) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Surface(
                    color = MaterialTheme.colorScheme.primaryContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = "正在导入课表...",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            } else if (progress in 0.01f..0.99f) {
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier.fillMaxWidth()
                )
            } else {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
            }

            statusNotice?.let { notice ->
                Surface(
                    color = MaterialTheme.colorScheme.errorContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { statusNotice = null }
                ) {
                    Text(
                        text = notice,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onErrorContainer,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                    )
                }
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clipToBounds()
            ) {
                AndroidView(
                    modifier = Modifier
                        .fillMaxSize()
                        .clipToBounds(),
                    factory = { ctx ->
                        FrameLayout(ctx).apply {
                            layoutParams = ViewGroup.LayoutParams(
                                ViewGroup.LayoutParams.MATCH_PARENT,
                                ViewGroup.LayoutParams.MATCH_PARENT
                            )
                            clipChildren = true
                            clipToPadding = true
                            clipToOutline = true
                            setBackgroundColor(AndroidColor.WHITE)

                            val wv = WebView(ctx).apply {
                                layoutParams = FrameLayout.LayoutParams(
                                    ViewGroup.LayoutParams.MATCH_PARENT,
                                    ViewGroup.LayoutParams.MATCH_PARENT
                                )
                                clipToOutline = true
                                setBackgroundColor(AndroidColor.WHITE)
                                webViewRef = this

                                if (target.prefetchUrls.isNotEmpty()) {
                                    val bridge = WebPrefetchBridge(::handlePrefetchPayload)
                                    addJavascriptInterface(bridge, PREFETCH_BRIDGE_NAME)
                                }

                                settings.javaScriptEnabled = true
                                settings.domStorageEnabled = true
                                settings.userAgentString = if (desktopMode) {
                                    WebLoginMatcher.DESKTOP_CHROME_UA
                                } else {
                                    WebLoginMatcher.MOBILE_CHROME_UA
                                }
                                settings.useWideViewPort = true
                                settings.loadWithOverviewMode = true
                                settings.setSupportZoom(true)
                                settings.builtInZoomControls = true
                                settings.displayZoomControls = false
                                settings.layoutAlgorithm = WebSettings.LayoutAlgorithm.TEXT_AUTOSIZING
                                settings.textZoom = 100
                                settings.javaScriptCanOpenWindowsAutomatically = true
                                settings.setSupportMultipleWindows(false)
                                settings.mixedContentMode = WebSettings.MIXED_CONTENT_COMPATIBILITY_MODE
                                if (desktopMode) {
                                    setInitialScale(1)
                                }

                                CookieManager.getInstance().setAcceptCookie(true)
                                CookieManager.getInstance().setAcceptThirdPartyCookies(this, true)

                                webChromeClient = object : WebChromeClient() {
                                    override fun onProgressChanged(view: WebView?, newProgress: Int) {
                                        progress = newProgress / 100f
                                    }

                                    override fun onConsoleMessage(consoleMessage: ConsoleMessage?): Boolean {
                                        consoleMessage?.let {
                                            DevTools.recordWebViewEvent(
                                                method = "CONSOLE",
                                                url = currentUrl,
                                                statusCode = 200,
                                                statusMessage = it.messageLevel().name,
                                                detail = "${it.message()} (${it.sourceId()}:${it.lineNumber()})"
                                            )
                                        }
                                        return super.onConsoleMessage(consoleMessage)
                                    }
                                }

                                webViewClient = object : WebViewClient() {
                                    private var pageStartMs = 0L

                                    override fun shouldOverrideUrlLoading(
                                        view: WebView?,
                                        request: WebResourceRequest?
                                    ): Boolean {
                                        val url = request?.url?.toString().orEmpty()
                                        if (url.isBlank()) return false
                                        if (url.startsWith("http://") || url.startsWith("https://")) {
                                            if (url.contains("wpa.qq.com", ignoreCase = true)) return true
                                            return false
                                        }
                                        return true
                                    }

                                    override fun onPageStarted(view: WebView?, url: String?, favicon: Bitmap?) {
                                        pageStartMs = System.currentTimeMillis()
                                        statusNotice = null
                                        if (url != null) {
                                            currentUrl = url
                                            canGoBack = view?.canGoBack() == true
                                            DevTools.recordWebViewEvent(
                                                method = "NAVIGATE",
                                                url = url,
                                                statusCode = 0,
                                                statusMessage = "STARTED"
                                            )
                                        }
                                    }

                                    override fun onLoadResource(view: WebView?, url: String?) {
                                        super.onLoadResource(view, url)
                                        if (!captured && target.autoCaptureOnCookieOnly) {
                                            tryCaptureCookie(manualTrigger = false)
                                        }
                                    }

                                    override fun onPageFinished(view: WebView?, url: String?) {
                                        val elapsed = (System.currentTimeMillis() - pageStartMs).coerceAtLeast(0L)
                                        canGoBack = view?.canGoBack() == true
                                        if (url != null) {
                                            currentUrl = url
                                            if (desktopMode) {
                                                view?.evaluateJavascript(
                                                    """
                                                    (function(){
                                                      var m=document.querySelector('meta[name="viewport"]');
                                                      if(m && /device-width/i.test(m.content||'')){
                                                        m.setAttribute('content','width=1120, user-scalable=yes');
                                                      }
                                                    })();
                                                    """.trimIndent(),
                                                    null
                                                )
                                            }
                                            DevTools.recordWebViewEvent(
                                                method = "GET",
                                                url = url,
                                                statusCode = 200,
                                                statusMessage = "FINISHED",
                                                durationMs = elapsed
                                            )
                                            if (DevTools.isEnabled) {
                                                view?.evaluateJavascript(
                                                    "(function(){var t=(document.body&&document.body.innerText)?document.body.innerText.trim().length:0;return window.innerWidth+'x'+window.innerHeight+' scrollH='+(document.body?document.body.scrollHeight:0)+' textLen='+t+' title='+document.title;})()"
                                                ) { metrics ->
                                                    DevTools.recordWebViewEvent(
                                                        method = "VIEWPORT",
                                                        url = url,
                                                        statusCode = 200,
                                                        statusMessage = "METRICS",
                                                        detail = metrics
                                                    )
                                                }
                                            }
                                            tryCaptureCookie(manualTrigger = false)
                                        }
                                    }

                                    override fun onReceivedHttpError(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                        errorResponse: WebResourceResponse?
                                    ) {
                                        DevTools.recordWebViewEvent(
                                            method = request?.method ?: "GET",
                                            url = request?.url?.toString().orEmpty(),
                                            statusCode = errorResponse?.statusCode ?: 500,
                                            statusMessage = errorResponse?.reasonPhrase ?: "HTTP_ERROR",
                                            error = "WebView HTTP ${errorResponse?.statusCode}"
                                        )
                                    }

                                    override fun onReceivedError(
                                        view: WebView?,
                                        request: WebResourceRequest?,
                                        error: WebResourceError?
                                    ) {
                                        DevTools.recordWebViewEvent(
                                            method = request?.method ?: "GET",
                                            url = request?.url?.toString().orEmpty(),
                                            statusCode = 0,
                                            statusMessage = "WEBVIEW_ERROR",
                                            error = error?.description?.toString()
                                        )
                                    }
                                }
                                loadUrl(target.startUrl)
                            }
                            addView(wv)
                        }
                    },
                    onRelease = { container ->
                        for (i in 0 until container.childCount) {
                            val child = container.getChildAt(i)
                            if (child is WebView) {
                                child.removeJavascriptInterface(PREFETCH_BRIDGE_NAME)
                                child.stopLoading()
                                child.destroy()
                            }
                        }
                        container.removeAllViews()
                        webViewRef = null
                    }
                )
            }
        }
    }
}

private const val PREFETCH_BRIDGE_NAME = "WustPrefetchBridge"
