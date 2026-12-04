package cn.wust.campus.guard

import cn.wust.campus.data.prefs.CampusCardConfig
import cn.wust.campus.data.prefs.sanitizeCampusCards
import cn.wust.campus.domain.BusTripStatus
import cn.wust.campus.domain.WustBusRoute
import cn.wust.campus.domain.WustCampusBusSchedule
import cn.wust.campus.portal.PlanCourseStatus
import cn.wust.campus.portal.WustPortalClient
import cn.wust.campus.portal.WustPortalParser
import cn.wust.campus.ui.navigation.NavRouteCodec
import cn.wust.campus.ui.navigation.SubRoute
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalTime

/**
 * 第一批武科大官网数据扩展守卫测试：
 * - 教务主修进度（xxwcqk_idxOnzh.do 五表解析与缺表守卫）
 * - 教务等级考试成绩（djkscj_list 双表头与空表解析）
 * - 教务/学业公告（main_index_loadxyxxgg.jsp / tzgg.jsp）
 * - CAS CASTGC 静默 SSO 续登与并发全量拉取容错（MockWebServer 离线回归）
 * - 武科大官方校车时刻表（三校区双向班次、下一班计算、纯浏览零通知）
 * - 校园卡片升级合并保配置、导航编解码与 Room v3->v4 非破坏性迁移守卫
 */
class WustCampusExpansionGuardTest {

    private fun resolveRepoRoot(): File {
        val cwd = File(System.getProperty("user.dir") ?: ".").canonicalFile
        return if (File(cwd, "app/src/main").exists()) cwd else cwd.parentFile
    }

