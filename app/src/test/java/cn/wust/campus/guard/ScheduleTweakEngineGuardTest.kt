package cn.wust.campus.guard

import cn.wust.campus.data.db.CourseEntity
import cn.wust.campus.data.db.CourseWeekEntity
import cn.wust.campus.data.db.CourseWithWeeks
import cn.wust.campus.domain.DayTweakMode
import cn.wust.campus.domain.ScheduleDateUtils
import cn.wust.campus.domain.ScheduleTweakEngine
import cn.wust.campus.domain.TweakKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

class ScheduleTweakEngineGuardTest {

    private fun repoRoot(): File {
        var dir = File(System.getProperty("user.dir") ?: ".").canonicalFile
        while (!File(dir, "settings.gradle.kts").exists()) {
            dir = dir.parentFile ?: break
        }
        return dir
    }

    private fun course(
        id: String,
        name: String,
        day: Int,
        start: Int,
        span: Int,
        weeks: List<Int>,
        location: String = "主楼306",
        teacher: String = "李老师"
    ): CourseWithWeeks = CourseWithWeeks(
        course = CourseEntity(
            id = id,
            tableId = "t1",
            name = name,
            teacher = teacher,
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
    fun singleCourseMove_edit_andRevert_preserveOriginalWithoutOrphans() {
        val orig = course("c1", "药剂学", day = 1, start = 5, span = 2, weeks = listOf(6, 7, 8, 9, 10, 11, 12))
        var state = listOf(orig)

        // 1. 跨周调课：第 10 周周一 5-6 -> 第 11 周周五 7-8 教一302
        val movePlan = ScheduleTweakEngine.planSingleCourseMove(
            original = orig,
            existingTweak = null,
            fromWeek = 10,
            targetWeek = 11,
            targetDayOfWeek = 5,
            targetStartSection = 7,
            targetSectionSpan = 2,
            targetLocation = "教一302",
            targetTeacher = "李老师",
            newCourseId = "c_tweak_1",
            newTweakId = "tw_1",
            nowMs = 1000L
        )
        state = applyPlan(state, movePlan)
        val tweak1 = movePlan.upsertTweak!!
        assertEquals(TweakKind.SINGLE_MOVE.id, tweak1.kind)
        assertEquals("c1", tweak1.originCourseId)
        assertEquals("c_tweak_1", tweak1.tweakedCourseId)
        assertEquals(10, tweak1.fromWeek)
        assertEquals(11, tweak1.toWeek)
        assertEquals(listOf(6, 7, 8, 9, 11, 12), state.first { it.course.id == "c1" }.weekNumbers)
        val tweakedCourse = state.first { it.course.id == "c_tweak_1" }
        assertEquals(listOf(11), tweakedCourse.weekNumbers)
        assertEquals(5, tweakedCourse.course.dayOfWeek)
        assertEquals(7, tweakedCourse.course.startSection)
        assertEquals("教一302", tweakedCourse.course.location)

        // 2. 调完后再修改：改到第 12 周周六 3-4 教四4102（原地更新，不产生多余碎片课）
        val editPlan = ScheduleTweakEngine.planSingleCourseMove(
            original = tweakedCourse,
            existingTweak = tweak1,
            fromWeek = 10,
            targetWeek = 12,
            targetDayOfWeek = 6,
            targetStartSection = 3,
            targetSectionSpan = 2,
            targetLocation = "教四4102",
            targetTeacher = "王老师",
            newCourseId = "c_tweak_should_not_be_used",
            newTweakId = "tw_should_not_be_used",
            nowMs = 2000L
        )
        state = applyPlan(state, editPlan)
        assertEquals(2, state.size)
        val tweak2 = editPlan.upsertTweak!!
        assertEquals("tw_1", tweak2.id)
        assertEquals("c_tweak_1", tweak2.tweakedCourseId)
        assertEquals(12, tweak2.toWeek)
        assertEquals(6, tweak2.toDayOfWeek)
        assertEquals("教四4102", state.first { it.course.id == "c_tweak_1" }.course.location)

        // 3. 一键还原：删除 c_tweak_1，把第 10 周无损合并回 c1
        val revertPlan = ScheduleTweakEngine.planRevertTweak(tweak2, state)
        state = applyPlan(state, revertPlan)
        assertEquals(1, state.size)
        assertEquals(listOf(6, 7, 8, 9, 10, 11, 12), state.first().weekNumbers)
        assertEquals(listOf("tw_1"), revertPlan.deleteTweakIds)
    }

    @Test
    fun singleCourseMove_editingBackToOriginalSchedule_autoRevertsCleanly() {
        val orig = course("c1", "高等数学", day = 2, start = 1, span = 2, weeks = listOf(1, 2, 3), location = "主楼306")
        val movePlan = ScheduleTweakEngine.planSingleCourseMove(
            original = orig,
            existingTweak = null,
            fromWeek = 2,
            targetWeek = 2,
            targetDayOfWeek = 4,
            targetStartSection = 5,
            targetSectionSpan = 2,
            targetLocation = "教二201",
            targetTeacher = "李老师",
            newCourseId = "c_tw",
            newTweakId = "tw_auto",
            nowMs = 100L
        )
        val afterMove = applyPlan(listOf(orig), movePlan)
        val tweak = movePlan.upsertTweak!!

        val backToOrigin = ScheduleTweakEngine.planSingleCourseMove(
            original = afterMove.first { it.course.id == "c_tw" },
            existingTweak = tweak,
            fromWeek = 2,
            targetWeek = 2,
            targetDayOfWeek = 2,
            targetStartSection = 1,
            targetSectionSpan = 2,
            targetLocation = "主楼306",
            targetTeacher = "李老师",
            newCourseId = "unused",
            newTweakId = "unused",
            nowMs = 200L,
            allCourses = afterMove
        )
        val finalState = applyPlan(afterMove, backToOrigin)
        assertNull("改回原时间后应自动清除调课记录", backToOrigin.upsertTweak)
        assertEquals(listOf("tw_auto"), backToOrigin.deleteTweakIds)
        assertEquals(1, finalState.size)
        assertEquals(listOf(1, 2, 3), finalState.first().weekNumbers)
    }

    @Test
    fun singleWeekCourse_movesInPlace_andSingleWeekCancelRestoresCleanly() {
        val oneWeek = course("c_only", "专题讲座", day = 3, start = 9, span = 2, weeks = listOf(8), location = "报告厅")
        val movePlan = ScheduleTweakEngine.planSingleCourseMove(
            original = oneWeek,
            existingTweak = null,
            fromWeek = 8,
            targetWeek = 9,
            targetDayOfWeek = 5,
            targetStartSection = 7,
            targetSectionSpan = 2,
            targetLocation = "教一101",
            targetTeacher = "李老师",
            newCourseId = "unused",
            newTweakId = "tw_one",
            nowMs = 100L
        )
        val movedState = applyPlan(listOf(oneWeek), movePlan)
        val tw = movePlan.upsertTweak!!
        assertEquals("c_only", tw.tweakedCourseId)
        assertEquals(1, movedState.size)
        assertEquals(listOf(9), movedState.first().weekNumbers)
        assertEquals(5, movedState.first().course.dayOfWeek)

        val reverted = applyPlan(movedState, ScheduleTweakEngine.planRevertTweak(tw, movedState))
        assertEquals(1, reverted.size)
        assertEquals(listOf(8), reverted.first().weekNumbers)
        assertEquals(3, reverted.first().course.dayOfWeek)
        assertEquals("报告厅", reverted.first().course.location)

        // 单周停课 -> 恢复
        val multi = course("c2", "数据结构", day = 1, start = 1, span = 2, weeks = listOf(1, 2, 3))
        val cancelPlan = ScheduleTweakEngine.planSingleCourseCancel(
            original = multi,
            existingTweak = null,
            targetWeek = 2,
            newTweakId = "tw_cancel",
            nowMs = 300L
        )
        val afterCancel = applyPlan(listOf(multi), cancelPlan)
        assertEquals(listOf(1, 3), afterCancel.first().weekNumbers)
        val cancelTweak = cancelPlan.upsertTweak!!
        assertEquals(TweakKind.SINGLE_CANCEL.id, cancelTweak.kind)

        val restored = applyPlan(afterCancel, ScheduleTweakEngine.planRevertTweak(cancelTweak, afterCancel))
        assertEquals(listOf(1, 2, 3), restored.first().weekNumbers)
    }

    @Test
    fun dayTweak_overwriteMergeAndExchange_allRevertLosslesslyWithoutTouchingUnrelatedCourses() {
        val thuCourse = course("c_thu", "操作系统", day = 4, start = 1, span = 2, weeks = listOf(4, 5, 6))
        val satCourse = course("c_sat", "体育选修", day = 6, start = 3, span = 2, weeks = listOf(5, 6))
        val unrelated = course("c_other", "大学物理", day = 2, start = 5, span = 2, weeks = listOf(1, 2, 3, 4, 5, 6))
        val initial = listOf(thuCourse, satCourse, unrelated)

        var seq = 0
        // 1. OVERWRITE: Week 5 Thu -> Week 6 Sat (replaces satCourse on Week 6)
        val overwritePlan = ScheduleTweakEngine.planDayTweak(
            mode = DayTweakMode.OVERWRITE,
            tableId = "t1",
            courses = initial,
            fromWeek = 5,
            fromDayOfWeek = 4,
            toWeek = 6,
            toDayOfWeek = 6,
            fromDateLabel = "10/1 周四",
            toDateLabel = "10/10 周六",
            newCourseIdProvider = { "c_day_${++seq}" },
            newTweakId = "tw_day_ow",
            nowMs = 500L
        )
        assertNotNull(overwritePlan)
        val afterOw = applyPlan(initial, overwritePlan!!)
        assertEquals(listOf(4, 6), afterOw.first { it.course.id == "c_thu" }.weekNumbers)
        assertEquals(listOf(5), afterOw.first { it.course.id == "c_sat" }.weekNumbers)
        assertTrue(afterOw.any { it.course.name == "操作系统" && it.course.dayOfWeek == 6 && it.weekNumbers == listOf(6) })

        val revertedOw = applyPlan(afterOw, ScheduleTweakEngine.planRevertTweak(overwritePlan.upsertTweak!!, afterOw))
        assertEquals(3, revertedOw.size)
        assertEquals(listOf(4, 5, 6), revertedOw.first { it.course.id == "c_thu" }.weekNumbers)
        assertEquals(listOf(5, 6), revertedOw.first { it.course.id == "c_sat" }.weekNumbers)
        assertEquals(listOf(1, 2, 3, 4, 5, 6), revertedOw.first { it.course.id == "c_other" }.weekNumbers)

        // 2. EXCHANGE: Week 5 Thu <-> Week 6 Sat
        val exchangePlan = ScheduleTweakEngine.planDayTweak(
            mode = DayTweakMode.EXCHANGE,
            tableId = "t1",
            courses = initial,
            fromWeek = 5,
            fromDayOfWeek = 4,
            toWeek = 6,
            toDayOfWeek = 6,
            fromDateLabel = "第5周 周四",
            toDateLabel = "第6周 周六",
            newCourseIdProvider = { "c_ex_${++seq}" },
            newTweakId = "tw_day_ex",
            nowMs = 600L
        )
        assertNotNull(exchangePlan)
        val afterEx = applyPlan(initial, exchangePlan!!)
        assertTrue(afterEx.any { it.course.name == "操作系统" && it.course.dayOfWeek == 6 && it.weekNumbers == listOf(6) })
        assertTrue(afterEx.any { it.course.name == "体育选修" && it.course.dayOfWeek == 4 && it.weekNumbers == listOf(5) })

        val revertedEx = applyPlan(afterEx, ScheduleTweakEngine.planRevertTweak(exchangePlan.upsertTweak!!, afterEx))
        assertEquals(3, revertedEx.size)
        assertEquals(listOf(4, 5, 6), revertedEx.first { it.course.id == "c_thu" }.weekNumbers)
        assertEquals(listOf(5, 6), revertedEx.first { it.course.id == "c_sat" }.weekNumbers)

        // 3. MERGE: Week 5 Thu -> Week 6 Sat (keeps satCourse on Week 6!)
        val mergePlan = ScheduleTweakEngine.planDayTweak(
            mode = DayTweakMode.MERGE,
            tableId = "t1",
            courses = initial,
            fromWeek = 5,
            fromDayOfWeek = 4,
            toWeek = 6,
            toDayOfWeek = 6,
            fromDateLabel = "第5周 周四",
            toDateLabel = "第6周 周六",
            newCourseIdProvider = { "c_mg_${++seq}" },
            newTweakId = "tw_day_mg",
            nowMs = 700L
        )
        assertNotNull(mergePlan)
        val afterMg = applyPlan(initial, mergePlan!!)
        assertEquals(listOf(5, 6), afterMg.first { it.course.id == "c_sat" }.weekNumbers)
        val revertedMg = applyPlan(afterMg, ScheduleTweakEngine.planRevertTweak(mergePlan.upsertTweak!!, afterMg))
        assertEquals(3, revertedMg.size)
        assertEquals(listOf(4, 5, 6), revertedMg.first { it.course.id == "c_thu" }.weekNumbers)
    }

    @Test
    fun dateToWeekAndDay_roundTripsAccurately() {
        val start = "2026-08-31" // Monday of Week 1
        val oct1 = LocalDate.of(2026, 10, 1) // Week 5, Thursday
        val parsed = ScheduleDateUtils.dateToWeekAndDay(start, totalWeeks = 20, date = oct1)
        assertEquals(5 to 4, parsed)
        assertEquals(oct1, ScheduleDateUtils.weekAndDayToDate(start, weekNumber = 5, dayOfWeek = 4))
        assertNull(ScheduleDateUtils.dateToWeekAndDay(start, totalWeeks = 20, date = LocalDate.of(2026, 8, 30)))
    }

    @Test
    fun collectTweakedCourseIds_andFindActiveTweak_coverBothSingleAndDayMoves() {
        val thu = course("c_thu", "操作系统", day = 4, start = 1, span = 2, weeks = listOf(4, 5, 6))
        val oneWeek = course("c_one", "专题讲座", day = 4, start = 5, span = 2, weeks = listOf(5))
        var seq = 0
        val dayPlan = ScheduleTweakEngine.planDayTweak(
            mode = DayTweakMode.OVERWRITE,
            tableId = "t1",
            courses = listOf(thu, oneWeek),
            fromWeek = 5,
            fromDayOfWeek = 4,
            toWeek = 6,
            toDayOfWeek = 6,
            fromDateLabel = "10月1日 周四",
            toDateLabel = "10月10日 周六",
            newCourseIdProvider = { "c_day_${++seq}" },
            newTweakId = "tw_day_1",
            nowMs = 1000L
        )!!
        val dayTweak = dayPlan.upsertTweak!!
        val afterDay = applyPlan(listOf(thu, oneWeek), dayPlan)
        val splitCourse = afterDay.first { it.course.id == "c_day_1" }

        val ids = ScheduleTweakEngine.collectTweakedCourseIds(listOf(dayTweak))
        assertTrue("整天调课拆分出的新课应带「调」标", "c_day_1" in ids)
        assertTrue("整天调课原地移动的单周课应带「调」标", "c_one" in ids)
        assertFalse("整天调课未移动的原课程主体不应误标", "c_thu" in ids)
        assertEquals(dayTweak.id, ScheduleTweakEngine.findActiveTweakForCourse(listOf(dayTweak), "c_day_1")?.id)
        assertEquals(dayTweak.id, ScheduleTweakEngine.findActiveTweakForCourse(listOf(dayTweak), "c_one")?.id)
        assertNull(ScheduleTweakEngine.findActiveTweakForCourse(listOf(dayTweak), "c_thu"))

        // 若用户随后对整天调课拆出的课程又做了一次单课调课，findActiveTweakForCourse 应优先返回该单课调课
        val singlePlan = ScheduleTweakEngine.planSingleCourseMove(
            original = splitCourse,
            existingTweak = null,
            fromWeek = 6,
            targetWeek = 6,
            targetDayOfWeek = 7,
            targetStartSection = 3,
            targetSectionSpan = 2,
            targetLocation = "教二205",
            targetTeacher = "李老师",
            newCourseId = "unused",
            newTweakId = "tw_single_over_day",
            nowMs = 2000L
        )
        val singleTweak = singlePlan.upsertTweak!!
        assertEquals(
            singleTweak.id,
            ScheduleTweakEngine.findActiveTweakForCourse(listOf(dayTweak, singleTweak), "c_day_1")?.id
        )
    }

    @Test
    fun databaseAndUiArchitecture_supportEditableReversibleTweaks() {
        val root = repoRoot()
        val dbSrc = File(root, "app/src/main/java/cn/wust/campus/data/db/AppDatabase.kt").readText()
        val schedSrc = File(root, "app/src/main/java/cn/wust/campus/ui/schedule/ScheduleScreen.kt").readText()
        val settingsSrc = File(root, "app/src/main/java/cn/wust/campus/ui/profile/ScheduleSettingsScreen.kt").readText()

        assertTrue("AppDatabase 应升级至 v5 并包含 MIGRATION_4_5", dbSrc.contains("version = 5") && dbSrc.contains("MIGRATION_4_5"))
        assertFalse("AppDatabase 严禁破坏性迁移", dbSrc.contains("fallbackToDestructiveMigration"))
        assertTrue("ScheduleScreen 应提供专属单课调课弹窗 SingleCourseTweakSheet", schedSrc.contains("SingleCourseTweakSheet("))
        assertTrue("ScheduleScreen 应对已调课程显示可修改与还原操作", schedSrc.contains("修改调课") && schedSrc.contains("还原原安排"))
        assertTrue("ScheduleScreen 应通过 collectTweakedCourseIds 覆盖整天调课角标", schedSrc.contains("ScheduleTweakEngine.collectTweakedCourseIds("))

        val detailStart = schedSrc.indexOf("private fun CourseDetailSheet(")
        val detailEnd = schedSrc.indexOf("private fun CourseBindingsSheet(", detailStart)
        val detailBody = schedSrc.substring(detailStart, detailEnd)
        assertTrue(
            "CourseDetailSheet 必须使用 skipPartiallyExpanded = true 防止按钮被截断在半屏外",
            detailBody.contains("skipPartiallyExpanded = true")
        )
        assertTrue(
            "CourseDetailSheet 必须支持 verticalScroll 防止重课+调课场景裁切底部按钮",
            detailBody.contains("verticalScroll(")
        )

        val stackStart = schedSrc.indexOf("private fun StackedCoursesSheet(")
        val stackEnd = schedSrc.indexOf("private fun BreakDividerLabel(", stackStart)
        val stackBody = schedSrc.substring(stackStart, stackEnd)
        assertTrue("StackedCoursesSheet 应标注已调课程", stackBody.contains("tweakedCourseIds"))

        assertTrue("ScheduleSettingsScreen 调课页应使用日历选择器 DatePickerDialog", settingsSrc.contains("DatePickerDialog"))
        assertTrue("ScheduleSettingsScreen 调课页应支持编辑整天调课后自动回顶", settingsSrc.contains("animateScrollToItem(0)"))
        assertTrue("DatePicker 应展示中文周次标题 headline", settingsSrc.contains("headline ="))
    }
}
