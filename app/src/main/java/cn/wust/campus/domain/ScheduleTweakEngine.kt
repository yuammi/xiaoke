package cn.wust.campus.domain

import cn.wust.campus.data.db.CourseEntity
import cn.wust.campus.data.db.CourseWeekEntity
import cn.wust.campus.data.db.CourseWithWeeks
import cn.wust.campus.data.db.ScheduleTweakEntity
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

enum class TweakKind(val id: String, val badgeLabel: String) {
    SINGLE_MOVE("single_move", "单课调课"),
    SINGLE_CANCEL("single_cancel", "单周停课"),
    DAY_MOVE("day_move", "整天调课");

    companion object {
        fun fromId(id: String): TweakKind = entries.firstOrNull { it.id == id } ?: SINGLE_MOVE
    }
}

enum class DayTweakMode(val id: String, val label: String, val hint: String) {
    MERGE("merge", "合并", "保留目标日原有课程（如周末网课），并加入原日期课程"),
    OVERWRITE("overwrite", "覆盖", "清空目标日原有课程，仅上原日期课程"),
    EXCHANGE("exchange", "互换", "两天课程互相交换");

    companion object {
        fun fromId(id: String): DayTweakMode = entries.firstOrNull { it.id == id } ?: MERGE
    }
}

@Serializable
data class CourseSnapshotDto(
    val id: String,
    val tableId: String,
    val name: String,
    val teacher: String = "",
    val location: String = "",
    val dayOfWeek: Int,
    val startSection: Int,
    val sectionSpan: Int,
    val colorKey: String = "mint",
    val className: String = "",
    val remark: String = "",
    val displayPriority: Int = 0
) {
    fun toEntity(): CourseEntity = CourseEntity(
        id = id,
        tableId = tableId,
        name = name,
        teacher = teacher,
        location = location,
        dayOfWeek = dayOfWeek.coerceIn(1, 7),
        startSection = startSection.coerceIn(1, 12),
        sectionSpan = sectionSpan.coerceIn(1, 4),
        colorKey = colorKey,
        className = className,
        remark = remark,
        displayPriority = displayPriority
    )

    companion object {
        fun fromEntity(c: CourseEntity): CourseSnapshotDto = CourseSnapshotDto(
            id = c.id,
            tableId = c.tableId,
            name = c.name,
            teacher = c.teacher,
            location = c.location,
            dayOfWeek = c.dayOfWeek,
            startSection = c.startSection,
            sectionSpan = c.sectionSpan,
            colorKey = c.colorKey,
            className = c.className,
            remark = c.remark,
            displayPriority = c.displayPriority
        )
    }
}

@Serializable
data class DayTweakDeltaOp(
    val opType: String, // "split_move" | "inplace_move" | "overwrite_remove"
    val originCourseId: String,
    val createdCourseId: String? = null,
    val fromWeek: Int,
    val fromDayOfWeek: Int,
    val toWeek: Int? = null,
    val toDayOfWeek: Int? = null,
    val snapshot: CourseSnapshotDto
)

@Serializable
data class TweakSnapshotPayload(
    val singleCourseSnapshot: CourseSnapshotDto? = null,
    val dayOps: List<DayTweakDeltaOp> = emptyList(),
    val fromDateLabel: String = "",
    val toDateLabel: String = ""
)

data class CourseMutationPlan(
    val upsertCourses: List<Pair<CourseEntity, List<Int>>> = emptyList(),
    val deleteCourseIds: List<String> = emptyList(),
    val upsertTweak: ScheduleTweakEntity? = null,
    val deleteTweakIds: List<String> = emptyList(),
    val summaryMessage: String = "",
    val jumpToWeek: Int? = null
)

/**
 * 调课核心纯逻辑引擎（无 Android 依赖，100% 离线单测覆盖）：
 * - 单课临时调课（支持跨周、改星期/节次/教室、调后原地再修改、改回原安排自动还原）；
 * - 单周停课（支持转回调课或一键恢复）；
 * - 整天调课（吸收拾光课程表 覆盖/合并/互换 三模式，并记录增量快照实现无损一键还原与二次编辑）。
 */
object ScheduleTweakEngine {
    private val json = Json {
        ignoreUnknownKeys = true
        encodeDefaults = true
    }

    fun decodeSnapshot(raw: String): TweakSnapshotPayload =
        if (raw.isBlank()) TweakSnapshotPayload()
        else runCatching { json.decodeFromString(TweakSnapshotPayload.serializer(), raw) }
            .getOrDefault(TweakSnapshotPayload())

    private fun encodeSnapshot(payload: TweakSnapshotPayload): String =
        json.encodeToString(TweakSnapshotPayload.serializer(), payload)