    @Test
    fun parseAcademicProgress_parsesAllFiveTablesAndDetectsLoginPages() {
        val html = """
            <html><body>
            <table id="xdtx">
              <tr><td>修读提醒:</td></tr>
              <tr><td>&nbsp;&nbsp;学习进度正常，请关注通识选修学分要求。</td></tr>
            </table>
            <table id="pyfakcxdmx" class="Nsb_r_list Nsb_table">
              <tr><th>学期</th><th>课程编码</th><th>课程名称</th><th>课程学分</th><th>课程性质</th><th>课程属性</th><th>状态</th></tr>
              <tr><td>2026-2027-1</td><td>0702603</td><td>高等数学(一)</td><td>4.0</td><td>公共基础课</td><td>必修</td><td>已修(92)&nbsp;</td></tr>
              <tr><td>2026-2027-1</td><td>1306018</td><td>人工智能导论</td><td>2</td><td>通识教育课程</td><td>必修</td><td>正在修读</td></tr>
              <tr><td>2026-2027-2</td><td>0702604</td><td>高等数学(二)</td><td>5</td><td>公共基础课</td><td>必修</td><td>未获学分(无)</td></tr>
              <tr><td>2025-2026-2</td><td>1401062</td><td>大学英语(二)</td><td>2</td><td>公共基础课</td><td>必修</td><td>不及格(54)</td></tr>
            </table>
            <table id="byxf1" class="Nsb_r_list Nsb_table">
              <tr><th>课程性质</th><th>课程属性</th><th>要求学分</th><th>已获得学分</th></tr>
              <tr><td>公共基础课</td><td>必修</td><td>40.0</td><td>24.0</td></tr>
              <tr><td>专业选修课程</td><td>选修</td><td>18.0</td><td>18.0</td></tr>
              <tr><td>第二课堂</td><td></td><td>4.0</td><td>2.0</td></tr>
              <tr><td>创新创业</td><td></td><td>2.0</td><td>1.0</td></tr>
            </table>
            <table id="byxf2" class="Nsb_r_list Nsb_table">
              <tr><th>类别</th><th>要求学分</th><th>已获得学分</th></tr>
              <tr><td>人文社科与艺术审美</td><td>2.0</td><td>2.0</td></tr>
              <tr><td>科学技术与创新创业</td><td>2.0</td><td>0.0</td></tr>
            </table>
            <table id="byxf3" class="Nsb_r_list Nsb_table">
              <tr><th>学期数</th><th>已修门数</th><th>已修学分</th><th>学期平均学分</th><th>不及格门数</th><th>不及格学分</th><th>未选门数</th><th>未选学分</th><th>必修未获学分门数</th><th>必修未获学分</th></tr>
              <tr><td>3</td><td>28</td><td>61.5</td><td>20.5</td><td>1</td><td>2.0</td><td>2</td><td>4.0</td><td>1</td><td>2.0</td></tr>
            </table>
            </body></html>
        """.trimIndent()

        assertTrue(WustPortalParser.hasAcademicProgressTables(html))
        val parsed = WustPortalParser.parseAcademicProgress(html)
        assertEquals("学习进度正常，请关注通识选修学分要求。", parsed.reminderText)
        assertEquals(3, parsed.summary.termCount)
        assertEquals(28, parsed.summary.completedCourseCount)
        assertEquals(61.5, parsed.summary.completedCredits, 0.01)
        assertEquals(1, parsed.summary.failedCourseCount)
        assertEquals(4.0, parsed.summary.unselectedCredits, 0.01)
        assertEquals(1, parsed.summary.unearnedRequiredCount)

        assertEquals(4, parsed.creditCategories.size)
        assertEquals("第二课堂", parsed.creditCategories[2].nature)
        assertEquals(2.0, parsed.creditCategories[2].earnedCredits, 0.01)
        assertEquals("创新创业", parsed.creditCategories[3].nature)
        assertEquals(1.0, parsed.creditCategories[3].earnedCredits, 0.01)

        assertEquals(2, parsed.generalCategories.size)
        assertEquals("科学技术与创新创业", parsed.generalCategories[1].category)

        assertEquals(4, parsed.planCourses.size)
        assertEquals(PlanCourseStatus.COMPLETED, parsed.planCourses[0].statusKind)
        assertEquals(PlanCourseStatus.IN_PROGRESS, parsed.planCourses[1].statusKind)
        assertEquals(PlanCourseStatus.UNEARNED, parsed.planCourses[2].statusKind)
        assertEquals(PlanCourseStatus.FAILED, parsed.planCourses[3].statusKind)

        // Login redirect HTML must NOT be recognized as valid academic progress
        assertFalse(WustPortalParser.hasAcademicProgressTables("<script>top.location.href='/jsxsd/'</script>"))

        // Real WUST HTML quirks: #xdtx with malformed '&nbsp' (missing semicolons) must normalize to blank,
        // and blank #byxf3 summary cells must fall back to #byxf1 / #pyfakcxdmx aggregates.
        val realQuirkHtml = """
            <html><body>
            <table id="xdtx">
              <tr><td>修读提醒:</td></tr>
              <tr><td>&nbsp&nbsp&nbsp&nbsp&nbsp&nbsp</td></tr>
            </table>
            <table id="pyfakcxdmx">
              <tr><th>学期</th><th>课程编码</th><th>课程名称</th><th>课程学分</th><th>课程性质</th><th>课程属性</th><th>状态</th></tr>
              <tr><td>2025-2026-1</td><td>0101</td><td>军事理论</td><td>2.0</td><td>公共基础课</td><td>必修</td><td>已修(88)</td></tr>
              <tr><td>2025-2026-2</td><td>0102</td><td>高等数学B(二)</td><td>4.0</td><td>大类学科基础课程</td><td>必修</td><td>未获学分(无)</td></tr>
            </table>
            <table id="byxf1">
              <tr><th>课程性质</th><th>课程属性</th><th>要求学分</th><th>已获得学分</th></tr>
              <tr><td>公共基础课</td><td>必修</td><td>30.0</td><td>2.0</td></tr>
            </table>
            <table id="byxf2"><tr><th>类别</th><th>要求学分</th><th>已获得学分</th></tr></table>
            <table id="byxf3">
              <tr><th>学期数</th><th>已修门数</th><th>已修学分</th><th>学期平均学分</th><th>不及格门数</th><th>不及格学分</th><th>未选门数</th><th>未选学分</th><th>必修未获学分门数</th><th>必修未获学分</th></tr>
              <tr><td>1</td><td></td><td></td><td>0</td><td></td><td></td><td></td><td></td><td></td><td></td></tr>
            </table>
            </body></html>
        """.trimIndent()
        val quirkParsed = WustPortalParser.parseAcademicProgress(realQuirkHtml)
        assertEquals("Malformed &nbsp without semicolons must collapse to empty reminder", "", quirkParsed.reminderText)
        assertEquals(1, quirkParsed.summary.termCount)
        assertEquals(1, quirkParsed.summary.completedCourseCount)
        assertEquals(2.0, quirkParsed.summary.completedCredits, 0.01)
        assertEquals(1, quirkParsed.summary.unearnedRequiredCount)
        assertEquals(4.0, quirkParsed.summary.unearnedRequiredCredits, 0.01)
    }

