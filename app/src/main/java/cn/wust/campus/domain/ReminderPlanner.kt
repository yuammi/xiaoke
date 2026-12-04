package cn.wust.campus.domain

import cn.wust.campus.data.db.CourseTableEntity
import cn.wust.campus.data.db.CourseWithWeeks
import cn.wust.campus.data.db.HolidayRuleEntity
import cn.wust.campus.data.db.PeriodTimeEntity
import cn.wust.campus.data.db.TaskEntity
import cn.wust.campus.data.prefs.AppSettings
import cn.wust.campus.data.prefs.LiveRefreshMode
import cn.wust.campus.notify.LiveEventPayload
import java.time.Instant
import java.time.ZoneId
import kotlin.math.ceil

data class ActiveClassWindow(
    val courseId: String,
    val courseName: String,
    val location: String,
    val startTimeText: String,
    val endTimeText: String,
    val classStartMs: Long,
    val classEndMs: Long,
    val leadMinutes: Int,
    val inClass: Boolean
) {
    val eventId: String get() = "class_${courseId}_${classStartMs}"
}

data class PlannedClassReminder(
    val triggerAtMs: Long,
    val classStartMs: Long,
    val classEndMs: Long,
    val courseId: String,
    val courseName: String,
    val location: String,
    val startTimeText: String,
    val endTimeText: String,
    val leadMinutes: Int
)

data class PlannedDeadlineReminder(
    val triggerAtMs: Long,
    val taskId: String,
    val taskTitle: String,
    val source: String,
    val courseName: String,
    val dueEpochMs: Long,
    val dueExact: String,
    val leadHours: Int
)

data class ReminderPlan(
    val activeClassWindow: ActiveClassWindow?,
    val nextClassReminder: PlannedClassReminder?,
    val nextClassEndMs: Long?,
    val nextLiveRefreshAtMs: Long?,
    val nextDeadlineReminder: PlannedDeadlineReminder?,
    val activeUrgentTask: TaskEntity?,
    val nextDismissedWakeupAtMs: Long? = null
)

/**
 * 纯 Kotlin 后台提醒调度规划器（零 Android 依赖）。
 * 统一计算：
 * 1. 当前处于课前提醒或上课中窗口的活跃课程（支持中途立即上岛与准点切换「课前提醒 -> 上课进度」）；
 * 2. 未来 7 天内最近一次课前实况提醒触发时刻（自动跳过放假日并遵循调休补课映射）；
 * 3. 活跃窗口内的下一次静默刷新时刻（实时 / 均衡 / 省电三档，无活跃窗口时 0 唤醒）；
 * 4. 课程窗口结束收起时刻（遵循 inClassProgress 开关）与 24h/3h 待办截止提醒。
 */
object ReminderPlanner {
    private const val MIN_FUTURE_MARGIN_MS = 5_000L
    private const val EXPIRY_JITTER_GRACE_MS = 2_000L
    private const val HOUR_MS = 3_600_000L
    private const val MINUTE_MS = 60_000L
    private const val FIVE_MINUTES_MS = 5L * MINUTE_MS
    private const val FIFTEEN_MINUTES_MS = 15L * MINUTE_MS
    const val URGENT_LIVE_WINDOW_HOURS = 6L