    fun planSingleCourseMove(
        original: CourseWithWeeks,
        existingTweak: ScheduleTweakEntity?,
        fromWeek: Int,
        targetWeek: Int,
        targetDayOfWeek: Int,
        targetStartSection: Int,
        targetSectionSpan: Int,
        targetLocation: String,
        targetTeacher: String,
        newCourseId: String,
        newTweakId: String,
        nowMs: Long,
        allCourses: List<CourseWithWeeks> = listOf(original)
    ): CourseMutationPlan {
        val safeTargetWeek = targetWeek.coerceAtLeast(1)
        val safeDay = targetDayOfWeek.coerceIn(1, 7)
        val safeStart = targetStartSection.coerceIn(1, 12)
        val safeSpan = targetSectionSpan.coerceIn(1, (13 - safeStart).coerceIn(1, 4))
        val cleanLocation = targetLocation.trim()
        val cleanTeacher = targetTeacher.trim()

        // 编辑已有调课记录（single_move 或 single_cancel 转 single_move）
        if (existingTweak != null) {
            val matchesOrigin = safeTargetWeek == existingTweak.fromWeek &&
                safeDay == existingTweak.fromDayOfWeek &&
                safeStart == existingTweak.fromStartSection &&
                safeSpan == existingTweak.fromSectionSpan &&
                cleanLocation == existingTweak.fromLocation.trim() &&
                cleanTeacher == existingTweak.fromTeacher.trim()

            if (matchesOrigin) {
                return planRevertTweak(existingTweak, allCourses).copy(
                    summaryMessage = "已恢复「${existingTweak.courseName}」原安排",
                    jumpToWeek = existingTweak.fromWeek
                )
            }

            val baseCourse = existingTweak.tweakedCourseId?.let { tid ->
                allCourses.firstOrNull { it.course.id == tid }?.course
            } ?: original.course

            val targetCourseId = existingTweak.tweakedCourseId ?: newCourseId
            val updatedCourse = baseCourse.copy(
                id = targetCourseId,
                dayOfWeek = safeDay,
                startSection = safeStart,
                sectionSpan = safeSpan,
                location = cleanLocation,
                teacher = cleanTeacher
            )
            val updatedTweak = existingTweak.copy(
                kind = TweakKind.SINGLE_MOVE.id,
                title = "${existingTweak.courseName} · 临时调课",
                tweakedCourseId = targetCourseId,
                toWeek = safeTargetWeek,
                toDayOfWeek = safeDay,
                toStartSection = safeStart,
                toSectionSpan = safeSpan,
                toLocation = cleanLocation,
                toTeacher = cleanTeacher,
                mode = "move"
            )
            return CourseMutationPlan(
                upsertCourses = listOf(updatedCourse to listOf(safeTargetWeek)),
                upsertTweak = updatedTweak,
                summaryMessage = "已更新「${existingTweak.courseName}」调课至第 $safeTargetWeek 周 ${ScheduleDateUtils.formatDayShort(safeDay)} ${ScheduleDateUtils.formatSectionRange(safeStart, safeSpan)}",
                jumpToWeek = safeTargetWeek
            )
        }

        // 首次单课临时调课
        val c = original.course
        val remaining = original.weekNumbers.filter { it != fromWeek }
        val isInPlaceSingleWeek = remaining.isEmpty()
        val finalTweakedId = if (isInPlaceSingleWeek) c.id else newCourseId

        val tweakedCourse = c.copy(
            id = finalTweakedId,
            dayOfWeek = safeDay,
            startSection = safeStart,
            sectionSpan = safeSpan,
            location = cleanLocation,
            teacher = cleanTeacher
        )

        val upserts = buildList {
            if (!isInPlaceSingleWeek) {
                add(c to remaining)
            }
            add(tweakedCourse to listOf(safeTargetWeek))
        }

        val tweak = ScheduleTweakEntity(
            id = newTweakId,
            tableId = c.tableId,
            kind = TweakKind.SINGLE_MOVE.id,
            title = "${c.name} · 临时调课",
            originCourseId = c.id,
            tweakedCourseId = finalTweakedId,
            courseName = c.name,
            fromWeek = fromWeek,
            fromDayOfWeek = c.dayOfWeek,
            fromStartSection = c.startSection,
            fromSectionSpan = c.sectionSpan,
            fromLocation = c.location,
            fromTeacher = c.teacher,
            toWeek = safeTargetWeek,
            toDayOfWeek = safeDay,
            toStartSection = safeStart,
            toSectionSpan = safeSpan,
            toLocation = cleanLocation,
            toTeacher = cleanTeacher,
            mode = "move",
            snapshotJson = encodeSnapshot(
                TweakSnapshotPayload(singleCourseSnapshot = CourseSnapshotDto.fromEntity(c))
            ),
            createdAtMs = nowMs
        )

        return CourseMutationPlan(
            upsertCourses = upserts,
            upsertTweak = tweak,
            summaryMessage = "已调至第 $safeTargetWeek 周 ${ScheduleDateUtils.formatDayShort(safeDay)} ${ScheduleDateUtils.formatSectionRange(safeStart, safeSpan)}",
            jumpToWeek = safeTargetWeek
        )
    }