    @Test
    fun parseLevelExams_handlesMergedTwoRowHeaderAndEmptyNotice() {
        val htmlWithData = """
            <html><body>
            <table id="dataList" class="Nsb_r_list Nsb_table">
              <tr><th rowspan="2">序号</th><th rowspan="2">考级课程(等级)</th><th colspan="3">分数类成绩</th><th colspan="3">等级类成绩</th><th rowspan="2">考级时间</th></tr>
              <tr><th>笔试</th><th>机试</th><th>总成绩</th><th>笔试</th><th>机试</th><th>总成绩</th></tr>
              <tr><td>1</td><td>全国大学英语四级</td><td>538</td><td></td><td>538</td><td></td><td></td><td>合格</td><td>2025-12</td></tr>
              <tr><td>2</td><td>全国计算机二级(Python)</td><td></td><td></td><td></td><td></td><td>良好</td><td>良好</td><td>2026-03</td></tr>
            </table>
            </body></html>
        """.trimIndent()

        assertTrue(WustPortalParser.hasLevelExamsTable(htmlWithData))
        val items = WustPortalParser.parseLevelExams(htmlWithData)
        assertEquals(2, items.size)
        assertEquals("全国大学英语四级", items[0].examName)
        assertEquals("538", items[0].totalScore)
        assertEquals("2025-12", items[0].examDate)
        assertEquals("良好", items[1].totalLevel)

        val emptyHtml = """
            <html><body>
            <table id="dataList">
              <tr><th rowspan="2">序号</th><th rowspan="2">考级课程(等级)</th><th colspan="3">分数类成绩</th><th colspan="3">等级类成绩</th><th rowspan="2">考级时间</th></tr>
              <tr><th>笔试</th><th>机试</th><th>总成绩</th><th>笔试</th><th>机试</th><th>总成绩</th></tr>
              <tr><td colspan="9">未查询到数据</td></tr>
            </table>
            </body></html>
        """.trimIndent()
        assertTrue(WustPortalParser.hasLevelExamsTable(emptyHtml))
        assertTrue(WustPortalParser.parseLevelExams(emptyHtml).isEmpty())
    }

    @Test
    fun parsePortalNotices_extractsAcademicAndGeneralAnnouncements() {
        val html = """
            <ul class="list-group list_tz">
              <li class="list-group-item" title="毕业审查结果已出">
                <a href="javascript:void(0);" onclick="gotoXyxxgg2('2026001')" title="执行计划内未及格、未修读、修读中课程">
                  执行计划内未及格、未修读、修读中课程
                </a>
              </li>
            </ul>
        """.trimIndent()
        val notices = WustPortalParser.parsePortalNotices(html, category = "学业消息")
        assertEquals(1, notices.size)
        assertEquals("执行计划内未及格、未修读、修读中课程", notices[0].title)
        assertEquals("毕业审查结果已出", notices[0].detail)
        assertEquals("学业消息", notices[0].category)

        assertTrue(WustPortalParser.parsePortalNotices("<ul class='list-group list_tz'><br></ul>", "教务通知").isEmpty())
    }