    fun planNext(
        nowMs: Long,
        zoneId: ZoneId,
        table: CourseTableEntity?,
        courses: List<CourseWithWeeks>,
        periods: List<PeriodTimeEntity>,
        holidays: List<HolidayRuleEntity>,
        tasks: List<TaskEntity>,
        settings: AppSettings,
        lookaheadDays: Int = 7
    ): ReminderPlan {
        val periodByNum = periods.associateBy { it.number }
        val liveActive = settings.liveNotify.enabled || settings.liveNotify.fallbackOngoing

        var activeClass: ActiveClassWindow? = null
        var nextClass: PlannedClassReminder? = null
        var nextClassEndMs: Long? = null

        if (table != null && courses.isNotEmpty() && liveActive) {
            val leadMinutes = settings.liveNotify.leadMinutes.coerceIn(5, 120)
            val includeInClass = settings.liveNotify.inClassProgress
            val baseDate = Instant.ofEpochMilli(nowMs).atZone(zoneId).toLocalDate()
            for (dayOffset in 0..lookaheadDays.coerceAtLeast(0)) {
                val date = baseDate.plusDays(dayOffset.toLong())
                val dayAgenda = DailyAgendaResolver.resolveDayAgenda(
                    date = date,
                    semesterStartDate = table.semesterStartDate,
                    totalWeeks = table.totalWeeks,
                    courses = courses,
                    holidays = holidays
                )
                if (dayAgenda.courses.isEmpty()) continue
                for (cw in dayAgenda.courses) {
                    val startP = periodByNum[cw.course.startSection] ?: continue
                    val endSection = cw.course.startSection + cw.course.sectionSpan - 1
                    val endP = periodByNum[endSection] ?: startP
                    val startTime = DailyAgendaResolver.parseTimeOrNull(startP.startTime) ?: continue
                    val endTime = DailyAgendaResolver.parseTimeOrNull(endP.endTime) ?: continue

                    val startMs = date.atTime(startTime).atZone(zoneId).toInstant().toEpochMilli()
                    val endMs = date.atTime(endTime).atZone(zoneId).toInstant().toEpochMilli()
                    val triggerMs = startMs - leadMinutes * MINUTE_MS
                    val windowEndMs = if (includeInClass) endMs else startMs

                    // 当前处于课前提醒窗口或（开启课中进度时）上课中
                    if (nowMs in triggerMs until windowEndMs) {
                        val candidate = ActiveClassWindow(
                            courseId = cw.course.id,
                            courseName = cw.course.name,
                            location = cw.course.location,
                            startTimeText = startP.startTime,
                            endTimeText = endP.endTime,
                            classStartMs = startMs,
                            classEndMs = endMs,
                            leadMinutes = leadMinutes,
                            inClass = nowMs >= startMs
                        )
                        if (activeClass == null || startMs < activeClass.classStartMs) {
                            activeClass = candidate
                        }
                        if (nextClassEndMs == null || windowEndMs < nextClassEndMs) {
                            nextClassEndMs = windowEndMs
                        }
                    }

                    if (triggerMs > nowMs) {
                        val effectiveTriggerMs = if (triggerMs > nowMs + MIN_FUTURE_MARGIN_MS) {
                            triggerMs
                        } else {
                            maxOf(triggerMs + EXPIRY_JITTER_GRACE_MS, nowMs + MIN_FUTURE_MARGIN_MS + 1_000L)
                        }
                        if (nextClass == null || effectiveTriggerMs < nextClass.triggerAtMs) {
                            nextClass = PlannedClassReminder(
                                triggerAtMs = effectiveTriggerMs,
                                classStartMs = startMs,
                                classEndMs = endMs,
                                courseId = cw.course.id,
                                courseName = cw.course.name,
                                location = cw.course.location,
                                startTimeText = startP.startTime,
                                endTimeText = endP.endTime,
                                leadMinutes = leadMinutes
                            )
                        }
                    }
                }
                if (nextClass != null && dayOffset > 0) break
            }
        }

        val pendingTasks = tasks.filter { !TaskSemantics.isHandled(it) }
        val deadlineCandidates = mutableListOf<PlannedDeadlineReminder>()
        for (task in pendingTasks) {
            val dueMs = task.dueEpochMs ?: continue
            if (dueMs <= nowMs) continue
            if (settings.notify24h) {
                val t24 = dueMs - 24L * HOUR_MS
                if (t24 > nowMs + MIN_FUTURE_MARGIN_MS) {
                    deadlineCandidates += PlannedDeadlineReminder(
                        triggerAtMs = t24,
                        taskId = task.id,
                        taskTitle = task.title,
                        source = task.source,
                        courseName = task.courseName,
                        dueEpochMs = dueMs,
                        dueExact = task.dueExact,
                        leadHours = 24
                    )
                }
            }
            if (settings.notify3h) {
                val t3 = dueMs - 3L * HOUR_MS
                if (t3 > nowMs + MIN_FUTURE_MARGIN_MS) {
                    deadlineCandidates += PlannedDeadlineReminder(
                        triggerAtMs = t3,
                        taskId = task.id,
                        taskTitle = task.title,
                        source = task.source,
                        courseName = task.courseName,
                        dueEpochMs = dueMs,
                        dueExact = task.dueExact,
                        leadHours = 3
                    )
                }
            }
        }
        val nextDeadline = deadlineCandidates.minByOrNull { it.triggerAtMs }

        val activeUrgentTask = if (settings.liveNotify.urgentTodoAlert && liveActive) {
            pendingTasks
                .filter { task ->
                    val dueMs = task.dueEpochMs
                    if (dueMs != null) {
                        dueMs > nowMs && dueMs - nowMs <= URGENT_LIVE_WINDOW_HOURS * HOUR_MS
                    } else {
                        task.dueBucket == "urgent"
                    }
                }
                .minByOrNull { it.dueEpochMs ?: Long.MAX_VALUE }
        } else {
            null
        }

        val nextUrgentEntryAtMs = if (settings.liveNotify.urgentTodoAlert && liveActive && activeUrgentTask == null) {
            pendingTasks
                .mapNotNull { task ->
                    val dueMs = task.dueEpochMs ?: return@mapNotNull null
                    if (dueMs - nowMs <= URGENT_LIVE_WINDOW_HOURS * HOUR_MS) return@mapNotNull null
                    val entryMs = dueMs - URGENT_LIVE_WINDOW_HOURS * HOUR_MS
                    if (entryMs > nowMs + MIN_FUTURE_MARGIN_MS) {
                        entryMs + EXPIRY_JITTER_GRACE_MS
                    } else {
                        maxOf(entryMs + EXPIRY_JITTER_GRACE_MS, nowMs + MIN_FUTURE_MARGIN_MS + 1_000L)
                    }
                }
                .minOrNull()
        } else {
            null
        }

        val nextDismissedWakeupAtMs = if (settings.liveNotify.urgentTodoAlert && liveActive && activeUrgentTask != null) {
            val activeDueMs = activeUrgentTask.dueEpochMs
            if (activeDueMs != null && activeDueMs > nowMs) {
                val afterActiveExpiryMs = maxOf(activeDueMs + EXPIRY_JITTER_GRACE_MS, nowMs + MIN_FUTURE_MARGIN_MS + 1_000L)
                pendingTasks
                    .asSequence()
                    .filter { it.id != activeUrgentTask.id }
                    .mapNotNull { other ->
                        val otherDue = other.dueEpochMs
                        when {
                            otherDue == null && other.dueBucket == "urgent" -> afterActiveExpiryMs
                            otherDue != null && otherDue > activeDueMs -> {
                                val otherEntry = otherDue - URGENT_LIVE_WINDOW_HOURS * HOUR_MS + EXPIRY_JITTER_GRACE_MS
                                maxOf(afterActiveExpiryMs, otherEntry)
                            }
                            else -> null
                        }
                    }
                    .minOrNull()
            } else {
                null
            }
        } else {
            nextUrgentEntryAtMs
        }

        val nextLiveRefreshAtMs = if (liveActive) {
            computeNextLiveRefreshAtMs(
                nowMs = nowMs,
                activeClass = activeClass,
                activeUrgentTask = activeUrgentTask,
                inClassProgress = settings.liveNotify.inClassProgress,
                refreshMode = settings.liveNotify.refreshMode,
                nextUrgentEntryAtMs = nextUrgentEntryAtMs
            )
        } else {
            null
        }

        return ReminderPlan(
            activeClassWindow = activeClass,
            nextClassReminder = nextClass,
            nextClassEndMs = nextClassEndMs,
            nextLiveRefreshAtMs = nextLiveRefreshAtMs,
            nextDeadlineReminder = nextDeadline,
            activeUrgentTask = activeUrgentTask,
            nextDismissedWakeupAtMs = nextDismissedWakeupAtMs
        )
    }