    fun planSingleCourseCancel(
        original: CourseWithWeeks,
        existingTweak: ScheduleTweakEntity?,
        targetWeek: Int,
        newTweakId: String,
        nowMs: Long
    ): CourseMutationPlan {
        if (existingTweak != null) {
            val deleteIds = listOfNotNull(existingTweak.tweakedCourseId)
            val updated = existingTweak.copy(
                kind = TweakKind.SINGLE_CANCEL.id,
                title = "${existingTweak.courseName} · 第 ${existingTweak.fromWeek} 周停课",
                tweakedCourseId = null,
                toWeek = null,
                toDayOfWeek = null,
                toStartSection = null,
                toSectionSpan = null,
                toLocation = "",
                toTeacher = "",
                mode = "cancel"
            )
            return CourseMutationPlan(
                deleteCourseIds = deleteIds,
                upsertTweak = updated,
                summaryMessage = "已设为第 ${existingTweak.fromWeek} 周停课"
            )
        }

        val c = original.course
        val remaining = original.weekNumbers.filter { it != targetWeek }
        val tweak = ScheduleTweakEntity(
            id = newTweakId,
            tableId = c.tableId,
            kind = TweakKind.SINGLE_CANCEL.id,
            title = "${c.name} · 第 $targetWeek 周停课",
            originCourseId = c.id,
            tweakedCourseId = null,
            courseName = c.name,
            fromWeek = targetWeek,
            fromDayOfWeek = c.dayOfWeek,
            fromStartSection = c.startSection,
            fromSectionSpan = c.sectionSpan,
            fromLocation = c.location,
            fromTeacher = c.teacher,
            toWeek = null,
            toDayOfWeek = null,
            toStartSection = null,
            toSectionSpan = null,
            toLocation = "",
            toTeacher = "",
            mode = "cancel",
            snapshotJson = encodeSnapshot(
                TweakSnapshotPayload(singleCourseSnapshot = CourseSnapshotDto.fromEntity(c))
            ),
            createdAtMs = nowMs
        )

        return if (remaining.isEmpty()) {
            CourseMutationPlan(
                deleteCourseIds = listOf(c.id),
                upsertTweak = tweak,
                summaryMessage = "已设为第 $targetWeek 周停课"
            )
        } else {
            CourseMutationPlan(
                upsertCourses = listOf(c to remaining),
                upsertTweak = tweak,
                summaryMessage = "已设为第 $targetWeek 周停课，其余周不变"
            )
        }
    }

