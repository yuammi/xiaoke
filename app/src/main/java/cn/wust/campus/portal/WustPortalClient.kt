package cn.wust.campus.portal

import cn.wust.campus.devtools.DevLogLevel
import cn.wust.campus.devtools.DevTools
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import okhttp3.Dns
import okhttp3.FormBody
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.OkHttpClient
import okhttp3.Protocol
import okhttp3.Request
import java.io.IOException
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import java.net.URLEncoder
import java.util.concurrent.TimeUnit

data class WustFullSyncResult(
    val schedule: ParsedWustSchedule,
    val termWeekInfo: ParsedTermWeekInfo?,
    val grades: List<ParsedGrade>,
    val exams: List<ParsedExam>,
    val labCourses: List<ParsedLabCourse>,
    val gradesFetched: Boolean = grades.isNotEmpty(),
    val examsFetched: Boolean = exams.isNotEmpty(),
    val labsFetched: Boolean = labCourses.isNotEmpty(),
    val academicProgress: ParsedAcademicProgress? = null,
    val progressFetched: Boolean = academicProgress != null,
    val levelExams: List<ParsedLevelExam> = emptyList(),
    val levelExamsFetched: Boolean = levelExams.isNotEmpty(),
    val portalNotices: List<ParsedPortalNotice> = emptyList(),
    val noticesFetched: Boolean = portalNotices.isNotEmpty(),
    val studentProfile: ParsedStudentProfile? = null
)

class WustSessionExpiredException(message: String = "武科大教务登录已过期，请重新登录") : IOException(message)

