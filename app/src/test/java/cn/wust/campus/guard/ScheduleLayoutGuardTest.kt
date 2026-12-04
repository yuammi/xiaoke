package cn.wust.campus.guard

import cn.wust.campus.data.db.CourseEntity
import cn.wust.campus.data.db.CourseWeekEntity
import cn.wust.campus.data.db.CourseWithWeeks
import cn.wust.campus.domain.ScheduleBlockInput
import cn.wust.campus.domain.ScheduleDateUtils
import cn.wust.campus.domain.ScheduleLayoutEngine
import cn.wust.campus.domain.TermPhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class ScheduleLayoutGuardTest {

    private fun course(id: String, name: String, start: Int, span: Int, weeks: List<Int>): CourseWithWeeks =
        CourseWithWeeks(
            course = CourseEntity(
                id = id,
                tableId = "t1",
                name = name,
                dayOfWeek = 1,
                startSection = start,
                sectionSpan = span
            ),
            weeks = weeks.map { CourseWeekEntity(id, it) },
            bindings = emptyList()
        )

    @Test
    fun layoutDayBlocks_placesConflictingCoursesSideBySide_withoutAffectingNonConflictingCluster() {
        val c1 = course("c1", "A", 1, 2, listOf(1))
        val c2 = course("c2", "B", 2, 2, listOf(1))
        val c3 = course("c3", "C", 7, 2, listOf(1))

        val placed = ScheduleLayoutEngine.layoutDayBlocks(
            listOf(
                ScheduleBlockInput(c1, true),
                ScheduleBlockInput(c2, true),
                ScheduleBlockInput(c3, true)
            )
        )
        val map = placed.associateBy { it.input.courseWithWeeks.course.id }
        assertEquals(2, map["c1"]!!.totalSubColumns)
        assertEquals(2, map["c2"]!!.totalSubColumns)
        assertEquals(0, map["c1"]!!.subColumnIndex)
        assertEquals(1, map["c2"]!!.subColumnIndex)
        assertEquals(1, map["c3"]!!.totalSubColumns)
        assertEquals(0, map["c3"]!!.subColumnIndex)
    }

    @Test
    fun stackDayBlocks_stacksOverlappingCourses_prioritizesCurrentWeek_andKeepsNonOverlappingSingle() {
        val nonCurrent = course("c_old", "工程伦理", 5, 2, listOf(1, 2))
        val current = course("c_cur", "人工智能基础", 5, 2, listOf(12))
        val partialOverlap = course("c_extra", "选修课", 6, 2, listOf(12))
        val standalone = course("c_solo", "操作系统", 1, 2, listOf(12))

        val stacks = ScheduleLayoutEngine.stackDayBlocks(
            listOf(
                ScheduleBlockInput(nonCurrent, inCurrentWeek = false),
                ScheduleBlockInput(current, inCurrentWeek = true),
                ScheduleBlockInput(partialOverlap, inCurrentWeek = true),
                ScheduleBlockInput(standalone, inCurrentWeek = true)
            )
        )
        assertEquals(2, stacks.size)

        val first = stacks[0]
        assertEquals(false, first.isStacked)
        assertEquals("c_solo", first.primary.courseWithWeeks.course.id)
        assertEquals(1, first.startSection)
        assertEquals(2, first.endSection)

        val stacked = stacks[1]
        assertEquals(true, stacked.isStacked)
        assertEquals(3, stacked.items.size)
        // 本周且更早开始的课程置顶，非本周课程排在后面
        assertEquals("c_cur", stacked.primary.courseWithWeeks.course.id)
        assertEquals(listOf("c_cur", "c_extra", "c_old"), stacked.items.map { it.courseWithWeeks.course.id })
        assertEquals(5, stacked.startSection)
        assertEquals(7, stacked.endSection)
        assertEquals(3, stacked.sectionSpan)
    }

    @Test
    fun splitSingleWeekTweak_removesOnlyTargetWeekFromOriginal_andCreatesSingleWeekCourse() {
        val original = course("orig", "操作系统", 5, 2, listOf(1, 2, 3, 4))
        val res = ScheduleLayoutEngine.splitSingleWeekTweak(
            original = original,
            targetWeek = 3,
            newName = "操作系统（调课）",
            newTeacher = "张明",
            newLocation = "教二 2108",
            newDayOfWeek = 4,
            newStartSection = 9,
            newSectionSpan = 2,
            newColorKey = "amber",
            newCourseId = "tweak_3"
        )

        assertEquals(listOf(1, 2, 4), res.updatedOriginalWeeks)
        assertEquals(listOf(3), res.singleWeekNumbers)
        assertEquals("tweak_3", res.singleWeekCourse.id)
        assertEquals(4, res.singleWeekCourse.dayOfWeek)
        assertEquals(9, res.singleWeekCourse.startSection)
    }

    @Test
    fun formatWeeksSummary_formatsContinuousOddEvenAndDiscontinuous() {
        assertEquals("1-16 周", ScheduleDateUtils.formatWeeksSummary((1..16).toList()))
        assertEquals("1-15 单周", ScheduleDateUtils.formatWeeksSummary((1..15 step 2).toList()))
        assertEquals("2-16 双周", ScheduleDateUtils.formatWeeksSummary((2..16 step 2).toList()))
        assertEquals("7-8, 10-11, 13-14, 16 周", ScheduleDateUtils.formatWeeksSummary(listOf(7, 8, 10, 11, 13, 14, 16)))
        assertEquals("第 10 周", ScheduleDateUtils.formatWeeksSummary(listOf(10)))
    }

    @Test
    fun computeTermStatus_distinguishesActiveBeforeStartAndVacation() {
        val active = ScheduleDateUtils.computeTermStatus("2026-09-07", 20, LocalDate.of(2026, 9, 21))
        assertEquals(TermPhase.ACTIVE, active.phase)
        assertEquals(3, active.currentWeek)

        val before = ScheduleDateUtils.computeTermStatus("2026-09-07", 20, LocalDate.of(2026, 9, 2))
        assertEquals(TermPhase.BEFORE_START, before.phase)
        assertEquals(5L, before.daysUntilStart)

        val vac = ScheduleDateUtils.computeTermStatus(null, 20, LocalDate.of(2026, 8, 1))
        assertEquals(TermPhase.VACATION, vac.phase)
        assertNull(vac.currentWeek)
    }
}