    fun planDayTweak(
        mode: DayTweakMode,
        tableId: String,
        courses: List<CourseWithWeeks>,
        fromWeek: Int,
        fromDayOfWeek: Int,
        toWeek: Int,
        toDayOfWeek: Int,
        fromDateLabel: String,
        toDateLabel: String,
        newCourseIdProvider: () -> String,
        newTweakId: String,
        nowMs: Long
    ): CourseMutationPlan? {
        if (fromWeek == toWeek && fromDayOfWeek == toDayOfWeek) return null

        val sourceItems = courses.filter { it.course.dayOfWeek == fromDayOfWeek && fromWeek in it.weekNumbers }
        val targetItems = courses.filter { it.course.dayOfWeek == toDayOfWeek && toWeek in it.weekNumbers }

        val effectiveSource = if (mode == DayTweakMode.EXCHANGE && fromDayOfWeek == toDayOfWeek) {
            sourceItems.filter { toWeek !in it.weekNumbers }
        } else {
            sourceItems
        }
        val effectiveTarget = if (mode == DayTweakMode.EXCHANGE && fromDayOfWeek == toDayOfWeek) {
            targetItems.filter { fromWeek !in it.weekNumbers }
        } else {
            targetItems
        }

        val hasWork = when (mode) {
            DayTweakMode.MERGE -> effectiveSource.isNotEmpty()
            DayTweakMode.OVERWRITE -> effectiveSource.isNotEmpty() || targetItems.isNotEmpty()
            DayTweakMode.EXCHANGE -> effectiveSource.isNotEmpty() || effectiveTarget.isNotEmpty()
        }
        if (!hasWork) return null

        val workingCourseMap = courses.associate { it.course.id to it.course }.toMutableMap()
        val workingWeeksMap = courses.associate { it.course.id to it.weekNumbers.toMutableSet() }.toMutableMap()
        val touchedIds = linkedSetOf<String>()
        val deleteIds = linkedSetOf<String>()
        val deltaOps = mutableListOf<DayTweakDeltaOp>()

        fun moveOne(item: CourseWithWeeks, srcWeek: Int, srcDay: Int, dstWeek: Int, dstDay: Int) {
            val orig = workingCourseMap[item.course.id] ?: item.course
            val weeks = workingWeeksMap.getOrPut(orig.id) { item.weekNumbers.toMutableSet() }
            if (srcWeek !in weeks) return

            val snap = CourseSnapshotDto.fromEntity(orig)
            if (weeks.size <= 1) {
                weeks.remove(srcWeek)
                weeks.add(dstWeek)
                workingCourseMap[orig.id] = orig.copy(dayOfWeek = dstDay)
                touchedIds.add(orig.id)
                deltaOps += DayTweakDeltaOp(
                    opType = "inplace_move",
                    originCourseId = orig.id,
                    createdCourseId = null,
                    fromWeek = srcWeek,
                    fromDayOfWeek = srcDay,
                    toWeek = dstWeek,
                    toDayOfWeek = dstDay,
                    snapshot = snap
                )
            } else {
                weeks.remove(srcWeek)
                touchedIds.add(orig.id)
                val newId = newCourseIdProvider()
                workingCourseMap[newId] = orig.copy(id = newId, dayOfWeek = dstDay)
                workingWeeksMap[newId] = mutableSetOf(dstWeek)
                touchedIds.add(newId)
                deltaOps += DayTweakDeltaOp(
                    opType = "split_move",
                    originCourseId = orig.id,
                    createdCourseId = newId,
                    fromWeek = srcWeek,
                    fromDayOfWeek = srcDay,
                    toWeek = dstWeek,
                    toDayOfWeek = dstDay,
                    snapshot = snap
                )
            }
        }

        when (mode) {
            DayTweakMode.MERGE -> {
                effectiveSource.forEach { moveOne(it, fromWeek, fromDayOfWeek, toWeek, toDayOfWeek) }
            }

            DayTweakMode.OVERWRITE -> {
                targetItems.forEach { item ->
                    val orig = workingCourseMap[item.course.id] ?: item.course
                    val weeks = workingWeeksMap.getOrPut(orig.id) { item.weekNumbers.toMutableSet() }
                    if (toWeek in weeks) {
                        val snap = CourseSnapshotDto.fromEntity(orig)
                        weeks.remove(toWeek)
                        if (weeks.isEmpty()) {
                            deleteIds.add(orig.id)
                            touchedIds.remove(orig.id)
                        } else {
                            touchedIds.add(orig.id)
                        }
                        deltaOps += DayTweakDeltaOp(
                            opType = "overwrite_remove",
                            originCourseId = orig.id,
                            createdCourseId = null,
                            fromWeek = toWeek,
                            fromDayOfWeek = toDayOfWeek,
                            toWeek = null,
                            toDayOfWeek = null,
                            snapshot = snap
                        )
                    }
                }
                effectiveSource.forEach { moveOne(it, fromWeek, fromDayOfWeek, toWeek, toDayOfWeek) }
            }

            DayTweakMode.EXCHANGE -> {
                effectiveSource.forEach { moveOne(it, fromWeek, fromDayOfWeek, toWeek, toDayOfWeek) }
                effectiveTarget.forEach { moveOne(it, toWeek, toDayOfWeek, fromWeek, fromDayOfWeek) }
            }
        }

        if (deltaOps.isEmpty()) return null

        val upserts = touchedIds.mapNotNull { cid ->
            val entity = workingCourseMap[cid] ?: return@mapNotNull null
            val wks = workingWeeksMap[cid]?.sorted().orEmpty()
            if (wks.isEmpty()) {
                deleteIds.add(cid)
                null
            } else {
                entity to wks
            }
        }

        val movedCount = deltaOps.count { it.opType != "overwrite_remove" }
        val summaryCourseName = when {
            movedCount > 0 -> "共调整 $movedCount 门课"
            else -> "已清空目标日 ${deltaOps.size} 门课"
        }
        val arrow = if (mode == DayTweakMode.EXCHANGE) "⇄" else "→"
        val title = "$fromDateLabel $arrow $toDateLabel（${mode.label}）"

        val tweak = ScheduleTweakEntity(
            id = newTweakId,
            tableId = tableId,
            kind = TweakKind.DAY_MOVE.id,
            title = title,
            originCourseId = "",
            tweakedCourseId = null,
            courseName = summaryCourseName,
            fromWeek = fromWeek,
            fromDayOfWeek = fromDayOfWeek,
            fromStartSection = 1,
            fromSectionSpan = 1,
            toWeek = toWeek,
            toDayOfWeek = toDayOfWeek,
            mode = mode.id,
            snapshotJson = encodeSnapshot(
                TweakSnapshotPayload(
                    dayOps = deltaOps,
                    fromDateLabel = fromDateLabel,
                    toDateLabel = toDateLabel
                )
            ),
            createdAtMs = nowMs
        )

        return CourseMutationPlan(
            upsertCourses = upserts,
            deleteCourseIds = deleteIds.toList(),
            upsertTweak = tweak,
            summaryMessage = "已完成整天调课：$title",
            jumpToWeek = toWeek
        )
    }