    @Test
    fun wustPortalClient_renewsExpiredSessionViaCasSsoAndFetchesAllExpandedEndpoints() = runBlocking {
        val server = MockWebServer()
        server.dispatcher = object : Dispatcher() {
            override fun dispatch(request: RecordedRequest): MockResponse {
                val path = request.path.orEmpty()
                val cookie = request.getHeader("Cookie").orEmpty()
                return when {
                    path.startsWith("/authserver/login") -> {
                        if (cookie.contains("CASTGC=SYNTHETIC_TGC")) {
                            MockResponse()
                                .setResponseCode(302)
                                .addHeader("Location", "${server.url("/jsxsd/sso.jsp?ticket=ST-SYNTHETIC")}")
                        } else {
                            MockResponse().setResponseCode(200).setBody("<title>统一身份认证</title>")
                        }
                    }
                    path.startsWith("/jsxsd/sso.jsp") -> {
                        MockResponse()
                            .setResponseCode(302)
                            .addHeader("Set-Cookie", "bzb_jsxsd=FRESH_J; Path=/jsxsd")
                            .addHeader("Set-Cookie", "bzb_njw=FRESH_N; Path=/")
                            .addHeader("Location", "${server.url("/jsxsd/framework/xsMain.jsp")}")
                    }
                    path.startsWith("/jsxsd/framework/xsMain.jsp") -> {
                        MockResponse().setResponseCode(200).setBody("<html><title>教学一体化服务平台</title></html>")
                    }
                    !cookie.contains("FRESH_J") -> {
                        // Old cookie expired -> StrongSoft JS redirect
                        MockResponse().setResponseCode(200).setBody("<script>window.top.location.href='/jsxsd/'</script>")
                    }
                    path.startsWith("/jsxsd/framework/xsMain_new.jsp") -> {
                        MockResponse().setResponseCode(200).setBody("""<span class="main_text main_color">第13周</span>/20周""")
                    }
                    path.startsWith("/jsxsd/xskb/xskb_list.do") -> {
                        MockResponse().setResponseCode(200).setBody(
                            """
                            <select id="xnxq01id"><option value="2026-2027-1" selected="selected">2026-2027-1</option></select>
                            <table id="kbtable"><tr><td>
                              <div id="1-1-1" class="kbcontent">操作系统<br/><font title="老师">示例教师</font><br/><font title="周次(节次)">1-16(周)[01-02节]</font><br/><font title="教室">教一 1205</font></div>
                            </td></tr></table>
                            """.trimIndent()
                        )
                    }
                    path.startsWith("/jsxsd/kscj/cjcx_list") -> {
                        MockResponse().setResponseCode(200).setBody("""<table id="dataList"><tr><th>开课学期</th><th>课程编号</th><th>课程名称</th><th>成绩</th><th>学分</th><th>绩点</th></tr></table>""")
                    }
                    path.startsWith("/jsxsd/xsks/xsksap_list") -> {
                        MockResponse().setResponseCode(200).setBody("""<table id="dataList"><tr><th>学年学期</th><th>课程编号</th><th>课程名称</th></tr></table>""")
                    }
                    path.startsWith("/jsxsd/syjx/") -> {
                        MockResponse().setResponseCode(200).setBody("""<table><tr><th>课程名称</th><th>授课教师</th></tr></table>""")
                    }
                    path.startsWith("/jsxsd/xxwcqk/xxwcqk_idxOnzh.do") -> {
                        MockResponse().setResponseCode(200).setBody(
                            """
                            <table id="xdtx"><tr><td>修读提醒:</td></tr><tr><td>按计划修读中</td></tr></table>
                            <table id="byxf1"><tr><th>课程性质</th><th>课程属性</th><th>要求学分</th><th>已获得学分</th></tr><tr><td>公共基础课</td><td>必修</td><td>30</td><td>20</td></tr></table>
                            <table id="byxf2"><tr><th>类别</th><th>要求学分</th><th>已获得学分</th></tr></table>
                            <table id="byxf3"><tr><th>学期数</th><th>已修门数</th><th>已修学分</th><th>学期平均学分</th><th>不及格门数</th><th>不及格学分</th><th>未选门数</th><th>未选学分</th><th>必修未获学分门数</th><th>必修未获学分</th></tr><tr><td>2</td><td>12</td><td>26.0</td><td>13.0</td><td>0</td><td>0</td><td>0</td><td>0</td><td>0</td><td>0</td></tr></table>
                            <table id="pyfakcxdmx"><tr><th>学期</th><th>课程编码</th><th>课程名称</th><th>课程学分</th><th>课程性质</th><th>课程属性</th><th>状态</th></tr></table>
                            """.trimIndent()
                        )
                    }
                    path.startsWith("/jsxsd/kscj/djkscj_list") -> {
                        MockResponse().setResponseCode(200).setBody(
                            """
                            <table id="dataList">
                              <tr><th rowspan="2">序号</th><th rowspan="2">考级课程(等级)</th><th colspan="3">分数类成绩</th><th colspan="3">等级类成绩</th><th rowspan="2">考级时间</th></tr>
                              <tr><th>笔试</th><th>机试</th><th>总成绩</th><th>笔试</th><th>机试</th><th>总成绩</th></tr>
                              <tr><td>1</td><td>英语四级</td><td>520</td><td></td><td>520</td><td></td><td></td><td>合格</td><td>2025-12</td></tr>
                            </table>
                            """.trimIndent()
                        )
                    }
                    path.startsWith("/jsxsd/framework/main_index_loadxyxxgg.jsp") -> {
                        MockResponse().setResponseCode(200).setBody(
                            """<ul class="list-group list_tz"><li class="list-group-item" title="选课提醒"><a title="本学期选课即将截止">本学期选课即将截止</a></li></ul>"""
                        )
                    }
                    path.startsWith("/jsxsd/framework/main_index_loadtzgg.jsp") -> {
                        MockResponse().setResponseCode(200).setBody("""<ul class="list-group list_tz"></ul>""")
                    }
                    else -> MockResponse().setResponseCode(404)
                }
            }
        }
        server.start()
        try {
            val base = server.url("").toString().trimEnd('/')
            var renewedCookie: String? = null
            val client = WustPortalClient(
                httpClient = OkHttpClient(),
                baseUrl = base,
                casBaseUrl = base
            )
            val result = client.fetchAll(
                cookie = "bzb_jsxsd=EXPIRED_J",
                ssoCookie = "CASTGC=SYNTHETIC_TGC",
                onCookieRenewed = { renewedCookie = it }
            )
            assertNotNull("Expired bkjx cookie must auto-renew using CASTGC SSO", renewedCookie)
            assertTrue(renewedCookie!!.contains("FRESH_J"))
            assertEquals(13, result.termWeekInfo?.currentWeek)
            assertEquals(1, result.schedule.courses.size)
            assertTrue(result.progressFetched)
            assertEquals(26.0, result.academicProgress!!.summary.completedCredits, 0.01)
            assertTrue(result.levelExamsFetched)
            assertEquals(1, result.levelExams.size)
            assertEquals("英语四级", result.levelExams[0].examName)
            assertTrue(result.noticesFetched)
            assertEquals(1, result.portalNotices.size)
        } finally {
            server.shutdown()
        }
    }