    /**
     * 依据当前活跃窗口与用户选择的刷新模式（实时 / 均衡 / 省电）计算下一次链式静默刷新时刻；
     * 无活跃窗口且无即将进入 6h 紧急窗口的待办时返回 null（0 次后台唤醒）；
     * 紧急待办收起时刻自动延后 2 秒，抗 AlarmManager 提前唤醒抖动。
     */
    fun computeNextLiveRefreshAtMs(
        nowMs: Long,
        activeClass: ActiveClassWindow?,
        activeUrgentTask: TaskEntity?,
        inClassProgress: Boolean,
        refreshMode: LiveRefreshMode,
        nextUrgentEntryAtMs: Long? = null
    ): Long? {
        val classCandidate: Long? = if (activeClass != null) {
            val windowEndMs = if (inClassProgress) activeClass.classEndMs else activeClass.classStartMs
            if (nowMs >= windowEndMs - MIN_FUTURE_MARGIN_MS) {
                null
            } else {
                val nextBoundaryMs = if (!activeClass.inClass) activeClass.classStartMs else activeClass.classEndMs
                val raw = when (refreshMode) {
                    LiveRefreshMode.REALTIME -> {
                        minOf(nextAlignedTick(nowMs, MINUTE_MS), nextBoundaryMs)
                    }
                    LiveRefreshMode.BALANCED -> {
                        val remainingToBoundary = nextBoundaryMs - nowMs
                        if (remainingToBoundary <= FIVE_MINUTES_MS) {
                            minOf(nextAlignedTick(nowMs, MINUTE_MS), nextBoundaryMs)
                        } else {
                            val fiveMinMark = nextBoundaryMs - FIVE_MINUTES_MS
                            val next5m = nextAlignedTick(nowMs, FIVE_MINUTES_MS)
                            minOf(next5m, fiveMinMark)
                        }
                    }
                    LiveRefreshMode.POWER_SAVER -> {
                        // 省电模式仅在「课前 -> 课中」切换点触发一次，课中不再中间唤醒，直至下课收起
                        if (!activeClass.inClass && inClassProgress) activeClass.classStartMs else null
                    }
                }
                raw?.takeIf { it > nowMs + MIN_FUTURE_MARGIN_MS && it < windowEndMs - MIN_FUTURE_MARGIN_MS }
            }
        } else {
            null
        }

        val urgentCandidate: Long? = activeUrgentTask?.dueEpochMs?.let { urgentDueMs ->
            if (urgentDueMs <= nowMs) {
                null
            } else {
                val cleanupAtMs = maxOf(urgentDueMs + EXPIRY_JITTER_GRACE_MS, nowMs + MIN_FUTURE_MARGIN_MS + 1_000L)
                val remMs = urgentDueMs - nowMs
                val raw = when (refreshMode) {
                    LiveRefreshMode.REALTIME -> {
                        if (remMs <= MINUTE_MS) {
                            cleanupAtMs
                        } else {
                            val step = if (remMs <= HOUR_MS) MINUTE_MS else FIFTEEN_MINUTES_MS
                            minOf(nextAlignedTick(nowMs, step), cleanupAtMs)
                        }
                    }
                    LiveRefreshMode.BALANCED -> {
                        if (remMs <= FIVE_MINUTES_MS) {
                            cleanupAtMs
                        } else {
                            val step = if (remMs <= 30L * MINUTE_MS) FIVE_MINUTES_MS else FIFTEEN_MINUTES_MS
                            minOf(nextAlignedTick(nowMs, step), cleanupAtMs)
                        }
                    }
                    LiveRefreshMode.POWER_SAVER -> cleanupAtMs
                }
                raw.takeIf { it > nowMs + MIN_FUTURE_MARGIN_MS }
            }
        } ?: nextUrgentEntryAtMs?.takeIf { it > nowMs + MIN_FUTURE_MARGIN_MS }

        return listOfNotNull(classCandidate, urgentCandidate).minOrNull()
    }