    fun planRevertTweak(
        tweak: ScheduleTweakEntity,
        currentCourses: List<CourseWithWeeks>
    ): CourseMutationPlan {
        val courseMap = currentCourses.associate { it.course.id to it.course }.toMutableMap()
        val weeksMap = currentCourses.associate { it.course.id to it.weekNumbers.toMutableSet() }.toMutableMap()
        val touchedIds = linkedSetOf<String>()
        val deleteIds = linkedSetOf<String>()
        val payload = decodeSnapshot(tweak.snapshotJson)

        fun ensureRestoredCourse(courseId: String, fallback: CourseSnapshotDto?, weekToAdd: Int) {
            val existing = courseMap[courseId]
            if (existing != null) {
                weeksMap.getOrPut(courseId) { mutableSetOf() }.add(weekToAdd)
                touchedIds.add(courseId)
            } else if (fallback != null) {
                val restored = fallback.toEntity().copy(id = courseId)
                courseMap[courseId] = restored
                weeksMap[courseId] = mutableSetOf(weekToAdd)
                touchedIds.add(courseId)
            }
        }

        when (TweakKind.fromId(tweak.kind)) {
            TweakKind.SINGLE_MOVE -> {
                val tid = tweak.tweakedCourseId
                val fallback = payload.singleCourseSnapshot ?: CourseSnapshotDto(
                    id = tweak.originCourseId,
                    tableId = tweak.tableId,
                    name = tweak.courseName,
                    teacher = tweak.fromTeacher,
                    location = tweak.fromLocation,
                    dayOfWeek = tweak.fromDayOfWeek,
                    startSection = tweak.fromStartSection,
                    sectionSpan = tweak.fromSectionSpan
                )
                if (tid != null && tid == tweak.originCourseId) {
                    // 单周课原地移动 -> 原地还原
                    val base = courseMap[tid] ?: fallback.toEntity()
                    courseMap[tid] = base.copy(
                        dayOfWeek = tweak.fromDayOfWeek.coerceIn(1, 7),
                        startSection = tweak.fromStartSection.coerceIn(1, 12),
                        sectionSpan = tweak.fromSectionSpan.coerceIn(1, 4),
                        location = tweak.fromLocation,
                        teacher = tweak.fromTeacher
                    )
                    weeksMap[tid] = mutableSetOf(tweak.fromWeek)
                    touchedIds.add(tid)
                } else {
                    if (tid != null) {
                        deleteIds.add(tid)
                        courseMap.remove(tid)
                        weeksMap.remove(tid)
                        touchedIds.remove(tid)
                    }
                    ensureRestoredCourse(tweak.originCourseId, fallback, tweak.fromWeek)
                }
            }

            TweakKind.SINGLE_CANCEL -> {
                val fallback = payload.singleCourseSnapshot ?: CourseSnapshotDto(
                    id = tweak.originCourseId,
                    tableId = tweak.tableId,
                    name = tweak.courseName,
                    teacher = tweak.fromTeacher,
                    location = tweak.fromLocation,
                    dayOfWeek = tweak.fromDayOfWeek,
                    startSection = tweak.fromStartSection,
                    sectionSpan = tweak.fromSectionSpan
                )
                ensureRestoredCourse(tweak.originCourseId, fallback, tweak.fromWeek)
            }

            TweakKind.DAY_MOVE -> {
                // 按逆序增量回滚，不影响之后用户对其他课程的独立修改
                payload.dayOps.asReversed().forEach { op ->
                    when (op.opType) {
                        "split_move" -> {
                            op.createdCourseId?.let { createdId ->
                                deleteIds.add(createdId)
                                courseMap.remove(createdId)
                                weeksMap.remove(createdId)
                                touchedIds.remove(createdId)
                            }
                            ensureRestoredCourse(op.originCourseId, op.snapshot, op.fromWeek)
                        }

                        "inplace_move" -> {
                            val existing = courseMap[op.originCourseId]
                            if (existing != null) {
                                courseMap[op.originCourseId] = existing.copy(dayOfWeek = op.fromDayOfWeek.coerceIn(1, 7))
                                val wks = weeksMap.getOrPut(op.originCourseId) { mutableSetOf() }
                                op.toWeek?.let { wks.remove(it) }
                                wks.add(op.fromWeek)
                                touchedIds.add(op.originCourseId)
                            } else {
                                ensureRestoredCourse(op.originCourseId, op.snapshot, op.fromWeek)
                            }
                        }

                        "overwrite_remove" -> {
                            ensureRestoredCourse(op.originCourseId, op.snapshot, op.fromWeek)
                        }
                    }
                }
            }
        }

        val upserts = touchedIds.mapNotNull { cid ->
            val entity = courseMap[cid] ?: return@mapNotNull null
            val wks = weeksMap[cid]?.sorted().orEmpty()
            if (wks.isEmpty()) null else entity to wks
        }

        return CourseMutationPlan(
            upsertCourses = upserts,
            deleteCourseIds = deleteIds.toList(),
            deleteTweakIds = listOf(tweak.id),
            summaryMessage = when (TweakKind.fromId(tweak.kind)) {
                TweakKind.SINGLE_CANCEL -> "已恢复「${tweak.courseName}」第 ${tweak.fromWeek} 周上课"
                TweakKind.SINGLE_MOVE -> "已还原「${tweak.courseName}」原上课安排"
                TweakKind.DAY_MOVE -> "已还原整天调课"
            },
            jumpToWeek = tweak.fromWeek
        )
    }

