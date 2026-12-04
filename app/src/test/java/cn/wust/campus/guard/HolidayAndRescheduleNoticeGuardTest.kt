package cn.wust.campus.guard

import cn.wust.campus.data.backup.IcsExporter
import cn.wust.campus.data.db.CourseEntity
import cn.wust.campus.data.db.CourseTableEntity
import cn.wust.campus.data.db.CourseWeekEntity
import cn.wust.campus.data.db.CourseWithWeeks
import cn.wust.campus.data.db.HolidayRuleEntity
import cn.wust.campus.data.prefs.WustCampusPresets
import cn.wust.campus.domain.DailyAgendaResolver
import cn.wust.campus.domain.DayTweakMode
import cn.wust.campus.domain.HolidayNoticeParser
import cn.wust.campus.domain.HolidayRangeGrouper
import cn.wust.campus.domain.ScheduleTweakEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

class HolidayAndRescheduleNoticeGuardTest {

    private fun repoRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".").canonicalFile
        while (!File(dir, "settings.gradle.kts").exists()) {
            dir = dir.parentFile ?: break
        }
        return dir
    }

    private fun syntheticCourse(
        id: String,
        name: String,
        day: Int,
        start: Int,
        span: Int,
        weeks: List<Int>,
        location: String = "教一楼201"
    ): CourseWithWeeks = CourseWithWeeks(
        course = CourseEntity(
            id = id,
            tableId = "t_fall",
            name = name,
            teacher = "张老师",
            location = location,
            dayOfWeek = day,
            startSection = start,
            sectionSpan = span
        ),
        weeks = weeks.map { CourseWeekEntity(id, it) },
        bindings = emptyList()
    )

    private fun applyPlan(
        courses: List<CourseWithWeeks>,
        plan: cn.wust.campus.domain.CourseMutationPlan
    ): List<CourseWithWeeks> {
        val map = courses.associateBy { it.course.id }.toMutableMap()
        plan.deleteCourseIds.forEach { map.remove(it) }
        plan.upsertCourses.forEach { (entity, weeks) ->
            map[entity.id] = CourseWithWeeks(
                course = entity,
                weeks = weeks.distinct().sorted().map { CourseWeekEntity(entity.id, it) },
                bindings = map[entity.id]?.bindings.orEmpty()
            )
        }
        return map.values.sortedBy { it.course.id }
    }

    @Test
    fun midAutumnAndNationalDayNotice_parsesRangesAndCrossWeekMakeups_preservingWeekendOnlineCourses() {
        val notice = """
            全校各教学单位、各位老师和同学：

            根据学校安排， 2026年中秋节、国庆节放假安排通知如下：

            中秋节：2026年9月25日（星期五）放假1天，9月26日（星期六）、9月27日（星期日）上班、上课。

            国庆节：2026年10月1日（星期四）至10月10日（星期六）放假调休，共10天。9月20日（星期日）、10月11日（星期日）上班、上课。

            9月25日，10月1日至10月10日的课程停课。9月20日补原10月6日（第6周星期二）的课程，9月26日补原10月7日（第6周星期三）的课程，9月27日补原10月8日（第6周星期四）的课程，10月11日补原10月9日（第6周星期五）的课程。
        """.trimIndent()

        val semesterStart = "2026-08-31" // 第 1 周周一
        val totalWeeks = 22
        val initialCourses = listOf(
            // 周一 5-6 节（3-10 周）-> 10月5日（第6周周一）有课，应停课
            syntheticCourse("c_mon", "信号与系统", day = 1, start = 5, span = 2, weeks = (3..10).toList()),
            // 周二 1-2 & 3-4 节（4-13 周）-> 第3周无课，但第6周（10月6日）有2门课！调至9月20日（第3周周日）必须生效
            syntheticCourse("c_tue_1", "计算机组成", day = 2, start = 1, span = 2, weeks = (4..15).toList()),
            syntheticCourse("c_tue_2", "数据结构", day = 2, start = 3, span = 2, weeks = (4..13).toList()),
            // 周三 1-2 节（12-18 周）-> 第6周（10月7日）无课！9月26日补课应识别为原日无课跳过
            syntheticCourse("c_wed_late", "编译原理", day = 3, start = 1, span = 2, weeks = (12..18).toList()),
            // 周四 1-2 节（7-18 周）-> 第6周（10月8日）无课！9月27日补课应跳过，绝不清空周日网课
            syntheticCourse("c_thu_late", "算法设计", day = 4, start = 1, span = 2, weeks = (7..18).toList()),
            // 周五 1-2 & 3-4 节（4-12 周）-> 9月25日、10月2日停课，10月9日（第6周周五）调至10月11日（第6周周日）
            syntheticCourse("c_fri_1", "计算机组成", day = 5, start = 1, span = 2, weeks = (4..12).toList()),
            syntheticCourse("c_fri_2", "数据结构", day = 5, start = 3, span = 2, weeks = (4..12).toList()),
            // 周日第 12 节网课（1-15 周）-> 9月20日、9月27日、10月11日均必须保留，不可被补课覆盖误删！
            syntheticCourse("c_sun_mooc", "安全教育网课", day = 7, start = 12, span = 1, weeks = (1..15).toList(), location = "在线平台")
        )

        val parsed = HolidayNoticeParser.parseAndResolve(
            rawText = notice,
            semesterStartDate = semesterStart,
            totalWeeks = totalWeeks,
            courses = initialCourses,
            existingTweaks = emptyList()
        )

        // 1. 放假停课区间：9月25日（中秋节 1天）+ 10月1日~10月10日（国庆节 10天），且不含 9/20, 9/26, 9/27, 10/11
        assertEquals(2, parsed.restRanges.size)
        assertEquals(LocalDate.of(2026, 9, 25), parsed.restRanges[0].startDate)
        assertEquals(LocalDate.of(2026, 9, 25), parsed.restRanges[0].endDate)
        assertEquals("中秋节", parsed.restRanges[0].name)
        assertEquals(LocalDate.of(2026, 10, 1), parsed.restRanges[1].startDate)
        assertEquals(LocalDate.of(2026, 10, 10), parsed.restRanges[1].endDate)
        assertEquals("国庆节", parsed.restRanges[1].name)

        val expandedHolidays = parsed.restRanges.flatMap { range ->
            HolidayRangeGrouper.expandRestRange(range.startDate, range.endDate, range.name)
        }
        assertEquals(11, expandedHolidays.size)
        val restDateStrings = expandedHolidays.map { it.date }.toSet()
        assertFalse("9月20日补课日不得误标为放假", "2026-09-20" in restDateStrings)
        assertFalse("9月26日补课日不得误标为放假", "2026-09-26" in restDateStrings)
        assertFalse("9月27日补课日不得误标为放假", "2026-09-27" in restDateStrings)
        assertFalse("10月11日补课日不得误标为放假", "2026-10-11" in restDateStrings)

        // 2. 4 组调休补课方向与课程数校验
        assertEquals(4, parsed.makeups.size)
        // (a) 10月6日(W6 Tue) -> 9月20日(W3 Sun): 2 门课
        assertEquals(LocalDate.of(2026, 10, 6), parsed.makeups[0].fromDate)
        assertEquals(LocalDate.of(2026, 9, 20), parsed.makeups[0].toDate)
        assertEquals(6 to 2, parsed.makeups[0].fromWeek to parsed.makeups[0].fromDayOfWeek)
        assertEquals(3 to 7, parsed.makeups[0].toWeek to parsed.makeups[0].toDayOfWeek)
        assertEquals(2, parsed.makeups[0].sourceCourseNames.size)
        assertTrue(parsed.makeups[0].isActionable)

        // (b) 10月7日(W6 Wed) -> 9月26日(W4 Sat): 0 门课 -> 自动跳过
        assertEquals(LocalDate.of(2026, 10, 7), parsed.makeups[1].fromDate)
        assertEquals(LocalDate.of(2026, 9, 26), parsed.makeups[1].toDate)
        assertEquals(0, parsed.makeups[1].sourceCourseNames.size)
        assertFalse("原日期无课时不应生成无效覆盖调课", parsed.makeups[1].isActionable)

        // (c) 10月8日(W6 Thu) -> 9月27日(W4 Sun): 0 门课 -> 自动跳过
        assertEquals(LocalDate.of(2026, 10, 8), parsed.makeups[2].fromDate)
        assertEquals(LocalDate.of(2026, 9, 27), parsed.makeups[2].toDate)
        assertEquals(0, parsed.makeups[2].sourceCourseNames.size)
        assertFalse("原日期无课时不应误删目标日网课", parsed.makeups[2].isActionable)

        // (d) 10月9日(W6 Fri) -> 10月11日(W6 Sun): 2 门课
        assertEquals(LocalDate.of(2026, 10, 9), parsed.makeups[3].fromDate)
        assertEquals(LocalDate.of(2026, 10, 11), parsed.makeups[3].toDate)
        assertEquals(2, parsed.makeups[3].sourceCourseNames.size)
        assertTrue(parsed.makeups[3].isActionable)

        // 3. 逐条按 MERGE 应用可执行的补课调动，验证每日最终课表（含今日/小组件共用 DailyAgendaResolver）
        var workingCourses = initialCourses
        val appliedTweaks = mutableListOf<cn.wust.campus.data.db.ScheduleTweakEntity>()
        var seq = 0
        for (m in parsed.makeups.filter { it.isActionable }) {
            val plan = ScheduleTweakEngine.planDayTweak(
                mode = DayTweakMode.MERGE,
                tableId = "t_fall",
                courses = workingCourses,
                fromWeek = m.fromWeek!!,
                fromDayOfWeek = m.fromDayOfWeek!!,
                toWeek = m.toWeek!!,
                toDayOfWeek = m.toDayOfWeek!!,
                fromDateLabel = m.fromLabel,
                toDateLabel = m.toLabel,
                newCourseIdProvider = { "c_mk_${++seq}" },
                newTweakId = "tw_mk_$seq",
                nowMs = 1000L + seq
            )
            assertNotNull(plan)
            workingCourses = applyPlan(workingCourses, plan!!)
            appliedTweaks += plan.upsertTweak!!
        }

        // 验证 9月20日（第3周周日）：既有 10月6日 移来的 2 门课，又保留了第 12 节网课！
        val sep20 = DailyAgendaResolver.resolveDayAgenda(
            date = LocalDate.of(2026, 9, 20),
            semesterStartDate = semesterStart,
            totalWeeks = totalWeeks,
            courses = workingCourses,
            holidays = expandedHolidays
        )
        assertEquals(listOf("计算机组成", "数据结构", "安全教育网课"), sep20.courses.map { it.course.name })

        // 验证 9月25日（中秋节放假）：全天 0 门课
        val sep25 = DailyAgendaResolver.resolveDayAgenda(
            date = LocalDate.of(2026, 9, 25),
            semesterStartDate = semesterStart,
            totalWeeks = totalWeeks,
            courses = workingCourses,
            holidays = expandedHolidays
        )
        assertTrue(sep25.isRestDay)
        assertTrue(sep25.courses.isEmpty())

        // 验证 9月27日（第4周周日，补无课的10月8日）：周日网课完好无损！
        val sep27 = DailyAgendaResolver.resolveDayAgenda(
            date = LocalDate.of(2026, 9, 27),
            semesterStartDate = semesterStart,
            totalWeeks = totalWeeks,
            courses = workingCourses,
            holidays = expandedHolidays
        )
        assertEquals(listOf("安全教育网课"), sep27.courses.map { it.course.name })

        // 验证 10月2日、10月5日、10月6日、10月9日（国庆停课期）：全部 0 门课
        for (d in listOf(
            LocalDate.of(2026, 10, 2),
            LocalDate.of(2026, 10, 5),
            LocalDate.of(2026, 10, 6),
            LocalDate.of(2026, 10, 9)
        )) {
            val res = DailyAgendaResolver.resolveDayAgenda(d, semesterStart, totalWeeks, workingCourses, expandedHolidays)
            assertTrue("$d 应为放假停课日", res.isRestDay)
            assertTrue("$d 不应再展示课程", res.courses.isEmpty())
        }

        // 验证 10月11日（第6周周日）：10月9日移来的 2 门课 + 周日网课
        val oct11 = DailyAgendaResolver.resolveDayAgenda(
            date = LocalDate.of(2026, 10, 11),
            semesterStartDate = semesterStart,
            totalWeeks = totalWeeks,
            courses = workingCourses,
            holidays = expandedHolidays
        )
        assertEquals(listOf("计算机组成", "数据结构", "安全教育网课"), oct11.courses.map { it.course.name })

        // 验证课表列头「补」角标目标槽位
        val makeupSlots = ScheduleTweakEngine.collectMakeupTargetSlots(appliedTweaks)
        assertEquals(setOf(3 to 7, 6 to 7), makeupSlots)

        // 验证区间聚合器：11 条单日规则聚合为 2 个区间卡片（中秋节 1 天 + 国庆节 10 天）
        val grouped = HolidayRangeGrouper.groupRules(expandedHolidays, semesterStart, totalWeeks)
        assertEquals(2, grouped.size)
        assertEquals(1, grouped[0].dayCount)
        assertEquals(10, grouped[1].dayCount)
        assertEquals("2026-10-01", grouped[1].startDate)
        assertEquals("2026-10-10", grouped[1].endDate)
    }

    @Test
    fun alternativeNoticePhrasings_andCrossYearNewYear_parseAccurately() {
        val mayNotice = "五一劳动节：5月1日至5月5日放假调休，共5天。4月26日（星期日）上5月4日（星期一）的课，原5月5日（星期二）的课程调至5月9日（星期六）。"
        val mayParsed = HolidayNoticeParser.parseAndResolve(
            rawText = mayNotice,
            semesterStartDate = "2026-03-02",
            totalWeeks = 20,
            courses = emptyList(),
            existingTweaks = emptyList()
        )
        assertEquals(1, mayParsed.restRanges.size)
        assertEquals(LocalDate.of(2026, 5, 1), mayParsed.restRanges[0].startDate)
        assertEquals(LocalDate.of(2026, 5, 5), mayParsed.restRanges[0].endDate)
        assertEquals(2, mayParsed.makeups.size)
        assertEquals(LocalDate.of(2026, 5, 4) to LocalDate.of(2026, 4, 26), mayParsed.makeups[0].fromDate to mayParsed.makeups[0].toDate)
        assertEquals(LocalDate.of(2026, 5, 5) to LocalDate.of(2026, 5, 9), mayParsed.makeups[1].fromDate to mayParsed.makeups[1].toDate)

        // 秋季学期跨年元旦（2026-08-31 开学，通知写 1月1日至1月3日放假停课 -> 自动推断为 2027 年）
        val nyNotice = "元旦：1月1日至1月3日放假停课。"
        val nyParsed = HolidayNoticeParser.parseAndResolve(
            rawText = nyNotice,
            semesterStartDate = "2026-08-31",
            totalWeeks = 22,
            courses = emptyList(),
            existingTweaks = emptyList()
        )
        assertEquals(1, nyParsed.restRanges.size)
        assertEquals(LocalDate.of(2027, 1, 1), nyParsed.restRanges[0].startDate)
        assertEquals(LocalDate.of(2027, 1, 3), nyParsed.restRanges[0].endDate)
    }

    @Test
    fun replayTweaksOnSyncedCourses_preservesDayMoveSingleMoveAndCancelAcrossPortalResync() {
        val basePairs = listOf(
            CourseEntity("wust_2_1_aaa", "t_fall", "计算机组成", "张老师", "教三211", 2, 1, 2) to listOf(4, 5, 6, 7),
            CourseEntity("wust_5_3_bbb", "t_fall", "数据结构", "王老师", "教三111", 5, 3, 2) to listOf(4, 5, 6, 7),
            CourseEntity("wust_1_5_ccc", "t_fall", "信号与系统", "李老师", "教一102", 1, 5, 2) to listOf(4, 5, 6)
        )
        var courses = basePairs.map { (c, w) -> CourseWithWeeks(c, w.map { CourseWeekEntity(c.id, it) }, emptyList()) }

        // 1. 整天调课：第 6 周周二 -> 第 3 周周日
        val dayPlan = ScheduleTweakEngine.planDayTweak(
            mode = DayTweakMode.MERGE,
            tableId = "t_fall",
            courses = courses,
            fromWeek = 6,
            fromDayOfWeek = 2,
            toWeek = 3,
            toDayOfWeek = 7,
            fromDateLabel = "10月6日 周二",
            toDateLabel = "9月20日 周日",
            newCourseIdProvider = { "c_day_split_1" },
            newTweakId = "tw_day_1",
            nowMs = 100L
        )!!
        courses = applyPlan(courses, dayPlan)

        // 2. 单课调课：第 5 周周五 3-4 -> 第 5 周周六 7-8
        val singleMovePlan = ScheduleTweakEngine.planSingleCourseMove(
            original = courses.first { it.course.id == "wust_5_3_bbb" },
            existingTweak = null,
            fromWeek = 5,
            targetWeek = 5,
            targetDayOfWeek = 6,
            targetStartSection = 7,
            targetSectionSpan = 2,
            targetLocation = "教二305",
            targetTeacher = "王老师",
            newCourseId = "c_single_1",
            newTweakId = "tw_single_1",
            nowMs = 200L
        )
        courses = applyPlan(courses, singleMovePlan)

        // 3. 单周停课：第 4 周周一停课
        val cancelPlan = ScheduleTweakEngine.planSingleCourseCancel(
            original = courses.first { it.course.id == "wust_1_5_ccc" },
            existingTweak = null,
            targetWeek = 4,
            newTweakId = "tw_cancel_1",
            nowMs = 300L
        )
        courses = applyPlan(courses, cancelPlan)

        val savedTweaks = listOf(dayPlan.upsertTweak!!, singleMovePlan.upsertTweak!!, cancelPlan.upsertTweak!!)

        // 模拟用户在 10 月点击「更新教务」重新拉回原始未调课的教务课表 basePairs
        val replayed = ScheduleTweakEngine.replayTweaksOnSyncedCourses(
            tableId = "t_fall",
            syncedItems = basePairs,
            oldTweaks = savedTweaks
        )

        assertEquals("3 条用户调课记录均应完整保留", 3, replayed.tweaks.size)
        val byId = replayed.courses.associateBy { it.first.id }
        assertEquals(listOf(4, 5, 7), byId["wust_2_1_aaa"]?.second)
        assertTrue(replayed.courses.any { it.first.dayOfWeek == 7 && it.second == listOf(3) && it.first.name == "计算机组成" })
        assertEquals(listOf(4, 6, 7), byId["wust_5_3_bbb"]?.second)
        assertEquals(6, byId["c_single_1"]?.first?.dayOfWeek)
        assertEquals(listOf(5), byId["c_single_1"]?.second)
        assertEquals(listOf(5, 6), byId["wust_1_5_ccc"]?.second)
    }

    @Test
    fun icsExporter_skipsRestDaysAndExportsMovedMakeupCourses() {
        val table = CourseTableEntity(
            id = "t_fall",
            name = "测试课表",
            semesterStartDate = "2026-08-31",
            totalWeeks = 22
        )
        val periods = WustCampusPresets.periodsFor(WustCampusPresets.HUANGJIAHU)
        val courses = listOf(
            // 周五课程（第4周=9月25日放假，第5周=10月2日放假，第7周=10月16日正常上课）
            syntheticCourse("c_fri", "数据结构", day = 5, start = 1, span = 2, weeks = listOf(4, 5, 7)),
            // 已调至第 3 周周日（9月20日）的补课课程
            syntheticCourse("c_sun_mk", "计算机组成", day = 7, start = 1, span = 2, weeks = listOf(3))
        )
        val holidays = listOf(
            HolidayRuleEntity("h_0925", "2026-09-25", "rest", "中秋节", null),
            HolidayRuleEntity("h_1002", "2026-10-02", "rest", "国庆节", null)
        )

        val ics = IcsExporter.buildIcs(table, periods, courses, holidays)
        assertFalse("中秋放假日 20260925 不应导出上课日历事件", ics.contains("20260925T"))
        assertFalse("国庆放假日 20261002 不应导出上课日历事件", ics.contains("20261002T"))
        assertTrue("9月20日补课事件应正常导出", ics.contains("20260920T082000"))
        assertTrue("正常上课日 10月16日 应正常导出", ics.contains("20261016T082000"))
    }

    @Test
    fun uiAndDao_wireRangeHolidaysNoticeImportDefaultMergeAnd22WeekPicker() {
        val root = repoRoot()
        val daoSrc = File(root, "app/src/main/java/cn/wust/campus/data/db/Daos.kt").readText()
        val settingsSrc = File(root, "app/src/main/java/cn/wust/campus/ui/profile/ScheduleSettingsScreen.kt").readText()
        val schedSrc = File(root, "app/src/main/java/cn/wust/campus/ui/schedule/ScheduleScreen.kt").readText()

        val preserverSrc = File(root, "app/src/main/java/cn/wust/campus/domain/CourseTermFilter.kt").readText()

        assertTrue(
            "replaceTableCoursesPreservingBindings 必须通过 mergeSyncedSchedulePreservingUserState 重放保留已有调课记录",
            daoSrc.contains("mergeSyncedSchedulePreservingUserState") &&
                preserverSrc.contains("replayTweaksOnSyncedCourses")
        )
        assertTrue(
            "按天调课默认应采用 MERGE 模式避免误清空周末网课",
            settingsSrc.contains("mutableStateOf(DayTweakMode.MERGE)")
        )
        assertTrue(
            "课表调课设置页应支持智能识别放假调休通知",
            settingsSrc.contains("HolidayNoticeParser")
        )
        assertTrue(
            "课表调课设置页应支持连续多天放假区间聚合管理",
            settingsSrc.contains("HolidayRangeGrouper")
        )
        assertTrue(
            "WeekPickerSheet 应适配 22 周完整展示",
            schedSrc.contains("private fun WeekPickerSheet") && schedSrc.contains("heightIn(")
        )
    }
}