    private fun nextAlignedTick(nowMs: Long, intervalMs: Long): Long {
        val next = ((nowMs / intervalMs) + 1L) * intervalMs
        return if (next - nowMs < MIN_FUTURE_MARGIN_MS) next + intervalMs else next
    }

    fun buildClassLivePayload(nowMs: Long, window: ActiveClassWindow): LiveEventPayload =
        buildClassLivePayload(
            nowMs = nowMs,
            courseId = window.courseId,
            courseName = window.courseName,
            location = window.location,
            startTimeText = window.startTimeText,
            endTimeText = window.endTimeText,
            classStartMs = window.classStartMs,
            classEndMs = window.classEndMs,
            leadMinutes = window.leadMinutes
        )

    fun buildClassLivePayload(
        nowMs: Long,
        courseId: String,
        courseName: String,
        location: String,
        startTimeText: String,
        endTimeText: String,
        classStartMs: Long,
        classEndMs: Long,
        leadMinutes: Int
    ): LiveEventPayload {
        val safeLeadMs = leadMinutes.coerceAtLeast(1) * MINUTE_MS
        val inClass = nowMs >= classStartMs && nowMs < classEndMs
        val sessionId = "class_${courseId}_${classStartMs}"
        return if (inClass) {
            val total = (classEndMs - classStartMs).coerceAtLeast(MINUTE_MS)
            val elapsed = (nowMs - classStartMs).coerceIn(0L, total)
            val pct = ((elapsed * 100L) / total).toInt().coerceIn(5, 99)
            val remainMin = ceil((classEndMs - nowMs).toDouble() / MINUTE_MS).toInt().coerceAtLeast(1)
            LiveEventPayload(
                id = sessionId,
                tag = "上课进度",
                title = courseName,
                subtitle = listOf(location.ifBlank { "教室未定" }, "$endTimeText 下课").joinToString(" · "),
                badge = "剩 ${remainMin} 分",
                progressPercent = pct,
                isUrgentTodo = false,
                targetTimeMillis = classEndMs,
                location = location
            )
        } else {
            val remainMs = (classStartMs - nowMs).coerceAtLeast(0L)
            val remainMin = ceil(remainMs.toDouble() / MINUTE_MS).toInt().coerceAtLeast(1)
            val pct = (((safeLeadMs - remainMs).coerceIn(0L, safeLeadMs) * 100L) / safeLeadMs).toInt().coerceIn(8, 95)
            LiveEventPayload(
                id = sessionId,
                tag = "课前提醒",
                title = courseName,
                subtitle = listOf(location.ifBlank { "教室未定" }, "$startTimeText 上课").joinToString(" · "),
                badge = "${remainMin} 分钟后",
                progressPercent = pct,
                isUrgentTodo = false,
                targetTimeMillis = classStartMs,
                location = location
            )
        }
    }

    fun buildUrgentTaskLivePayload(nowMs: Long, task: TaskEntity): LiveEventPayload {
        val dueMs = task.dueEpochMs
        val badge = TaskDeadlineFormatter.resolve(task, nowMs = nowMs, compact = true).label
            .ifBlank { "即将截止" }
        val pct = if (dueMs != null && dueMs > nowMs) {
            val windowMs = URGENT_LIVE_WINDOW_HOURS * HOUR_MS
            val elapsed = (windowMs - (dueMs - nowMs)).coerceIn(0L, windowMs)
            ((elapsed * 100L) / windowMs).toInt().coerceIn(15, 96)
        } else {
            80
        }
        return LiveEventPayload(
            id = "todo_${task.id}",
            tag = "${TaskSemantics.sourceLabel(task.source)}待办",
            title = task.title,
            subtitle = listOf(task.courseName, task.dueExact.ifBlank { task.dueLabel })
                .filter { it.isNotBlank() }
                .joinToString(" · "),
            badge = badge,
            progressPercent = pct,
            isUrgentTodo = true,
            targetTimeMillis = dueMs
        )
    }
}