    fun formatSingleFromLine(tweak: ScheduleTweakEntity): String {
        val loc = tweak.fromLocation.trim().trimStart('@', '＠')
        return listOf(
            "第 ${tweak.fromWeek} 周",
            ScheduleDateUtils.formatDayShort(tweak.fromDayOfWeek),
            ScheduleDateUtils.formatSectionRange(tweak.fromStartSection, tweak.fromSectionSpan),
            loc
        ).filter { it.isNotBlank() }.joinToString(" · ")
    }

    fun formatSingleToLine(tweak: ScheduleTweakEntity): String {
        if (tweak.kind == TweakKind.SINGLE_CANCEL.id || tweak.toWeek == null || tweak.toDayOfWeek == null) {
            return "停课（本周不上）"
        }
        val loc = tweak.toLocation.trim().trimStart('@', '＠')
        return listOf(
            "第 ${tweak.toWeek} 周",
            ScheduleDateUtils.formatDayShort(tweak.toDayOfWeek),
            ScheduleDateUtils.formatSectionRange(
                tweak.toStartSection ?: tweak.fromStartSection,
                tweak.toSectionSpan ?: tweak.fromSectionSpan
            ),
            loc
        ).filter { it.isNotBlank() }.joinToString(" · ")
    }

    /**
     * 汇总所有由「单课调课」或「整天调课」移入的课程 ID，用于在课表与重课弹层统一显示「调」角标。
     */
    fun collectTweakedCourseIds(tweaks: List<ScheduleTweakEntity>): Set<String> {
        val ids = linkedSetOf<String>()
        for (tw in tweaks) {
            when (TweakKind.fromId(tw.kind)) {
                TweakKind.SINGLE_MOVE -> tw.tweakedCourseId?.let { ids.add(it) }
                TweakKind.DAY_MOVE -> {
                    val ops = decodeSnapshot(tw.snapshotJson).dayOps
                    for (op in ops) {
                        when (op.opType) {
                            "split_move" -> op.createdCourseId?.let { ids.add(it) }
                            "inplace_move" -> ids.add(op.originCourseId)
                        }
                    }
                }
                TweakKind.SINGLE_CANCEL -> Unit
            }
        }
        return ids
    }

    /**
     * 查找某课程当前生效的调课记录：单课调课优先于整天调课。
     */
    fun findActiveTweakForCourse(
        tweaks: List<ScheduleTweakEntity>,
        courseId: String
    ): ScheduleTweakEntity? {
        tweaks.firstOrNull {
            it.kind == TweakKind.SINGLE_MOVE.id && it.tweakedCourseId == courseId
        }?.let { return it }

        return tweaks.firstOrNull { tw ->
            if (tw.kind != TweakKind.DAY_MOVE.id) return@firstOrNull false
            decodeSnapshot(tw.snapshotJson).dayOps.any { op ->
                (op.opType == "split_move" && op.createdCourseId == courseId) ||
                    (op.opType == "inplace_move" && op.originCourseId == courseId)
            }
        }
    }