    @Test
    fun schoolBusSchedule_reflectsOfficialWustTimesAndRemainsBrowseOnly() {
        val h2q = WustCampusBusSchedule.tripsFor(WustBusRoute.HUANGJIAHU_TO_QINGSHAN)
        assertEquals(listOf("12:20", "16:10", "17:00", "17:55", "20:35"), h2q.map { it.departureTime })

        val q2h = WustCampusBusSchedule.tripsFor(WustBusRoute.QINGSHAN_TO_HUANGJIAHU)
        assertEquals(listOf("06:47", "06:50", "08:30", "12:30"), q2h.map { it.departureTime })
        assertTrue(q2h.all { it.stops.isNotBlank() })

        // Weekday at 16:30 -> 12:20 & 16:10 departed, 17:00 is NEXT (30 mins away)
        val evaluated = WustCampusBusSchedule.evaluate(
            route = WustBusRoute.HUANGJIAHU_TO_QINGSHAN,
            nowTime = LocalTime.of(16, 30),
            isWeekday = true
        )
        assertEquals(BusTripStatus.DEPARTED, evaluated[0].status)
        assertEquals(BusTripStatus.DEPARTED, evaluated[1].status)
        assertEquals(BusTripStatus.NEXT, evaluated[2].status)
        assertEquals(30, evaluated[2].minutesUntilDeparture)
        assertEquals(BusTripStatus.UPCOMING, evaluated[3].status)

        // Weekend -> suspended notice (browse-only)
        val weekend = WustCampusBusSchedule.evaluate(
            route = WustBusRoute.HUANGJIAHU_TO_QINGSHAN,
            nowTime = LocalTime.of(10, 0),
            isWeekday = false
        )
        assertTrue(weekend.all { it.status == BusTripStatus.WEEKEND_SUSPENDED })
        assertEquals(WustBusRoute.QINGSHAN_TO_HUANGJIAHU, WustCampusBusSchedule.reversedRoute(WustBusRoute.HUANGJIAHU_TO_QINGSHAN))

        // Browse-only guard: bus domain file must NEVER reference LiveNotification or AlarmManager
        val busFile = File(resolveRepoRoot(), "app/src/main/java/cn/wust/campus/domain/WustCampusBusSchedule.kt").readText()
        assertFalse("Bus module must remain browse-only with zero live notifications", busFile.contains("LiveNotification") || busFile.contains("AlarmManager"))
    }

