package cn.wust.campus.domain

import cn.wust.campus.data.db.CourseEntity
import cn.wust.campus.data.db.CourseWithWeeks

data class ScheduleBlockInput(
    val courseWithWeeks: CourseWithWeeks,
    val inCurrentWeek: Boolean,
    val isRest: Boolean = false,
    val isMakeup: Boolean = false
)

data class PlacedScheduleBlock(
    val input: ScheduleBlockInput,
    val subColumnIndex: Int,
    val totalSubColumns: Int
)

data class StackedScheduleBlock(
    val primary: ScheduleBlockInput,
    val items: List<ScheduleBlockInput>,
    val startSection: Int,
    val endSection: Int
) {
    val sectionSpan: Int get() = (endSection - startSection + 1).coerceAtLeast(1)
    val isStacked: Boolean get() = items.size > 1
}

/**
 * 课程冲突排版与调课拆分引擎：
 * - stackDayBlocks：将同一天时间重叠的课程聚合成全宽堆叠卡片组（本周课程置顶），点击后在弹层中展开全部重课；
 * - layoutDayBlocks：保留子列计算算法供兼容调用；
 * - splitSingleWeekTweak：单周临时调课的纯数据拆分。
 */
object ScheduleLayoutEngine {
    fun nextTopPriority(siblings: List<CourseEntity>, targetId: String): Int {
        val maxOther = siblings
            .filter { it.id != targetId }
            .maxOfOrNull { it.displayPriority } ?: 0
        return (maxOther + 1).coerceAtLeast(1)
    }

    fun stackDayBlocks(blocks: List<ScheduleBlockInput>): List<StackedScheduleBlock> {
        if (blocks.isEmpty()) return emptyList()
        val sorted = blocks.sortedWith(
            compareBy<ScheduleBlockInput> { it.courseWithWeeks.course.startSection }
                .thenByDescending { it.inCurrentWeek }
                .thenByDescending { it.courseWithWeeks.course.displayPriority }
                .thenByDescending { it.courseWithWeeks.course.sectionSpan }
                .thenBy { it.courseWithWeeks.course.name }
        )

        val clusters = mutableListOf<MutableList<ScheduleBlockInput>>()
        for (item in sorted) {
            val s = item.courseWithWeeks.course.startSection
            val e = s + item.courseWithWeeks.course.sectionSpan
            val target = clusters.lastOrNull { cluster ->
                cluster.any { ex ->
                    val es = ex.courseWithWeeks.course.startSection
                    val ee = es + ex.courseWithWeeks.course.sectionSpan
                    s < ee && e > es
                }
            }
            if (target != null) {
                target.add(item)
            } else {
                clusters.add(mutableListOf(item))
            }
        }

        return clusters.map { cluster ->
            val ordered = cluster.sortedWith(
                compareByDescending<ScheduleBlockInput> { it.inCurrentWeek }
                    .thenByDescending { it.courseWithWeeks.course.displayPriority }
                    .thenBy { it.courseWithWeeks.course.startSection }
                    .thenByDescending { it.courseWithWeeks.course.sectionSpan }
                    .thenBy { it.courseWithWeeks.course.name }
            )
            val minStart = ordered.minOf { it.courseWithWeeks.course.startSection }.coerceIn(1, 12)
            val maxEnd = ordered.maxOf {
                (it.courseWithWeeks.course.startSection + it.courseWithWeeks.course.sectionSpan - 1).coerceAtMost(12)
            }.coerceAtLeast(minStart)
            StackedScheduleBlock(
                primary = ordered.first(),
                items = ordered,
                startSection = minStart,
                endSection = maxEnd
            )
        }.sortedBy { it.startSection }
    }

    fun layoutDayBlocks(blocks: List<ScheduleBlockInput>): List<PlacedScheduleBlock> {
        if (blocks.isEmpty()) return emptyList()
        if (blocks.size == 1) {
            return listOf(PlacedScheduleBlock(blocks[0], subColumnIndex = 0, totalSubColumns = 1))
        }
        val sorted = blocks.sortedWith(
            compareBy<ScheduleBlockInput> { it.courseWithWeeks.course.startSection }
                .thenByDescending { it.inCurrentWeek }
                .thenByDescending { it.courseWithWeeks.course.displayPriority }
                .thenByDescending { it.courseWithWeeks.course.sectionSpan }
                .thenBy { it.courseWithWeeks.course.name }
        )

        val clusters = mutableListOf<MutableList<ScheduleBlockInput>>()
        for (item in sorted) {
            val s = item.courseWithWeeks.course.startSection
            val e = s + item.courseWithWeeks.course.sectionSpan
            val target = clusters.lastOrNull { cluster ->
                cluster.any { ex ->
                    val es = ex.courseWithWeeks.course.startSection
                    val ee = es + ex.courseWithWeeks.course.sectionSpan
                    s < ee && e > es
                }
            }
            if (target != null) {
                target.add(item)
            } else {
                clusters.add(mutableListOf(item))
            }
        }

        val result = mutableListOf<PlacedScheduleBlock>()
        for (cluster in clusters) {
            val colEnds = mutableListOf<Int>()
            val assigned = mutableListOf<Pair<ScheduleBlockInput, Int>>()
            for (item in cluster) {
                val s = item.courseWithWeeks.course.startSection
                val e = s + item.courseWithWeeks.course.sectionSpan
                val colIdx = colEnds.indexOfFirst { endVal -> endVal <= s }
                val finalIdx = if (colIdx >= 0) {
                    colEnds[colIdx] = e
                    colIdx
                } else {
                    colEnds.add(e)
                    colEnds.lastIndex
                }
                assigned.add(item to finalIdx)
            }
            val totalCols = colEnds.size.coerceAtLeast(1)
            for ((item, col) in assigned) {
                result.add(PlacedScheduleBlock(item, subColumnIndex = col, totalSubColumns = totalCols))
            }
        }
        return result
    }

    data class SingleWeekSplitResult(
        val updatedOriginalWeeks: List<Int>,
        val singleWeekCourse: CourseEntity,
        val singleWeekNumbers: List<Int>
    )

    /**
     * 单周临时调课拆分：从原课程周次中剥离 targetWeek，生成一条仅在 targetWeek 生效的新课程记录。
     */
    fun splitSingleWeekTweak(
        original: CourseWithWeeks,
        targetWeek: Int,
        newName: String,
        newTeacher: String,
        newLocation: String,
        newDayOfWeek: Int,
        newStartSection: Int,
        newSectionSpan: Int,
        newColorKey: String,
        newCourseId: String
    ): SingleWeekSplitResult {
        val remaining = original.weekNumbers.filter { it != targetWeek }
        val single = original.course.copy(
            id = if (remaining.isEmpty()) original.course.id else newCourseId,
            name = newName,
            teacher = newTeacher,
            location = newLocation,
            dayOfWeek = newDayOfWeek.coerceIn(1, 7),
            startSection = newStartSection.coerceIn(1, 12),
            sectionSpan = newSectionSpan.coerceIn(1, 4),
            colorKey = newColorKey
        )
        return SingleWeekSplitResult(
            updatedOriginalWeeks = remaining,
            singleWeekCourse = single,
            singleWeekNumbers = listOf(targetWeek)
        )
    }
}