    /**
     * 汇总所有整天调课移入的目标槽位 `(weekNumber, dayOfWeek)`，供课表列头展示「补」角标。
     */
    fun collectMakeupTargetSlots(tweaks: List<ScheduleTweakEntity>): Set<Pair<Int, Int>> {
        val slots = linkedSetOf<Pair<Int, Int>>()
        for (tw in tweaks) {
            if (tw.kind != TweakKind.DAY_MOVE.id) continue
            val toW = tw.toWeek
            val toD = tw.toDayOfWeek
            if (toW != null && toD != null) {
                slots.add(toW to toD)
            }
            if (DayTweakMode.fromId(tw.mode) == DayTweakMode.EXCHANGE) {
                slots.add(tw.fromWeek to tw.fromDayOfWeek)
            }
        }
        return slots
    }

    data class ReplayedTweaksResult(
        val courses: List<Pair<CourseEntity, List<Int>>>,
        val tweaks: List<ScheduleTweakEntity>
    )

    /**
     * 教务重导课表（`syncWustPortal`）后，按时间顺序在新导入的原始课程上无损重放用户已配置的调课/停课/整天补课，
     * 防止用户为查新成绩或新考试而点击「更新教务」时静默清空国庆等调休安排。
     */
    fun replayTweaksOnSyncedCourses(
        tableId: String,
        syncedItems: List<Pair<CourseEntity, List<Int>>>,
        oldTweaks: List<ScheduleTweakEntity>
    ): ReplayedTweaksResult {
        if (oldTweaks.isEmpty() || syncedItems.isEmpty()) {
            return ReplayedTweaksResult(courses = syncedItems, tweaks = emptyList())
        }

        fun applyMutation(
            list: List<CourseWithWeeks>,
            plan: CourseMutationPlan
        ): List<CourseWithWeeks> {
            val map = list.associateBy { it.course.id }.toMutableMap()
            plan.deleteCourseIds.forEach { map.remove(it) }
            plan.upsertCourses.forEach { (entity, weeks) ->
                val cleanWeeks = weeks.distinct().filter { it >= 1 }.sorted()
                if (cleanWeeks.isEmpty()) {
                    map.remove(entity.id)
                } else {
                    map[entity.id] = CourseWithWeeks(
                        course = entity,
                        weeks = cleanWeeks.map { CourseWeekEntity(entity.id, it) },
                        bindings = emptyList()
                    )
                }
            }
            return map.values.toList()
        }

        var working = syncedItems.map { (entity, weeks) ->
            CourseWithWeeks(
                course = entity,
                weeks = weeks.distinct().filter { it >= 1 }.sorted().map { CourseWeekEntity(entity.id, it) },
                bindings = emptyList()
            )
        }
        val keptTweaks = mutableListOf<ScheduleTweakEntity>()

        for (tw in oldTweaks.sortedBy { it.createdAtMs }) {
            when (TweakKind.fromId(tw.kind)) {
                TweakKind.SINGLE_MOVE -> {
                    val orig = working.firstOrNull { it.course.id == tw.originCourseId }
                        ?: working.firstOrNull {
                            it.course.dayOfWeek == tw.fromDayOfWeek &&
                                it.course.startSection == tw.fromStartSection &&
                                it.course.name.trim() == tw.courseName.trim()
                        }
                    if (orig != null && tw.fromWeek in orig.weekNumbers) {
                        val plan = planSingleCourseMove(
                            original = orig,
                            existingTweak = null,
                            fromWeek = tw.fromWeek,
                            targetWeek = tw.toWeek ?: tw.fromWeek,
                            targetDayOfWeek = tw.toDayOfWeek ?: tw.fromDayOfWeek,
                            targetStartSection = tw.toStartSection ?: tw.fromStartSection,
                            targetSectionSpan = tw.toSectionSpan ?: tw.fromSectionSpan,
                            targetLocation = tw.toLocation,
                            targetTeacher = tw.toTeacher,
                            newCourseId = tw.tweakedCourseId ?: "c_tw_${tw.id}",
                            newTweakId = tw.id,
                            nowMs = tw.createdAtMs,
                            allCourses = working
                        )
                        working = applyMutation(working, plan)
                        plan.upsertTweak?.let { keptTweaks += it }
                    }
                }

                TweakKind.SINGLE_CANCEL -> {
                    val orig = working.firstOrNull { it.course.id == tw.originCourseId }
                        ?: working.firstOrNull {
                            it.course.dayOfWeek == tw.fromDayOfWeek &&
                                it.course.startSection == tw.fromStartSection &&
                                it.course.name.trim() == tw.courseName.trim()
                        }
                    if (orig != null && tw.fromWeek in orig.weekNumbers) {
                        val plan = planSingleCourseCancel(
                            original = orig,
                            existingTweak = null,
                            targetWeek = tw.fromWeek,
                            newTweakId = tw.id,
                            nowMs = tw.createdAtMs
                        )
                        working = applyMutation(working, plan)
                        plan.upsertTweak?.let { keptTweaks += it }
                    }
                }

                TweakKind.DAY_MOVE -> {
                    val toW = tw.toWeek ?: continue
                    val toD = tw.toDayOfWeek ?: continue
                    val payload = decodeSnapshot(tw.snapshotJson)
                    val savedIds = ArrayDeque(payload.dayOps.mapNotNull { it.createdCourseId })
                    var seq = 0
                    val plan = planDayTweak(
                        mode = DayTweakMode.fromId(tw.mode),
                        tableId = tableId,
                        courses = working,
                        fromWeek = tw.fromWeek,
                        fromDayOfWeek = tw.fromDayOfWeek,
                        toWeek = toW,
                        toDayOfWeek = toD,
                        fromDateLabel = payload.fromDateLabel.ifBlank {
                            "第${tw.fromWeek}周 ${ScheduleDateUtils.formatDayShort(tw.fromDayOfWeek)}"
                        },
                        toDateLabel = payload.toDateLabel.ifBlank {
                            "第${toW}周 ${ScheduleDateUtils.formatDayShort(toD)}"
                        },
                        newCourseIdProvider = {
                            if (savedIds.isNotEmpty()) savedIds.removeFirst() else "c_day_${tw.id}_${++seq}"
                        },
                        newTweakId = tw.id,
                        nowMs = tw.createdAtMs
                    )
                    if (plan != null) {
                        working = applyMutation(working, plan)
                        plan.upsertTweak?.let { keptTweaks += it }
                    }
                }
            }
        }

        val finalPairs = working
            .map { it.course to it.weekNumbers }
            .filter { it.second.isNotEmpty() }
        return ReplayedTweaksResult(courses = finalPairs, tweaks = keptTweaks)
    }

