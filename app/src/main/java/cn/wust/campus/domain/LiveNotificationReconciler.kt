package cn.wust.campus.domain

import cn.wust.campus.data.prefs.LiveNotifyPriority
import cn.wust.campus.notify.LiveEventPayload

sealed interface LiveNotificationAction {
    data class Show(
        val primary: LiveEventPayload,
        val alternate: LiveEventPayload?,
        val clearPreferredId: Boolean = false
    ) : LiveNotificationAction

    data object KeepDismissed : LiveNotificationAction
    data object KeepPreview : LiveNotificationAction
    data object Cancel : LiveNotificationAction
}

/**
 * 实况通知（灵动岛）状态机单一真源（纯 Kotlin，零 Android 依赖）：
 * - 统一裁决并发事件（课前/上课 + 紧急待办）的主次排序与用户手动切换置顶；
 * - 当紧急待办被标完成、平台同步已交、到点过期、删课、放假或关闭开关导致已无活跃事件时，
 *   立即输出 Cancel 撤下通知，绝不让已完成任务残留在灵动岛上；
 * - 在空闲时段保留用户主动触发的纯预览测试卡片，避免调样式时被误清。
 */
object LiveNotificationReconciler {

    fun resolvePrimaryAndAlt(
        classEvent: LiveEventPayload?,
        urgentTodoEvent: LiveEventPayload?,
        priority: LiveNotifyPriority,
        preferredEventId: String? = null
    ): Pair<LiveEventPayload?, LiveEventPayload?> {
        if (classEvent == null && urgentTodoEvent == null) return null to null
        if (classEvent == null) return urgentTodoEvent to null
        if (urgentTodoEvent == null) return classEvent to null

        if (!preferredEventId.isNullOrBlank()) {
            if (preferredEventId == classEvent.id) return classEvent to urgentTodoEvent
            if (preferredEventId == urgentTodoEvent.id) return urgentTodoEvent to classEvent
        }

        return when (priority) {
            LiveNotifyPriority.CLASS_FIRST -> classEvent to urgentTodoEvent
            LiveNotifyPriority.URGENT_TODO_FIRST -> urgentTodoEvent to classEvent
        }
    }

    fun decideAction(
        liveEnabled: Boolean,
        classEvent: LiveEventPayload?,
        urgentTodoEvent: LiveEventPayload?,
        priority: LiveNotifyPriority,
        preferredEventId: String?,
        dismissedEventId: String?,
        isPreviewOnlyActive: Boolean,
        forceCancelIfIdle: Boolean
    ): LiveNotificationAction {
        if (!liveEnabled) return LiveNotificationAction.Cancel

        val (primary, alt) = resolvePrimaryAndAlt(
            classEvent = classEvent,
            urgentTodoEvent = urgentTodoEvent,
            priority = priority,
            preferredEventId = preferredEventId
        )

        if (primary == null) {
            return if (isPreviewOnlyActive && !forceCancelIfIdle) {
                LiveNotificationAction.KeepPreview
            } else {
                LiveNotificationAction.Cancel
            }
        }

        if (!dismissedEventId.isNullOrBlank() && dismissedEventId == primary.id) {
            return LiveNotificationAction.KeepDismissed
        }

        val stalePreferred = !preferredEventId.isNullOrBlank() &&
            preferredEventId != primary.id &&
            preferredEventId != alt?.id

        return LiveNotificationAction.Show(
            primary = primary,
            alternate = alt,
            clearPreferredId = stalePreferred
        )
    }
}
