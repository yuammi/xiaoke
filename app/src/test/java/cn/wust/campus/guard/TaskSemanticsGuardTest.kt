package cn.wust.campus.guard

import cn.wust.campus.data.db.TaskEntity
import cn.wust.campus.domain.TaskDisplayState
import cn.wust.campus.domain.TaskSemantics
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TaskSemanticsGuardTest {

    @Test
    fun platformSubmittedTask_isLockedAndCannotBeUnchecked() {
        val submitted = TaskEntity(
            id = "t1",
            source = "chaoxing",
            type = "作业",
            title = "第一章测验",
            platformStatus = TaskSemantics.STATUS_SUBMITTED,
            localDone = false
        )
        assertEquals(TaskDisplayState.PLATFORM_SUBMITTED, TaskSemantics.displayState(submitted))
        val outcome = TaskSemantics.toggle(submitted)
        assertFalse(outcome.changed)
        assertFalse(outcome.canUndo)
        assertEquals(submitted, outcome.updatedTask)
    }

    @Test
    fun externalUnsubmittedTask_localToggleKeepsPlatformStatusAndEmitsExactNotice() {
        val external = TaskEntity(
            id = "t2",
            source = "xigee",
            type = "实验",
            title = "实验二：进程调度",
            platformStatus = TaskSemantics.STATUS_UNSUBMITTED,
            localDone = false
        )
        val outcome = TaskSemantics.toggle(external)
        assertTrue(outcome.changed)
        assertTrue(outcome.canUndo)
        assertTrue(outcome.updatedTask.localDone)
        assertEquals(TaskSemantics.STATUS_UNSUBMITTED, outcome.updatedTask.platformStatus)
        assertEquals("本地已标完成，请注意平台情况", outcome.message)
        assertEquals(TaskDisplayState.LOCAL_MARKED, TaskSemantics.displayState(outcome.updatedTask))
    }

    @Test
    fun mergeSyncedTask_preservesLocalDoneUntilPlatformConfirmsSubmission() {
        val localMarked = TaskEntity(
            id = "t3",
            source = "chaoxing",
            type = "作业",
            title = "实验报告",
            platformStatus = TaskSemantics.STATUS_UNSUBMITTED,
            localDone = true
        )
        val incomingUnsubmitted = localMarked.copy(localDone = false, dueLabel = "明天截止")
        val merged1 = TaskSemantics.mergeSyncedTask(localMarked, incomingUnsubmitted)
        assertTrue(merged1.localDone)
        assertEquals(TaskSemantics.STATUS_UNSUBMITTED, merged1.platformStatus)

        val incomingSubmitted = localMarked.copy(platformStatus = TaskSemantics.STATUS_SUBMITTED, localDone = false)
        val merged2 = TaskSemantics.mergeSyncedTask(localMarked, incomingSubmitted)
        assertEquals(TaskSemantics.STATUS_SUBMITTED, merged2.platformStatus)
        assertFalse(merged2.localDone)
    }
}
