package cn.wust.campus.domain

import cn.wust.campus.data.db.TaskEntity

enum class TaskDisplayState {
    PENDING,
    PLATFORM_SUBMITTED,
    LOCAL_MARKED,
    MANUAL_DONE
}

data class TaskToggleOutcome(
    val updatedTask: TaskEntity,
    val changed: Boolean,
    val message: String,
    val canUndo: Boolean
)

/**
 * 待办三态语义引擎：
 * - 平台已交（submitted）：锁定不可取消，避免误以为能撤回提交
 * - 外部未交 + 本地已标（localDone）：显式提示「本地已标完成，请注意平台情况」，不修改平台状态
 * - 手动待办（manual）：自由切换完成态
 */
object TaskSemantics {
    const val STATUS_UNSUBMITTED = "unsubmitted"
    const val STATUS_SUBMITTED = "submitted"
    const val STATUS_MANUAL = "manual"
    const val LOCAL_DONE_NOTICE = "本地已标完成，请注意平台情况"

    fun displayState(task: TaskEntity): TaskDisplayState = when {
        task.platformStatus == STATUS_SUBMITTED -> TaskDisplayState.PLATFORM_SUBMITTED
        task.source == "manual" && task.localDone -> TaskDisplayState.MANUAL_DONE
        task.source != "manual" && task.localDone -> TaskDisplayState.LOCAL_MARKED
        else -> TaskDisplayState.PENDING
    }

    fun isHandled(task: TaskEntity): Boolean = displayState(task) != TaskDisplayState.PENDING

    fun sourceLabel(source: String): String =
        cn.wust.campus.platforms.PlatformCatalog.shortName(source)

    fun sourceActionLabel(source: String): String =
        cn.wust.campus.platforms.PlatformCatalog.actionLabel(source)

    fun toggle(task: TaskEntity): TaskToggleOutcome {
        if (task.platformStatus == STATUS_SUBMITTED) {
            return TaskToggleOutcome(
                updatedTask = task,
                changed = false,
                message = "${sourceLabel(task.source)}已显示提交，无法取消",
                canUndo = false
            )
        }
        val nextDone = !task.localDone
        val updated = task.copy(localDone = nextDone)
        val msg = when {
            task.source == "manual" && nextDone -> "已完成「${task.title}」"
            task.source == "manual" && !nextDone -> "已恢复为待处理"
            nextDone -> LOCAL_DONE_NOTICE
            else -> "已取消本地标记"
        }
        return TaskToggleOutcome(
            updatedTask = updated,
            changed = true,
            message = msg,
            canUndo = nextDone
        )
    }

    /**
     * 平台同步合并：保留用户本地勾选标记，若原平台已提交则自动升级为 SUBMITTED。
     */
    fun mergeSyncedTask(existing: TaskEntity?, incoming: TaskEntity): TaskEntity {
        if (existing == null) return incoming
        if (incoming.platformStatus == STATUS_SUBMITTED) {
            return incoming.copy(localDone = false)
        }
        return incoming.copy(localDone = existing.localDone)
    }
}
