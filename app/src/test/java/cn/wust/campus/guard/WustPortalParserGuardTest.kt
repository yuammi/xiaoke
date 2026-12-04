package cn.wust.campus.guard

import cn.wust.campus.portal.WustPortalParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class WustPortalParserGuardTest {

    @Test
    fun parseCurrentWeekInfo_extractsWeekAndTotalFromXsMainDom() {
        val html = """
            <html><body>
              <div class="header"><span class="main_text main_color">第13周</span>/22周</div>
            </body></html>
        """.trimIndent()
        val info = WustPortalParser.parseCurrentWeekInfo(html)
        assertNotNull(info)
        assertEquals(13, info!!.currentWeek)
        assertEquals(22, info.totalWeeks)
    }

    @Test
    fun parseSchedule_handlesMultiCourseCell_discontinuousWeeks_singleSection12_andRemarks() {
        val syntheticHtml = """
            <html><body>
              <select id="xnxq01id">
                <option value="2026-2027-1" selected="selected">2026-2027-1</option>
                <option value="2025-2026-2">2025-2026-2</option>
              </select>
              <select id="kbjcmsid">
                <option value="huangjiahu">黄家湖校区作息</option>
                <option value="qingshan">青山校区作息</option>
              </select>
              <table id="kbtable">
                <tr>
                  <td>
                    <div id="A1B2C3-1-2" class="kbcontent">
                      数据结构<br/>
                      <font title="老师">张明</font><br/>
                      <font title="课堂名称">计科2401</font><br/>
                      <font title="周次(节次)">1-16(周)[01-02节]</font><br/>
                      <font title="教室">教一 1203</font><br/>
                      ---------------------<br/>
                      编译原理实验<br/>
                      <font title="老师">李华</font><br/>
                      <font title="周次(节次)">7-8,10-11,13-14,16(周)[07-08节]</font><br/>
                      <font title="教室">实验楼 302</font><br/>
                      ---------------------<br/>
                      学术前沿讲座<br/>
                      <font title="老师">王芳</font><br/>
                      <font title="周次(节次)">19-20(周)[12节]</font><br/>
                      <font title="教室">主楼报告厅</font>
                    </div>
                  </td>
                  <td>
                    <div id="A1B2C3-3-2" class="kbcontent">
                      操作系统<br/>
                      <font title="老师">赵强</font><br/>
                      <font title="周次(节次)">1-15(单周)[03-04节]</font><br/>
                      <font title="教室">教一 1205</font><br/>
                      ---------------------<br/>
                      计算机网络<br/>
                      <font title="老师">陈雪</font><br/>
                      <font title="周次(节次)">2-16(双周)[03-04节]</font><br/>
                      <font title="教室">教一 1206</font>
                    </div>
                  </td>
                </tr>
                <tr>
                  <th>备注:</th>
                  <td colspan="7">创新创业实践(张明) 1-16周<br/>毕业设计指导(李华) 17-20周</td>
                </tr>
              </table>
            </body></html>
        """.trimIndent()

        val parsed = WustPortalParser.parseSchedule(syntheticHtml)
        assertEquals("2026-2027-1", parsed.selectedTerm)
        assertEquals(2, parsed.timeModeOptions.size)
        assertEquals(5, parsed.courses.size)
        assertEquals(2, parsed.remarkCourses.size)

        val lab = parsed.courses.first { it.name == "编译原理实验" }
        assertEquals(listOf(7, 8, 10, 11, 13, 14, 16), lab.weeks)
        assertEquals(7, lab.startSection)
        assertEquals(8, lab.endSection)

        val lecture = parsed.courses.first { it.name == "学术前沿讲座" }
        assertEquals(listOf(19, 20), lecture.weeks)
        assertEquals(12, lecture.startSection)
        assertEquals(12, lecture.endSection)

        val os = parsed.courses.first { it.name == "操作系统" }
        assertEquals(listOf(1, 3, 5, 7, 9, 11, 13, 15), os.weeks)

        val net = parsed.courses.first { it.name == "计算机网络" }
        assertEquals(listOf(2, 4, 6, 8, 10, 12, 14, 16), net.weeks)
    }

    @Test
    fun mergeContiguousCourses_mergesAdjacentOnly_andNeverBridgesLunchGap() {
        val html = """
            <html><body>
              <table id="kbtable">
                <tr>
                  <td>
                    <div id="R1-2-2" class="kbcontent">
                      高等数学<br/><font title="老师">刘洋</font><br/><font title="周次(节次)">1-16(周)[01-02节]</font><br/><font title="教室">教二 2101</font>
                    </div>
                  </td>
                  <td>
                    <div id="R2-2-2" class="kbcontent">
                      高等数学<br/><font title="老师">刘洋</font><br/><font title="周次(节次)">1-16(周)[03-04节]</font><br/><font title="教室">教二 2101</font>
                    </div>
                  </td>
                  <td>
                    <div id="R3-2-2" class="kbcontent">
                      高等数学<br/><font title="老师">刘洋</font><br/><font title="周次(节次)">1-16(周)[07-08节]</font><br/><font title="教室">教二 2101</font>
                    </div>
                  </td>
                </tr>
              </table>
            </body></html>
        """.trimIndent()

        val courses = WustPortalParser.parseSchedule(html).courses
        assertEquals(2, courses.size)
        assertEquals(1, courses[0].startSection)
        assertEquals(4, courses[0].endSection)
        assertEquals(7, courses[1].startSection)
        assertEquals(8, courses[1].endSection)
    }

    @Test
    fun parseGrades_supports15ColumnsAndWeightedGpa() {
        val html = """
            <table id="dataList">
              <tr>
                <th>序号</th><th>开课学期</th><th>课程编号</th><th>课程名称</th><th>分组名</th>
                <th>成绩</th><th>成绩标识</th><th>学分</th><th>总学时</th><th>绩点</th>
                <th>补重学期</th><th>考核方式</th><th>考试性质</th><th>课程性质</th><th>通选课类别</th>
              </tr>
              <tr>
                <td>1</td><td>2025-2026-2</td><td>CS101</td><td>数据结构</td><td></td>
                <td>92</td><td></td><td>4.0</td><td>64</td><td>4.2</td>
                <td></td><td>考试</td><td>正常考试</td><td>专业必修</td><td></td>
              </tr>
              <tr>
                <td>2</td><td>2025-2026-2</td><td>GE201</td><td>科技写作</td><td></td>
                <td>优秀</td><td></td><td>2.0</td><td>32</td><td>4.5</td>
                <td></td><td>考查</td><td>正常考试</td><td>通识选修</td><td>人文社科</td>
              </tr>
            </table>
        """.trimIndent()

        val grades = WustPortalParser.parseGrades(html)
        assertEquals(2, grades.size)
        assertEquals("数据结构", grades[0].courseName)
        assertEquals("人文社科", grades[1].generalCategory)

        val summary = WustPortalParser.computeGpaSummary(grades)
        assertEquals(6.0, summary.totalCredits, 0.001)
        assertEquals(4.3, summary.weightedGpa, 0.001)
        assertEquals(93.0, summary.weightedAverageScore, 0.001)
    }

    @Test
    fun parseExams_supportsDualDataListTables_andDeduplicates() {
        val html = """
            <table id="dataList">
              <tr>
                <th>序号</th><th>学年学期</th><th>课程编号</th><th>课程名称</th><th>考试场次</th>
                <th>周次</th><th>星期</th><th>节次</th><th>时间</th><th>座位号</th><th>场地</th><th>校区</th>
              </tr>
              <tr>
                <td>1</td><td>2026-2027-1</td><td>CS201</td><td>操作系统</td><td>期末</td>
                <td>第18周</td><td>周一</td><td>1-2节</td><td>2027-01-11 08:30-10:30</td><td>18</td><td>教一 1205</td><td>黄家湖</td>
              </tr>
            </table>
            <table id="dataList">
              <tr>
                <th>序号</th><th>学年学期</th><th>课程编号</th><th>课程名称</th><th>考试场次</th>
                <th>周次</th><th>星期</th><th>时间</th><th>考场</th><th>校区</th>
              </tr>
              <tr>
                <td>1</td><td>2026-2027-1</td><td>CS205</td><td>软件工程</td><td>随堂</td>
                <td>第17周</td><td>周四</td><td>2027-01-07 14:00-16:00</td><td>教二 2201</td><td>黄家湖</td>
              </tr>
            </table>
        """.trimIndent()

        val exams = WustPortalParser.parseExams(html)
        assertEquals(2, exams.size)
        assertEquals("18", exams[0].seatNumber)
        assertEquals("教二 2201", exams[1].room)
    }

    @Test
    fun parseLabCourses_handlesPopulatedBookedAndEmptyColspanOpenTable() {
        val bookedHtml = """
            <table>
              <tr>
                <th>序号</th><th>课程编号</th><th>课程名称</th><th>授课教师</th><th>上课时间</th>
                <th>承担实验室</th><th>学时</th><th>学分</th><th>操作</th>
              </tr>
              <tr>
                <td>1</td><td>LAB01</td><td>数字逻辑实验</td><td>周工</td><td>第6-10周 周三 5-6节</td>
                <td>信息楼 401</td><td>16</td><td>1.0</td><td>查看</td>
              </tr>
            </table>
        """.trimIndent()
        val openEmptyHtml = """
            <table>
              <tr>
                <th>序号</th><th>项目编号</th><th>实验项目名称</th><th>负责教师</th><th>项目类型</th><th>计划学时</th><th>承担实验室</th>
              </tr>
              <tr><td colspan="7">未查询到数据</td></tr>
            </table>
        """.trimIndent()

        val booked = WustPortalParser.parseLabCourses(bookedHtml, "booked")
        assertEquals(1, booked.size)
        assertEquals("数字逻辑实验", booked[0].name)

        val open = WustPortalParser.parseLabCourses(openEmptyHtml, "open")
        assertTrue(open.isEmpty())
    }

    @Test
    fun isLoginPageHtml_detectsCasRedirectWithoutFalsePositiveOnSchedule() {
        assertTrue(WustPortalParser.isLoginPageHtml("<html><form action='authserver/login'>统一身份认证</form></html>"))
        assertFalse(WustPortalParser.isLoginPageHtml("<html><table id='kbtable'>统一身份认证提示</table></html>"))
    }

    @Test
    fun computeGpaSummary_supportsWustLetterGrades_suchAsAMinusAndBMinus() {
        val grades = listOf(
            cn.wust.campus.portal.ParsedGrade(
                term = "2025-2026-2",
                courseCode = "CE101",
                courseName = "工程实践",
                groupName = "",
                score = "A-",
                scoreFlag = "",
                credit = 2.0,
                totalHours = "32",
                gradePoint = 3.7,
                retakeTerm = "",
                assessmentMode = "考查",
                examNature = "正常考试",
                courseNature = "专业实践课程",
                generalCategory = ""
            ),
            cn.wust.campus.portal.ParsedGrade(
                term = "2025-2026-2",
                courseCode = "CE102",
                courseName = "专业实验",
                groupName = "",
                score = "B-",
                scoreFlag = "",
                credit = 2.0,
                totalHours = "32",
                gradePoint = 2.7,
                retakeTerm = "",
                assessmentMode = "考查",
                examNature = "正常考试",
                courseNature = "专业必修课程",
                generalCategory = ""
            )
        )
        val summary = WustPortalParser.computeGpaSummary(grades)
        assertEquals(4.0, summary.totalCredits, 0.001)
        assertEquals(3.2, summary.weightedGpa, 0.001)
        assertTrue(
            "Letter grades A-/B- should contribute positive weightedAverageScore, got ${summary.weightedAverageScore}",
            summary.weightedAverageScore > 75.0 && summary.weightedAverageScore < 90.0
        )
    }

    @Test
    fun courseColorAssigner_keepsSameCourseNameConsistentColor_acrossWeekdays() {
        val palette = listOf("blue", "mint", "pink", "purple")
        val assigned = LinkedHashMap<String, String>()
        val monColor = cn.wust.campus.portal.WustCourseColorAssigner.assignColorKey("离散数学", palette, assigned)
        val otherColor = cn.wust.campus.portal.WustCourseColorAssigner.assignColorKey("计算机网络", palette, assigned)
        val wedSameCourseColor = cn.wust.campus.portal.WustCourseColorAssigner.assignColorKey("  离散数学  ", palette, assigned)

        assertEquals("Same course across different weekdays must share one color", monColor, wedSameCourseColor)
        assertTrue("Distinct courses should receive distinct colors", monColor != otherColor)
    }

    @Test
    fun sampleDataSeeder_exposesExactSyntheticIds_withoutMatchingUserManualIds() {
        val seeder = cn.wust.campus.data.SampleDataSeeder
        assertEquals(seeder.syntheticTasks().map { it.id }.toSet(), seeder.syntheticTaskIds().toSet())
        assertEquals(seeder.syntheticRemoteCourses().map { it.id }.toSet(), seeder.syntheticRemoteCourseIds().toSet())
        assertEquals(seeder.syntheticBindings().map { it.id }.toSet(), seeder.syntheticBindingIds().toSet())
        assertEquals(seeder.syntheticHolidays().map { it.id }.toSet(), seeder.syntheticHolidayIds().toSet())
        assertEquals(seeder.syntheticGrades().map { it.id }.toSet(), seeder.syntheticGradeIds().toSet())
        assertEquals(seeder.syntheticExams().map { it.id }.toSet(), seeder.syntheticExamIds().toSet())
        assertEquals(seeder.syntheticLabs().map { it.id }.toSet(), seeder.syntheticLabIds().toSet())

        assertFalse(seeder.syntheticTaskIds().contains("manual_task_1"))
        assertFalse(seeder.syntheticHolidayIds().contains("h_custom_1"))
    }

    @Test
    fun wustPortalSync_tracksEmptySuccessFlags_andPurgesSyntheticDemoResidue() {
        val emptySuccess = cn.wust.campus.portal.WustFullSyncResult(
            schedule = cn.wust.campus.portal.ParsedWustSchedule("2026-2027-1", emptyList(), emptyList(), emptyList(), emptyList()),
            termWeekInfo = null,
            grades = emptyList(),
            exams = emptyList(),
            labCourses = emptyList(),
            gradesFetched = true,
            examsFetched = true,
            labsFetched = true
        )
        assertTrue(emptySuccess.gradesFetched)
        assertTrue(emptySuccess.examsFetched)
        assertTrue(emptySuccess.labsFetched)

        val root = java.io.File(System.getProperty("user.dir") ?: ".").let { cwd ->
            if (java.io.File(cwd, "src/main").exists()) cwd else java.io.File(cwd, "app")
        }
        val clientSrc = java.io.File(root, "src/main/java/cn/wust/campus/portal/WustPortalClient.kt").readText()
        assertTrue("xsksap_list should send xqlbmc/sxxnxq/dqxnxq/ckbz matching real WUST form", clientSrc.contains("\"xqlbmc\"") && clientSrc.contains("\"dqxnxq\""))
        assertTrue("Lab fetch should send real syyy_find.jsp and kfsy_find.jsp referers", clientSrc.contains("syyy_find.jsp") && clientSrc.contains("kfsy_find.jsp"))

        val vmSrc = java.io.File(root, "src/main/java/cn/wust/campus/ui/state/MainViewModel.kt").readText()
        assertTrue("syncWustPortal must purge synthetic sample residue on real sync", vmSrc.contains("clearSyntheticSampleData"))
        assertTrue("syncWustPortal must replace exams/labs when fetched even if 0 items", vmSrc.contains("res.examsFetched") && vmSrc.contains("res.labsFetched"))
        assertTrue("syncWustPortal must assign consistent color per course name", vmSrc.contains("WustCourseColorAssigner.assignColorKey"))
    }

    @Test
    fun isLoginPageHtml_andStructureGuards_catchStrongSoftJsRedirectsAndMissingTables() {
        assertTrue(WustPortalParser.isLoginPageHtml(""))
        assertTrue(WustPortalParser.isLoginPageHtml("<script>window.top.location.href=\"/jsxsd/\";</script>"))
        assertTrue(WustPortalParser.isLoginPageHtml("<html><body>您尚未登录或会话已过期，请先登录</body></html>"))

        assertFalse(WustPortalParser.hasScheduleTable("<html><body>系统维护中</body></html>"))
        assertTrue(WustPortalParser.hasScheduleTable("<html><body><table id=\"kbtable\"><tr><td>课表</td></tr></table></body></html>"))

        assertFalse(WustPortalParser.hasDataListTable("<script>top.location.href='/jsxsd/'</script>"))
        assertTrue(WustPortalParser.hasDataListTable("<table id=\"dataList\"><tr><th>序号</th></tr><tr><td colspan=\"12\">未查询到数据</td></tr></table>"))

        assertFalse(WustPortalParser.hasLabCoursesTable("<html><body>登录超时</body></html>"))
        assertTrue(WustPortalParser.hasLabCoursesTable("<table><tr><th>项目编号</th><th>实验项目名称</th></tr><tr><td colspan=\"2\">未查询到数据</td></tr></table>"))
    }

    @Test
    fun wustSyncSafetyGuard_blocksAccidentalEmptyOverwriteOfRealCourses_onSameSemester() {
        val guard = cn.wust.campus.portal.WustSyncSafetyGuard
        assertTrue(
            "Same semester with existing real courses must block accidental 0-course + 0-remark overwrite",
            guard.shouldBlockEmptyOverwrite(
                existingCourseIds = listOf("wust_default_123456"),
                existingSemester = "2026-2027-1",
                incomingSemester = "2026-2027-1",
                incomingCourseCount = 0,
                incomingRemarkCount = 0
            )
        )
        assertFalse(
            "Replacing only sample demo courses is allowed",
            guard.shouldBlockEmptyOverwrite(
                existingCourseIds = listOf("sample_os", "sample_net"),
                existingSemester = "2026-2027-1",
                incomingSemester = "2026-2027-1",
                incomingCourseCount = 0,
                incomingRemarkCount = 0
            )
        )
        assertFalse(
            "Valid semester with remark courses is allowed",
            guard.shouldBlockEmptyOverwrite(
                existingCourseIds = listOf("wust_default_123456"),
                existingSemester = "2026-2027-1",
                incomingSemester = "2026-2027-1",
                incomingCourseCount = 0,
                incomingRemarkCount = 4
            )
        )
        assertFalse(
            "Switching to a genuinely different semester is allowed",
            guard.shouldBlockEmptyOverwrite(
                existingCourseIds = listOf("wust_default_123456"),
                existingSemester = "2025-2026-2",
                incomingSemester = "2026-2027-1",
                incomingCourseCount = 0,
                incomingRemarkCount = 0
            )
        )
    }

    @Test
    fun offlineFirstPolicy_hidesWustExpiredBannerWhenLocalDataExists_andAllowsDismissingPlatformBanner() {
        val wustExpired = cn.wust.campus.data.db.PlatformAccountEntity(
            id = "wust",
            displayName = "武科大教务账号",
            shortName = "教务",
            status = "expired",
            lastSyncText = "04:37 已同步"
        )
        val cxExpired = cn.wust.campus.data.db.PlatformAccountEntity(
            id = "chaoxing",
            displayName = "超星学习通",
            shortName = "学习通",
            status = "expired",
            lastSyncText = "昨天"
        )

        val withLocalWust = cn.wust.campus.domain.OfflineSyncPolicy.visibleExpiredPlatforms(
            platforms = listOf(wustExpired, cxExpired),
            hasLocalWustData = true,
            dismissedIds = emptySet()
        )
        assertEquals(listOf("chaoxing"), withLocalWust.map { it.id })

        val afterDismiss = cn.wust.campus.domain.OfflineSyncPolicy.visibleExpiredPlatforms(
            platforms = listOf(wustExpired, cxExpired),
            hasLocalWustData = true,
            dismissedIds = setOf("chaoxing")
        )
        assertTrue(afterDismiss.isEmpty())

        val root = java.io.File(System.getProperty("user.dir") ?: ".").let { cwd ->
            if (java.io.File(cwd, "src/main").exists()) cwd else java.io.File(cwd, "app")
        }
        val profileSrc = java.io.File(root, "src/main/java/cn/wust/campus/ui/profile/ProfileScreen.kt").readText()
        assertTrue("ProfileScreen should present calm offline-ready status when local WUST data exists", profileSrc.contains("离线可用") && profileSrc.contains("更新教务"))
        val todaySrc = java.io.File(root, "src/main/java/cn/wust/campus/ui/today/TodayScreen.kt").readText()
        assertTrue("TodayScreen must filter expired banner via OfflineSyncPolicy", todaySrc.contains("OfflineSyncPolicy.visibleExpiredPlatforms"))
    }

    @Test
    fun persistedExpiredBannerDismissal_survivesRestartAndResetsOnReconnect() {
        val yktExpired = cn.wust.campus.data.db.PlatformAccountEntity(
            id = "yuketang",
            displayName = "雨课堂",
            shortName = "雨课堂",
            status = "expired",
            lastSyncText = "昨天"
        )
        val cxConnected = cn.wust.campus.data.db.PlatformAccountEntity(
            id = "chaoxing",
            displayName = "超星学习通",
            shortName = "学习通",
            status = "connected",
            lastSyncText = "刚刚"
        )

        // 1. Cold start before Room emits: never wipe persisted dismissed IDs
        assertEquals(
            setOf("yuketang"),
            cn.wust.campus.domain.OfflineSyncPolicy.pruneDismissedExpiredIds(
                dismissedIds = setOf("yuketang"),
                platforms = emptyList(),
                enabledLearningPlatforms = setOf("chaoxing", "yuketang")
            )
        )

        // 2. While still expired & enabled: remains dismissed across tab switches and app restarts
        assertEquals(
            setOf("yuketang"),
            cn.wust.campus.domain.OfflineSyncPolicy.pruneDismissedExpiredIds(
                dismissedIds = setOf("yuketang"),
                platforms = listOf(cxConnected, yktExpired),
                enabledLearningPlatforms = setOf("chaoxing", "yuketang")
            )
        )

        // 3. Reconnect (status becomes connected): auto-clears so a future expiration reminds once
        val yktReconnected = yktExpired.copy(status = "connected", lastSyncText = "刚刚")
        assertTrue(
            cn.wust.campus.domain.OfflineSyncPolicy.pruneDismissedExpiredIds(
                dismissedIds = setOf("yuketang"),
                platforms = listOf(cxConnected, yktReconnected),
                enabledLearningPlatforms = setOf("chaoxing", "yuketang")
            ).isEmpty()
        )

        // 4. Disabled in settings: pruned so re-enabling later starts clean
        assertTrue(
            cn.wust.campus.domain.OfflineSyncPolicy.pruneDismissedExpiredIds(
                dismissedIds = setOf("yuketang"),
                platforms = listOf(cxConnected, yktExpired),
                enabledLearningPlatforms = setOf("chaoxing")
            ).isEmpty()
        )

        // 5. On-demand filter hint: hidden on "all"/"urgent"/"manual" and when top banner already shows it;
        //    shown when user explicitly selects that dismissed expired platform's filter chip.
        assertEquals(
            null,
            cn.wust.campus.domain.OfflineSyncPolicy.selectedFilterExpiredPlatform(
                activeFilter = "all",
                platforms = listOf(cxConnected, yktExpired),
                visibleBannerPlatformId = null
            )
        )
        assertEquals(
            null,
            cn.wust.campus.domain.OfflineSyncPolicy.selectedFilterExpiredPlatform(
                activeFilter = "yuketang",
                platforms = listOf(cxConnected, yktExpired),
                visibleBannerPlatformId = "yuketang"
            )
        )
        assertEquals(
            "yuketang",
            cn.wust.campus.domain.OfflineSyncPolicy.selectedFilterExpiredPlatform(
                activeFilter = "yuketang",
                platforms = listOf(cxConnected, yktExpired),
                visibleBannerPlatformId = null
            )?.id
        )
        assertEquals(
            null,
            cn.wust.campus.domain.OfflineSyncPolicy.selectedFilterExpiredPlatform(
                activeFilter = "chaoxing",
                platforms = listOf(cxConnected, yktExpired),
                visibleBannerPlatformId = null
            )
        )

        // 6. Manual refresh feedback when all enabled platforms are already expired
        assertEquals(
            "雨课堂已断开，请重新登录",
            cn.wust.campus.domain.OfflineSyncPolicy.buildSyncAllPlatformsFeedback(
                syncedCount = 0,
                newlyExpiredNames = emptyList(),
                alreadyExpiredEnabledNames = listOf("雨课堂"),
                failedCount = 0
            )
        )
        assertEquals(
            "还没有已登录的学业平台",
            cn.wust.campus.domain.OfflineSyncPolicy.buildSyncAllPlatformsFeedback(
                syncedCount = 0,
                newlyExpiredNames = emptyList(),
                alreadyExpiredEnabledNames = emptyList(),
                failedCount = 0
            )
        )

        // 7. Settings & source guards
        val defaultSettings = cn.wust.campus.data.prefs.AppSettings()
        assertTrue(defaultSettings.dismissedExpiredPlatformIds.isEmpty())

        val root = java.io.File(System.getProperty("user.dir") ?: ".").let { cwd ->
            if (java.io.File(cwd, "src/main").exists()) cwd else java.io.File(cwd, "app")
        }
        val todaySrc = java.io.File(root, "src/main/java/cn/wust/campus/ui/today/TodayScreen.kt").readText()
        assertFalse(
            "TodayScreen must NOT store dismissedExpiredIds in transient local remember state",
            todaySrc.contains("var dismissedExpiredIds by remember")
        )
        assertTrue(
            "TodayScreen must read persisted dismissedExpiredPlatformIds from settings",
            todaySrc.contains("dismissedExpiredPlatformIds")
        )
        assertTrue(
            "TodayScreen must render on-demand expired hint for selected platform filter",
            todaySrc.contains("OfflineSyncPolicy.selectedFilterExpiredPlatform")
        )

        val vmSrc = java.io.File(root, "src/main/java/cn/wust/campus/ui/state/MainViewModel.kt").readText()
        assertTrue(
            "MainViewModel must persist expired banner dismissal",
            vmSrc.contains("fun dismissExpiredPlatformBanner")
        )
        assertTrue(
            "MainViewModel must prune dismissedExpiredPlatformIds on reconnect/disable",
            vmSrc.contains("OfflineSyncPolicy.pruneDismissedExpiredIds")
        )
        assertTrue(
            "MainViewModel.syncAllPlatforms must use OfflineSyncPolicy.buildSyncAllPlatformsFeedback",
            vmSrc.contains("OfflineSyncPolicy.buildSyncAllPlatformsFeedback")
        )
    }

    @Test
    fun learningPlatformCalmBoundaryReminderAndForegroundAutoRefresh_areWiredWithoutMiddleDots() {
        val policy = cn.wust.campus.domain.OfflineSyncPolicy
        val zone = java.time.ZoneId.of("Asia/Shanghai")

        // 1. All calm reminder copy must NOT use middle-dot separators
        for (copy in listOf(
            policy.PROFILE_PLATFORM_SUBTITLE,
            policy.TODAY_PLATFORM_BOUNDARY_NOTE,
            policy.WEB_LOGIN_PLATFORM_HINT,
            policy.AUTO_SYNC_POWER_SAVE_NOTE
        )) {
            assertTrue("Copy must not be blank", copy.isNotBlank())
            assertFalse("Copy must not use middle-dot separator '·': $copy", copy.contains("·"))
        }

        // 2. Foreground stale auto-refresh policy
        val connectedChaoxing = cn.wust.campus.data.db.PlatformAccountEntity(
            id = "chaoxing",
            displayName = "超星学习通",
            shortName = "学习通",
            status = "connected"
        )
        val expiredYuketang = cn.wust.campus.data.db.PlatformAccountEntity(
            id = "yuketang",
            displayName = "雨课堂",
            shortName = "雨课堂",
            status = "expired"
        )
        val unlinkedXigee = cn.wust.campus.data.db.PlatformAccountEntity(
            id = "xigee",
            displayName = "希冀平台",
            shortName = "希冀",
            status = "unlinked"
        )
        val nowMs = java.time.ZonedDateTime.of(2026, 10, 15, 14, 30, 0, 0, zone).toInstant().toEpochMilli()

        // Manual mode never auto-refreshes
        assertFalse(
            policy.shouldAutoRefreshOnResume(
                syncInterval = cn.wust.campus.data.prefs.SyncInterval.MANUAL,
                wifiOnlySync = false,
                isNetworkAvailable = true,
                isUnmeteredNetwork = true,
                enabledLearningPlatforms = setOf("chaoxing"),
                platforms = listOf(connectedChaoxing),
                lastSyncEpochMs = 0L,
                nowMs = nowMs,
                isAlreadySyncingLearningPlatform = false
            )
        )
        // Offline or metered-when-wifi-only never auto-refreshes
        assertFalse(
            policy.shouldAutoRefreshOnResume(
                syncInterval = cn.wust.campus.data.prefs.SyncInterval.THREE_HOURS,
                wifiOnlySync = false,
                isNetworkAvailable = false,
                isUnmeteredNetwork = false,
                enabledLearningPlatforms = setOf("chaoxing"),
                platforms = listOf(connectedChaoxing),
                lastSyncEpochMs = 0L,
                nowMs = nowMs,
                isAlreadySyncingLearningPlatform = false
            )
        )
        assertFalse(
            policy.shouldAutoRefreshOnResume(
                syncInterval = cn.wust.campus.data.prefs.SyncInterval.THREE_HOURS,
                wifiOnlySync = true,
                isNetworkAvailable = true,
                isUnmeteredNetwork = false,
                enabledLearningPlatforms = setOf("chaoxing"),
                platforms = listOf(connectedChaoxing),
                lastSyncEpochMs = 0L,
                nowMs = nowMs,
                isAlreadySyncingLearningPlatform = false
            )
        )
        // Expired/unlinked or disabled platforms never trigger silent auto-refresh
        assertFalse(
            policy.shouldAutoRefreshOnResume(
                syncInterval = cn.wust.campus.data.prefs.SyncInterval.THREE_HOURS,
                wifiOnlySync = false,
                isNetworkAvailable = true,
                isUnmeteredNetwork = true,
                enabledLearningPlatforms = setOf("yuketang", "xigee"),
                platforms = listOf(expiredYuketang, unlinkedXigee),
                lastSyncEpochMs = 0L,
                nowMs = nowMs,
                isAlreadySyncingLearningPlatform = false
            )
        )
        assertFalse(
            policy.shouldAutoRefreshOnResume(
                syncInterval = cn.wust.campus.data.prefs.SyncInterval.THREE_HOURS,
                wifiOnlySync = false,
                isNetworkAvailable = true,
                isUnmeteredNetwork = true,
                enabledLearningPlatforms = emptySet(),
                platforms = listOf(connectedChaoxing),
                lastSyncEpochMs = 0L,
                nowMs = nowMs,
                isAlreadySyncingLearningPlatform = false
            )
        )
        // Recently synced (<30 min) or already syncing must skip
        assertFalse(
            policy.shouldAutoRefreshOnResume(
                syncInterval = cn.wust.campus.data.prefs.SyncInterval.THREE_HOURS,
                wifiOnlySync = false,
                isNetworkAvailable = true,
                isUnmeteredNetwork = true,
                enabledLearningPlatforms = setOf("chaoxing"),
                platforms = listOf(connectedChaoxing),
                lastSyncEpochMs = nowMs - 15L * 60_000L,
                nowMs = nowMs,
                isAlreadySyncingLearningPlatform = false
            )
        )
        assertFalse(
            policy.shouldAutoRefreshOnResume(
                syncInterval = cn.wust.campus.data.prefs.SyncInterval.THREE_HOURS,
                wifiOnlySync = false,
                isNetworkAvailable = true,
                isUnmeteredNetwork = true,
                enabledLearningPlatforms = setOf("chaoxing"),
                platforms = listOf(connectedChaoxing),
                lastSyncEpochMs = nowMs - 45L * 60_000L,
                nowMs = nowMs,
                isAlreadySyncingLearningPlatform = true
            )
        )
        // Stale (>=30 min) with connected enabled platform and matching network triggers silent refresh
        assertTrue(
            policy.shouldAutoRefreshOnResume(
                syncInterval = cn.wust.campus.data.prefs.SyncInterval.THREE_HOURS,
                wifiOnlySync = true,
                isNetworkAvailable = true,
                isUnmeteredNetwork = true,
                enabledLearningPlatforms = setOf("chaoxing"),
                platforms = listOf(connectedChaoxing),
                lastSyncEpochMs = nowMs - 35L * 60_000L,
                nowMs = nowMs,
                isAlreadySyncingLearningPlatform = false
            )
        )

        // 3. Calm Today footer formatting (no middle dots)
        assertEquals(
            null,
            policy.resolveTodaySyncFooter(
                activeFilter = "manual",
                enabledLearningPlatforms = setOf("chaoxing"),
                platforms = listOf(connectedChaoxing),
                tasks = emptyList(),
                lastPlatformSyncEpochMs = nowMs - 60_000L,
                legacyLastSyncText = "14:29 已同步",
                nowMs = nowMs,
                zoneId = zone
            )
        )
        assertEquals(
            null,
            policy.resolveTodaySyncFooter(
                activeFilter = "all",
                enabledLearningPlatforms = setOf("chaoxing"),
                platforms = listOf(unlinkedXigee),
                tasks = emptyList(),
                lastPlatformSyncEpochMs = 0L,
                legacyLastSyncText = "未同步",
                nowMs = nowMs,
                zoneId = zone
            )
        )

        val freshJustNow = policy.resolveTodaySyncFooter(
            activeFilter = "all",
            enabledLearningPlatforms = setOf("chaoxing"),
            platforms = listOf(connectedChaoxing),
            tasks = emptyList(),
            lastPlatformSyncEpochMs = nowMs - 20_000L,
            legacyLastSyncText = "未同步",
            nowMs = nowMs,
            zoneId = zone
        )!!
        assertEquals("刚刚已同步", freshJustNow.syncTimeLine)
        assertFalse(freshJustNow.isStale)
        assertFalse(freshJustNow.syncTimeLine!!.contains("·"))
        assertFalse(freshJustNow.boundaryNote.contains("·"))

        val freshSameDay = policy.resolveTodaySyncFooter(
            activeFilter = "all",
            enabledLearningPlatforms = setOf("chaoxing"),
            platforms = listOf(connectedChaoxing),
            tasks = emptyList(),
            lastPlatformSyncEpochMs = nowMs - 2L * 3_600_000L,
            legacyLastSyncText = "未同步",
            nowMs = nowMs,
            zoneId = zone
        )!!
        assertEquals("今天 12:30 同步", freshSameDay.syncTimeLine)
        assertFalse(freshSameDay.isStale)

        val staleHours = policy.resolveTodaySyncFooter(
            activeFilter = "all",
            enabledLearningPlatforms = setOf("chaoxing"),
            platforms = listOf(connectedChaoxing),
            tasks = emptyList(),
            lastPlatformSyncEpochMs = nowMs - 14L * 3_600_000L,
            legacyLastSyncText = "未同步",
            nowMs = nowMs,
            zoneId = zone
        )!!
        assertTrue(staleHours.isStale)
        assertEquals("距上次同步已超过 14 小时，点右上角可刷新", staleHours.syncTimeLine)
        assertFalse(staleHours.syncTimeLine!!.contains("·"))

        val staleDays = policy.resolveTodaySyncFooter(
            activeFilter = "all",
            enabledLearningPlatforms = setOf("chaoxing"),
            platforms = listOf(connectedChaoxing),
            tasks = emptyList(),
            lastPlatformSyncEpochMs = nowMs - 50L * 3_600_000L,
            legacyLastSyncText = "未同步",
            nowMs = nowMs,
            zoneId = zone
        )!!
        assertTrue(staleDays.isStale)
        assertEquals("上次同步已是 2 天前，点右上角可刷新", staleDays.syncTimeLine)
        assertFalse(staleDays.syncTimeLine!!.contains("·"))

        val legacyFallback = policy.resolveTodaySyncFooter(
            activeFilter = "all",
            enabledLearningPlatforms = setOf("chaoxing"),
            platforms = listOf(connectedChaoxing),
            tasks = emptyList(),
            lastPlatformSyncEpochMs = 0L,
            legacyLastSyncText = "10:15 已同步",
            nowMs = nowMs,
            zoneId = zone
        )!!
        assertEquals("上次同步：10:15 已同步", legacyFallback.syncTimeLine)
        assertFalse(legacyFallback.isStale)

        // 4. Legacy AppSettings JSON upgrades cleanly and backup does not leak sync epoch
        val lenientJson = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }
        val decoded = lenientJson.decodeFromString(
            cn.wust.campus.data.prefs.AppSettings.serializer(),
            """{"wifiOnlySync": true}"""
        )
        assertTrue(decoded.wifiOnlySync)
        assertEquals(0L, decoded.lastPlatformSyncEpochMs)

        // 5. Source wiring guards
        val root = java.io.File(System.getProperty("user.dir") ?: ".").let { cwd ->
            if (java.io.File(cwd, "src/main").exists()) cwd else java.io.File(cwd, "app")
        }
        val policySrc = java.io.File(root, "src/main/java/cn/wust/campus/domain/OfflineSyncPolicy.kt").readText()
        val profileSrc = java.io.File(root, "src/main/java/cn/wust/campus/ui/profile/ProfileScreen.kt").readText()
        val todaySrc = java.io.File(root, "src/main/java/cn/wust/campus/ui/today/TodayScreen.kt").readText()
        val settingsScreenSrc = java.io.File(root, "src/main/java/cn/wust/campus/ui/profile/AppSettingsScreen.kt").readText()
        val vmSrc = java.io.File(root, "src/main/java/cn/wust/campus/ui/state/MainViewModel.kt").readText()
        val syncMgrSrc = java.io.File(root, "src/main/java/cn/wust/campus/platforms/PlatformSyncManager.kt").readText()

        assertTrue(
            "OfflineSyncPolicy must define PROFILE_PLATFORM_SUBTITLE",
            policySrc.contains("PROFILE_PLATFORM_SUBTITLE")
        )
        assertTrue(
            "OfflineSyncPolicy must define TODAY_PLATFORM_BOUNDARY_NOTE",
            policySrc.contains("TODAY_PLATFORM_BOUNDARY_NOTE")
        )
        assertTrue(
            "OfflineSyncPolicy must define shouldAutoRefreshOnResume",
            policySrc.contains("fun shouldAutoRefreshOnResume")
        )
        assertTrue(
            "OfflineSyncPolicy must define resolveTodaySyncFooter",
            policySrc.contains("fun resolveTodaySyncFooter")
        )
        assertTrue(
            "ProfileScreen must show calm learning-platform subtitle from OfflineSyncPolicy",
            profileSrc.contains("OfflineSyncPolicy.PROFILE_PLATFORM_SUBTITLE")
        )
        assertTrue(
            "TodayScreen must render calm platform sync footer via OfflineSyncPolicy",
            todaySrc.contains("OfflineSyncPolicy.resolveTodaySyncFooter")
        )
        assertTrue(
            "AppSettingsScreen must explain power-save sync delay via OfflineSyncPolicy",
            settingsScreenSrc.contains("OfflineSyncPolicy.AUTO_SYNC_POWER_SAVE_NOTE")
        )
        assertTrue(
            "MainViewModel web login hint must use OfflineSyncPolicy.WEB_LOGIN_PLATFORM_HINT",
            vmSrc.contains("OfflineSyncPolicy.WEB_LOGIN_PLATFORM_HINT")
        )
        assertTrue(
            "MainViewModel.onAppResumed must trigger stale foreground refresh via OfflineSyncPolicy.shouldAutoRefreshOnResume",
            vmSrc.contains("OfflineSyncPolicy.shouldAutoRefreshOnResume")
        )
        assertTrue(
            "PlatformSyncManager must persist lastPlatformSyncEpochMs on successful sync",
            syncMgrSrc.contains("lastPlatformSyncEpochMs")
        )
    }
}