class WustPortalClient(
    private val httpClient: OkHttpClient,
    private val baseUrl: String = BASE_URL,
    private val casBaseUrl: String = CAS_BASE_URL
) {
    /**
     * 武科大教务专用客户端：
     * 1. 强制 HTTP/1.1，避免部分校园网环境在 HTTP/2 下出现流超时挂起；
     * 2. IPv4 优先 DNS 解析：在双栈移动网络下优先选用 IPv4（纯 IPv6 环境保留兜底）以提升连接稳定性；
     *    确保校园网与移动数据双栈环境下稳定连接；
     * 3. 配置 25 秒硬 callTimeout，避免弱网或系统休眠下连接无限期挂起；
     * 4. 保留原有拦截器链，Debug 模式自动记录完整网络轨迹。
     */
    private val portalClient: OkHttpClient by lazy {
        httpClient.newBuilder()
            .protocols(listOf(Protocol.HTTP_1_1))
            .dns(PreferIpv4Dns)
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(20, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .callTimeout(25, TimeUnit.SECONDS)
            .build()
    }

    private val noRedirectClient: OkHttpClient by lazy {
        portalClient.newBuilder()
            .followRedirects(false)
            .followSslRedirects(false)
            .build()
    }

    /**
     * 在本机已保存官方统一认证会话的情况下，
     * 按标准 SSO 跳转流程向教务页面刷新会话 Cookie（仅使用用户本人授权会话）。
     * 严禁绕过验证码：若 CASTGC 已过期返回登录页，立即返回 null 由用户通过官方 WebView 重登。
     */
    suspend fun renewSessionViaCasSso(
        ssoCookie: String,
        serviceUrl: String = "${baseUrl.trimEnd('/')}/jsxsd/sso.jsp"
    ): String? = withContext(Dispatchers.IO) {
        if (ssoCookie.isBlank() || !ssoCookie.contains("CASTGC", ignoreCase = true)) {
            return@withContext null
        }
        val casRoot = casBaseUrl.trimEnd('/')
        val encodedService = URLEncoder.encode(serviceUrl, "UTF-8")
        var nextUrl = "$casRoot/authserver/login?service=$encodedService"
        val targetHost = serviceUrl.toHttpUrlOrNull()?.host ?: return@withContext null
        val casHost = casRoot.toHttpUrlOrNull()?.host ?: return@withContext null
        val jarByHost = linkedMapOf<String, LinkedHashMap<String, String>>()

        fun seedCookies(host: String, raw: String) {
            val map = jarByHost.getOrPut(host) { linkedMapOf() }
            raw.split(";").forEach { seg ->
                val idx = seg.indexOf('=')
                if (idx > 0) {
                    val k = seg.substring(0, idx).trim()
                    val v = seg.substring(idx + 1).trim()
                    if (k.isNotBlank()) map[k] = v
                }
            }
        }
        seedCookies(casHost, ssoCookie)

        repeat(6) {
            val parsed = nextUrl.toHttpUrlOrNull() ?: return@withContext null
            val hostCookie = jarByHost[parsed.host]?.entries?.joinToString("; ") { "${it.key}=${it.value}" }.orEmpty()
            val reqBuilder = Request.Builder()
                .url(parsed)
                .header("User-Agent", USER_AGENT)
                .header("Accept", ACCEPT_HTML)
                .header("Accept-Language", ACCEPT_LANGUAGE)
                .get()
            if (hostCookie.isNotBlank()) {
                reqBuilder.header("Cookie", hostCookie)
            }
            val redirectLocation: String? = runCatching {
                noRedirectClient.newCall(reqBuilder.build()).execute().use { res ->
                    res.headers("Set-Cookie").forEach { setCookie ->
                        val pair = setCookie.substringBefore(';').trim()
                        val eq = pair.indexOf('=')
                        if (eq > 0) {
                            val k = pair.substring(0, eq).trim()
                            val v = pair.substring(eq + 1).trim()
                            if (k.isNotBlank()) {
                                jarByHost.getOrPut(parsed.host) { linkedMapOf() }[k] = v
                            }
                        }
                    }
                    if (res.code in 300..399) {
                        val loc = res.header("Location")
                        loc?.let { parsed.resolve(it)?.toString() }
                    } else {
                        null
                    }
                }
            }.getOrElse { err ->
                DevTools.log(DevLogLevel.WARN, TAG, "CAS SSO renewal request failed: ${err.message}")
                return@withContext null
            }

            if (redirectLocation == null) {
                val targetJar = jarByHost[targetHost].orEmpty()
                if (targetJar.isNotEmpty() && parsed.host == targetHost) {
                    return@withContext targetJar.entries.joinToString("; ") { "${it.key}=${it.value}" }
                }
                return@withContext null
            }
            nextUrl = redirectLocation
        }
        val targetJar = jarByHost[targetHost].orEmpty()
        targetJar.takeIf { it.isNotEmpty() }?.entries?.joinToString("; ") { "${it.key}=${it.value}" }
    }

    suspend fun fetchAll(
        cookie: String,
        termOverride: String = "",
        timeModeId: String = DEFAULT_TIME_MODE_ID,
        includeExtra: Boolean = true,
        prefetchedMainNewHtml: String? = null,
        prefetchedScheduleHtml: String? = null,
        ssoCookie: String? = null,
        includeRetiredExtras: Boolean = true,
        onCookieRenewed: ((String) -> Unit)? = null
    ): WustFullSyncResult = withContext(Dispatchers.IO) {
        DevTools.log(
            DevLogLevel.INFO,
            TAG,
            "Starting WUST portal sync (term=$termOverride, includeExtra=$includeExtra, prefetchedMain=${!prefetchedMainNewHtml.isNullOrBlank()}, prefetchedSchedule=${!prefetchedScheduleHtml.isNullOrBlank()}, hasSso=${!ssoCookie.isNullOrBlank()})"
        )

        var activeCookie = cookie
        var renewedViaSso = false

        var mainNewHtml = prefetchedMainNewHtml
            ?.takeIf { it.isNotBlank() && !WustPortalParser.isLoginPageHtml(it) }
            ?: runCatching {
                getHtml(
                    url = "$baseUrl/jsxsd/framework/xsMain_new.jsp?t1=1",
                    cookie = activeCookie,
                    referer = "$baseUrl/jsxsd/framework/xsMain.jsp"
                )
            }.getOrNull()

        if (mainNewHtml != null && WustPortalParser.isLoginPageHtml(mainNewHtml) && !ssoCookie.isNullOrBlank()) {
            val renewed = renewSessionViaCasSso(ssoCookie)
            if (!renewed.isNullOrBlank()) {
                DevTools.log(DevLogLevel.INFO, TAG, "Silently renewed WUST session via CAS SSO")
                activeCookie = renewed
                renewedViaSso = true
                onCookieRenewed?.invoke(renewed)
                mainNewHtml = runCatching {
                    getHtml(
                        url = "$baseUrl/jsxsd/framework/xsMain_new.jsp?t1=1",
                        cookie = activeCookie,
                        referer = "$baseUrl/jsxsd/framework/xsMain.jsp"
                    )
                }.getOrNull()
            }
        }

        var scheduleHtml = resolveScheduleHtml(
            cookie = activeCookie,
            termOverride = termOverride,
            timeModeId = timeModeId,
            prefetchedScheduleHtml = prefetchedScheduleHtml
        )

        if ((WustPortalParser.isLoginPageHtml(scheduleHtml) || !WustPortalParser.hasScheduleTable(scheduleHtml)) &&
            !ssoCookie.isNullOrBlank() &&
            !renewedViaSso
        ) {
            val renewed = renewSessionViaCasSso(ssoCookie)
            if (!renewed.isNullOrBlank()) {
                DevTools.log(DevLogLevel.INFO, TAG, "Silently renewed WUST session via CAS SSO on schedule retry")
                activeCookie = renewed
                renewedViaSso = true
                onCookieRenewed?.invoke(renewed)
                scheduleHtml = resolveScheduleHtml(
                    cookie = activeCookie,
                    termOverride = termOverride,
                    timeModeId = timeModeId,
                    prefetchedScheduleHtml = null
                )
                if (mainNewHtml.isNullOrBlank() || WustPortalParser.isLoginPageHtml(mainNewHtml)) {
                    mainNewHtml = runCatching {
                        getHtml(
                            url = "$baseUrl/jsxsd/framework/xsMain_new.jsp?t1=1",
                            cookie = activeCookie,
                            referer = "$baseUrl/jsxsd/framework/xsMain.jsp"
                        )
                    }.getOrNull()
                }
            }
        }

        if (WustPortalParser.isLoginPageHtml(scheduleHtml) || !WustPortalParser.hasScheduleTable(scheduleHtml)) {
            throw WustSessionExpiredException("武科大教务登录已过期，本地课表已保留")
        }
        val schedule = WustPortalParser.parseSchedule(scheduleHtml)
        val activeTerm = termOverride.ifBlank { schedule.selectedTerm }
        val weekInfo = mainNewHtml
            ?.takeIf { !WustPortalParser.isLoginPageHtml(it) }
            ?.let { WustPortalParser.parseCurrentWeekInfo(it) }
        val studentProfile = WustPortalParser.parseStudentProfile(
            mainNewHtml = mainNewHtml,
            scheduleHtml = scheduleHtml
        )

        if (!includeExtra) {
            return@withContext WustFullSyncResult(
                schedule = schedule,
                termWeekInfo = weekInfo,
                grades = emptyList(),
                exams = emptyList(),
                labCourses = emptyList(),
                gradesFetched = false,
                examsFetched = false,
                labsFetched = false,
                academicProgress = null,
                progressFetched = false,
                levelExams = emptyList(),
                levelExamsFetched = false,
                portalNotices = emptyList(),
                noticesFetched = false,
                studentProfile = studentProfile
            )
        }

        coroutineScope {
            val gradesDeferred = async {
                runCatching {
                    val html = postForm(
                        url = "$baseUrl/jsxsd/kscj/cjcx_list",
                        cookie = activeCookie,
                        form = mapOf("kksj" to "", "kcxz" to "", "kcmc" to "", "xsfs" to "all"),
                        referer = "$baseUrl/jsxsd/kscj/cjcx_query"
                    )
                    if (WustPortalParser.isLoginPageHtml(html) || !WustPortalParser.hasDataListTable(html)) {
                        false to emptyList()
                    } else {
                        true to WustPortalParser.parseGrades(html)
                    }
                }.getOrElse {
                    DevTools.log(DevLogLevel.WARN, TAG, "Grades fetch failed: ${it.message}", it)
                    false to emptyList()
                }
            }

            val examsDeferred = async {
                runCatching {
                    val html = postForm(
                        url = "$baseUrl/jsxsd/xsks/xsksap_list",
                        cookie = activeCookie,
                        form = mapOf(
                            "xqlbmc" to "",
                            "sxxnxq" to "",
                            "dqxnxq" to "",
                            "ckbz" to "",
                            "xnxqid" to activeTerm,
                            "xqlb" to ""
                        ),
                        referer = "$baseUrl/jsxsd/xsks/xsksap_query"
                    )
                    if (WustPortalParser.isLoginPageHtml(html) || !WustPortalParser.hasDataListTable(html)) {
                        false to emptyList()
                    } else {
                        true to WustPortalParser.parseExams(html)
                    }
                }.getOrElse {
                    DevTools.log(DevLogLevel.WARN, TAG, "Exams fetch failed: ${it.message}", it)
                    false to emptyList()
                }
            }

            val labsDeferred = async {
                if (!includeRetiredExtras || activeTerm.isBlank()) {
                    false to emptyList()
                } else {
                    var bookedOk = false
                    val booked = runCatching {
                        val html = postForm(
                            url = "$baseUrl/jsxsd/syjx/findSyYyKc.do",
                            cookie = activeCookie,
                            form = mapOf("xnxq" to activeTerm),
                            referer = "$baseUrl/jsxsd/view/syjx/syyy_find.jsp"
                        )
                        if (WustPortalParser.isLoginPageHtml(html) || !WustPortalParser.hasLabCoursesTable(html)) {
                            emptyList()
                        } else {
                            bookedOk = true
                            WustPortalParser.parseLabCourses(html, "booked")
                        }
                    }.getOrElse {
                        DevTools.log(DevLogLevel.WARN, TAG, "Booked labs fetch failed: ${it.message}", it)
                        emptyList()
                    }
                    var openOk = false
                    val open = runCatching {
                        val html = postForm(
                            url = "$baseUrl/jsxsd/syjx/findSyKfYyKc.do",
                            cookie = activeCookie,
                            form = mapOf("xnxq" to activeTerm),
                            referer = "$baseUrl/jsxsd/view/syjx/kfsy_find.jsp"
                        )
                        if (WustPortalParser.isLoginPageHtml(html) || !WustPortalParser.hasLabCoursesTable(html)) {
                            emptyList()
                        } else {
                            openOk = true
                            WustPortalParser.parseLabCourses(html, "open")
                        }
                    }.getOrElse {
                        DevTools.log(DevLogLevel.WARN, TAG, "Open labs fetch failed: ${it.message}", it)
                        emptyList()
                    }
                    (bookedOk && openOk) to (booked + open)
                }
            }

            val progressDeferred = async {
                runCatching {
                    val html = getHtml(
                        url = "$baseUrl/jsxsd/xxwcqk/xxwcqk_idxOnzh.do",
                        cookie = activeCookie,
                        referer = "$baseUrl/jsxsd/framework/xsMain.jsp"
                    )
                    if (!WustPortalParser.hasAcademicProgressTables(html)) {
                        false to null
                    } else {
                        true to WustPortalParser.parseAcademicProgress(html)
                    }
                }.getOrElse {
                    DevTools.log(DevLogLevel.WARN, TAG, "Academic progress fetch failed: ${it.message}", it)
                    false to null
                }
            }

            val levelExamsDeferred = async {
                if (!includeRetiredExtras) {
                    false to emptyList()
                } else {
                    runCatching {
                        val html = getHtml(
                            url = "$baseUrl/jsxsd/kscj/djkscj_list",
                            cookie = activeCookie,
                            referer = "$baseUrl/jsxsd/framework/xsMain.jsp"
                        )
                        if (!WustPortalParser.hasLevelExamsTable(html)) {
                            false to emptyList()
                        } else {
                            true to WustPortalParser.parseLevelExams(html)
                        }
                    }.getOrElse {
                        DevTools.log(DevLogLevel.WARN, TAG, "Level exams fetch failed: ${it.message}", it)
                        false to emptyList()
                    }
                }
            }

            val noticesDeferred = async {
                var okAny = false
                val collected = mutableListOf<ParsedPortalNotice>()
                val endpoints = listOf(
                    "$baseUrl/jsxsd/framework/main_index_loadxyxxgg.jsp" to "学业消息",
                    "$baseUrl/jsxsd/framework/main_index_loadtzgg.jsp" to "教务通知"
                )
                for ((url, cat) in endpoints) {
                    runCatching {
                        val html = getHtml(
                            url = url,
                            cookie = activeCookie,
                            referer = "$baseUrl/jsxsd/framework/xsMain_new.jsp?t1=1"
                        )
                        if (!WustPortalParser.isLoginPageHtml(html) && html.contains("list_tz")) {
                            okAny = true
                            collected += WustPortalParser.parsePortalNotices(html, category = cat)
                        }
                    }.onFailure { err ->
                        DevTools.log(DevLogLevel.WARN, TAG, "Notice fetch ($cat) failed: ${err.message}")
                    }
                }
                okAny to collected.distinctBy { it.id }
            }

            val (gradesFetched, grades) = gradesDeferred.await()
            val (examsFetched, exams) = examsDeferred.await()
            val (labsFetched, labs) = labsDeferred.await()
            val (progressFetched, progress) = progressDeferred.await()
            val (levelExamsFetched, levelExams) = levelExamsDeferred.await()
            val (noticesFetched, portalNotices) = noticesDeferred.await()

            DevTools.log(
                DevLogLevel.INFO,
                TAG,
                "WUST sync done: courses=${schedule.courses.size}, remarks=${schedule.remarkCourses.size}, grades=${grades.size} (ok=$gradesFetched), exams=${exams.size} (ok=$examsFetched), labs=${labs.size} (ok=$labsFetched), progressOk=$progressFetched, levelExams=${levelExams.size} (ok=$levelExamsFetched), notices=${portalNotices.size} (ok=$noticesFetched), week=${weekInfo?.currentWeek}"
            )

            WustFullSyncResult(
                schedule = schedule,
                termWeekInfo = weekInfo,
                grades = grades,
                exams = exams,
                labCourses = labs,
                gradesFetched = gradesFetched,
                examsFetched = examsFetched,
                labsFetched = labsFetched,
                academicProgress = progress,
                progressFetched = progressFetched,
                levelExams = levelExams,
                levelExamsFetched = levelExamsFetched,
                portalNotices = portalNotices,
                noticesFetched = noticesFetched,
                studentProfile = studentProfile
            )
        }
    }

    private fun resolveScheduleHtml(
        cookie: String,
        termOverride: String,
        timeModeId: String,
        prefetchedScheduleHtml: String?
    ): String {
        if (termOverride.isBlank() && !prefetchedScheduleHtml.isNullOrBlank()) {
            if (!WustPortalParser.isLoginPageHtml(prefetchedScheduleHtml)) {
                DevTools.log(DevLogLevel.INFO, TAG, "Using WebView-prefetched schedule HTML (${prefetchedScheduleHtml.length} chars)")
                return prefetchedScheduleHtml
            }
        }

        val scheduleUrl = "$baseUrl/jsxsd/xskb/xskb_list.do"
        if (termOverride.isNotBlank()) {
            return postScheduleForm(scheduleUrl, cookie, termOverride, timeModeId)
        }

        // 先尝试标准浏览器头 + HTTP/1.1 的 GET；若偶发超时则自动回退 POST 查询
        return runCatching {
            getHtml(
                url = scheduleUrl,
                cookie = cookie,
                referer = "$baseUrl/jsxsd/framework/xsMain.jsp"
            )
        }.getOrElse { firstErr ->
            DevTools.log(DevLogLevel.WARN, TAG, "GET xskb_list.do failed (${firstErr.message}), retrying with POST fallback")
            postScheduleForm(scheduleUrl, cookie, "", timeModeId)
        }
    }

    private fun postScheduleForm(
        scheduleUrl: String,
        cookie: String,
        term: String,
        timeModeId: String
    ): String = postForm(
        url = scheduleUrl,
        cookie = cookie,
        form = mapOf(
            "jx0404id" to "",
            "cj0701id" to "",
            "zc" to "",
            "demo" to "",
            "xnxq01id" to term,
            "sfFD" to "1",
            "kbjcmsid" to timeModeId
        ),
        referer = scheduleUrl
    )

    private fun getHtml(url: String, cookie: String, referer: String): String {
        val request = Request.Builder()
            .url(url)
            .header("Cookie", cookie)
            .header("User-Agent", USER_AGENT)
            .header("Accept", ACCEPT_HTML)
            .header("Accept-Language", ACCEPT_LANGUAGE)
            .header("Referer", referer)
            .header("Upgrade-Insecure-Requests", "1")
            .get()
            .build()
        portalClient.newCall(request).execute().use { res ->
            if (!res.isSuccessful) throw IOException("HTTP ${res.code} on $url")
            return res.body?.string().orEmpty()
        }
    }

    private fun postForm(url: String, cookie: String, form: Map<String, String>, referer: String): String {
        val bodyBuilder = FormBody.Builder()
        form.forEach { (k, v) -> bodyBuilder.add(k, v) }
        val request = Request.Builder()
            .url(url)
            .header("Cookie", cookie)
            .header("User-Agent", USER_AGENT)
            .header("Accept", ACCEPT_HTML)
            .header("Accept-Language", ACCEPT_LANGUAGE)
            .header("Origin", baseUrl.trimEnd('/'))
            .header("Referer", referer)
            .header("Upgrade-Insecure-Requests", "1")
            .post(bodyBuilder.build())
            .build()
        portalClient.newCall(request).execute().use { res ->
            if (!res.isSuccessful) throw IOException("HTTP ${res.code} on $url")
            return res.body?.string().orEmpty()
        }
    }

    companion object {
        private const val TAG = "WustPortalClient"
        const val BASE_URL = "https://bkjx.wust.edu.cn"
        const val CAS_BASE_URL = "https://auth.wust.edu.cn"
        const val SSO_COOKIE_KEY = "wust_sso"
        /**
         * 直接从教务入口进入，由学校服务端自动跳转至当前生效的统一身份认证地址（authserver 或 lyuapServer），
         * 避免硬编码单一路径导致回调票据或域 Cookie 异常。
         */
        const val CAS_LOGIN_URL = "https://bkjx.wust.edu.cn/jsxsd/"
        const val DEFAULT_TIME_MODE_ID = "9486203B90F3E3CBE0532914A8C03BE2"
        const val USER_AGENT =
            "Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/131.0.0.0 Safari/537.36"
        private const val ACCEPT_HTML =
            "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8"
        private const val ACCEPT_LANGUAGE = "zh-CN,zh;q=0.9,en;q=0.8"

        internal fun orderIpv4First(addresses: List<InetAddress>): List<InetAddress> =
            addresses.sortedBy { addr ->
                when (addr) {
                    is Inet4Address -> 0
                    is Inet6Address -> 1
                    else -> 2
                }
            }

        private val PreferIpv4Dns = object : Dns {
            override fun lookup(hostname: String): List<InetAddress> =
                orderIpv4First(Dns.SYSTEM.lookup(hostname))
        }
    }
}