    /**
     * 汇总所有由调课拆分派生出的临时课程 ID（区别于用户手动新建的课程 ID）。
     */
    fun collectSplitCreatedCourseIds(tweaks: List<ScheduleTweakEntity>): Set<String> {
        val ids = linkedSetOf<String>()
        for (tw in tweaks) {
            when (TweakKind.fromId(tw.kind)) {
                TweakKind.SINGLE_MOVE -> {
                    val tid = tw.tweakedCourseId
                    if (!tid.isNullOrBlank() && tid != tw.originCourseId) {
                        ids.add(tid)
                    }
                }
                TweakKind.DAY_MOVE -> {
                    decodeSnapshot(tw.snapshotJson).dayOps.forEach { op ->
                        op.createdCourseId?.takeIf { it.isNotBlank() }?.let { ids.add(it) }
                    }
                }
                TweakKind.SINGLE_CANCEL -> Unit
            }
        }
        return ids
    }

    /**
     * 在内存中按时间逆序回滚已有调课记录，还原重放前的基准课程状态（保留原地的 displayPriority 等属性）。
     */
    fun revertTweaksInMemory(
        currentCourses: List<CourseWithWeeks>,
        tweaks: List<ScheduleTweakEntity>
    ): List<CourseWithWeeks> {
        if (tweaks.isEmpty() || currentCourses.isEmpty()) return currentCourses
        var working = currentCourses
        for (tw in tweaks.sortedByDescending { it.createdAtMs }) {
            val plan = planRevertTweak(tw, working)
            val map = working.associateBy { it.course.id }.toMutableMap()
            plan.deleteCourseIds.forEach { map.remove(it) }
            plan.upsertCourses.forEach { (entity, weeks) ->
                val cleanWeeks = weeks.distinct().filter { it >= 1 }.sorted()
                if (cleanWeeks.isEmpty()) {
                    map.remove(entity.id)
                } else {
                    map[entity.id] = CourseWithWeeks(
                        course = entity,
                        weeks = cleanWeeks.map { CourseWeekEntity(entity.id, it) },
                        bindings = map[entity.id]?.bindings.orEmpty()
                    )
                }
            }
            working = map.values.toList()
        }
        return working
    }
}