    @Test
    fun campusCardsUpgrade_navCodec_andRoomV4MigrationPreserveUserData() {
        // 1. Existing user saved legacy 7 cards (with custom visibility/order) -> strip retired labs/level_exams/portal_notice while preserving choices
        val legacySaved = listOf(
            CampusCardConfig("exams", "考试安排", "half", true),
            CampusCardConfig("grades", "成绩与绩点", "full", false),
            CampusCardConfig("labs", "实验预约", "half", true),
            CampusCardConfig("level_exams", "等级考试", "half", true),
            CampusCardConfig("portal_notice", "教务公告", "full", true)
        )
        val merged = sanitizeCampusCards(legacySaved)
        assertEquals(listOf("exams", "grades", "major_progress", "school_bus"), merged.map { it.id })
        assertFalse("User's hidden preference on grades must be preserved", merged[1].visible)

        // 2. NavRouteCodec round-trip for active Campus routes & graceful drop of retired routes
        val activeRoutes = listOf(SubRoute.Grades, SubRoute.MajorProgress, SubRoute.Exams, SubRoute.SchoolBus)
        assertEquals(activeRoutes, NavRouteCodec.decodeStack(NavRouteCodec.encodeStack(activeRoutes)))
        assertEquals(
            listOf(SubRoute.Exams),
            NavRouteCodec.decodeStack(arrayListOf("labs", "level_exams", "portal_notices", "exams"))
        )

        val root = resolveRepoRoot()
        val campusUi = File(root, "app/src/main/java/cn/wust/campus/ui/campus/CampusScreen.kt").readText() +
            "\n" + File(root, "app/src/main/java/cn/wust/campus/ui/campus/CampusExtraScreens.kt").readText()
        assertFalse("Campus UI must not expose 实验预约", campusUi.contains("实验预约"))
        assertFalse("Campus UI must not expose 教务公告", campusUi.contains("教务公告"))
        assertFalse("Campus UI must not expose 等级考试", campusUi.contains("等级考试"))

        // 3. Room v4 non-destructive migration & exported schema guard
        val dbSrc = File(root, "app/src/main/java/cn/wust/campus/data/db/AppDatabase.kt").readText()
        assertTrue("AppDatabase must define MIGRATION_3_4", dbSrc.contains("MIGRATION_3_4"))
        assertTrue(
            "AppDatabase must register MIGRATION_1_2..MIGRATION_3_4",
            dbSrc.contains("addMigrations(MIGRATION_1_2, MIGRATION_2_3, MIGRATION_3_4")
        )
        assertFalse("AppDatabase must NEVER use destructive migration", dbSrc.contains("fallbackToDestructiveMigration"))
    }

    @Test
    fun wustSyncFeedback_tailorsMessagesToExamsGradesAndProgressInsteadOfCourseCount() {
        val emptyExamsResult = cn.wust.campus.portal.WustFullSyncResult(
            schedule = cn.wust.campus.portal.ParsedWustSchedule(
                selectedTerm = "2026-2027-1",
                availableTerms = listOf("2026-2027-1"),
                timeModeOptions = emptyList(),
                courses = emptyList(),
                remarkCourses = emptyList()
            ),
            termWeekInfo = null,
            grades = emptyList(),
            exams = emptyList(),
            labCourses = emptyList(),
            gradesFetched = true,
            examsFetched = true
        )
        val emptyExamMsg = cn.wust.campus.portal.WustSyncFeedback.syncCompletedMessage(
            focus = cn.wust.campus.portal.WustSyncFocus.EXAMS,
            result = emptyExamsResult,
            courseCount = 11,
            campusDisplayName = "黄家湖校区"
        )
        assertEquals("已同步，教务暂未发布考试安排", emptyExamMsg)
        assertFalse("考试安排页同步提示绝不可答非所问提示已导入课程数", emptyExamMsg.contains("门课程"))

        val populatedExamsResult = emptyExamsResult.copy(
            exams = listOf(
                cn.wust.campus.portal.ParsedExam(
                    term = "2026-2027-1",
                    courseCode = "CS101",
                    courseName = "数据结构",
                    sessionName = "期末",
                    weekText = "第18周",
                    weekdayText = "周一",
                    sectionText = "01-02节",
                    timeText = "2027-01-11 08:30-10:30",
                    seatNumber = "12",
                    room = "恒大楼101",
                    campus = "黄家湖"
                )
            ),
            examsFetched = true
        )
        assertEquals(
            "已同步 1 场考试安排",
            cn.wust.campus.portal.WustSyncFeedback.syncCompletedMessage(
                focus = cn.wust.campus.portal.WustSyncFocus.EXAMS,
                result = populatedExamsResult,
                courseCount = 11,
                campusDisplayName = "黄家湖校区"
            )
        )
        assertEquals(
            "未获取到考试安排，请稍后重试",
            cn.wust.campus.portal.WustSyncFeedback.syncCompletedMessage(
                focus = cn.wust.campus.portal.WustSyncFocus.EXAMS,
                result = emptyExamsResult.copy(examsFetched = false),
                courseCount = 11,
                campusDisplayName = "黄家湖校区"
            )
        )
        assertEquals(
            "已导入 11 门课程（黄家湖校区）",
            cn.wust.campus.portal.WustSyncFeedback.syncCompletedMessage(
                focus = cn.wust.campus.portal.WustSyncFocus.GENERAL,
                result = emptyExamsResult,
                courseCount = 11,
                campusDisplayName = "黄家湖校区"
            )
        )

        val mainActivitySrc = File(resolveRepoRoot(), "app/src/main/java/cn/wust/campus/MainActivity.kt").readText()
        assertTrue(
            "ExamsScreen in MainActivity must wire WustSyncFocus.EXAMS",
            mainActivitySrc.contains("WustSyncFocus.EXAMS")
        )
        assertTrue(
            "GradesScreen in MainActivity must wire WustSyncFocus.GRADES",
            mainActivitySrc.contains("WustSyncFocus.GRADES")
        )
        assertTrue(
            "MajorProgressScreen in MainActivity must wire WustSyncFocus.MAJOR_PROGRESS",
            mainActivitySrc.contains("WustSyncFocus.MAJOR_PROGRESS")
        )
    }

    @Test
    fun preferIpv4DnsAndAtrustChallengeDetection_protectDualStack5gSync() {
        val v6 = java.net.InetAddress.getByName("2001:db8::1")
        val v4 = java.net.InetAddress.getByName("198.51.100.10")
        val ordered = WustPortalClient.orderIpv4First(listOf(v6, v4))
        assertEquals(listOf(v4, v6), ordered)
        // Pure IPv6 fallback must still work without dropping addresses
        assertEquals(listOf(v6), WustPortalClient.orderIpv4First(listOf(v6)))

        // Gateway verification redirect page must be treated as login/challenge HTML rather than empty timetable
        val atrustHtml = """<html><head><title>aTrust</title></head><body><script>location='https://atrust.wust.edu.cn/verify'</script></body></html>"""
        assertTrue("Gateway redirect HTML must be detected by isLoginPageHtml", WustPortalParser.isLoginPageHtml(atrustHtml))
    }
}
