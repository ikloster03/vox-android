package ru.vox.assistant.ui.plan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.assistant.data.PlanTask
import ru.vox.assistant.data.PlanTaskStatus
import ru.vox.core.agent.ActionRunSnapshot
import ru.vox.core.agent.ActionRunState

class PlanRunActionsTest {

    private val task = PlanTask(
        id = "t1",
        title = "T",
        details = "do",
        status = PlanTaskStatus.IN_PROGRESS,
    )

    @Test
    fun runningSnapshot_hidesResumeAndShowsStop() {
        val live = PlanRunActions.liveRunningTaskId(
            ActionRunSnapshot(state = ActionRunState.RUNNING, planTaskId = "t1"),
        )
        assertEquals("t1", live)
        assertFalse(PlanRunActions.canResume(task, live))
        assertTrue(PlanRunActions.canStop(task, live))
    }

    @Test
    fun idleSnapshot_afterFailedPause_showsResumeWithoutStop() {
        val live = PlanRunActions.liveRunningTaskId(
            ActionRunSnapshot(state = ActionRunState.IDLE, planTaskId = "t1"),
        )
        assertNull(live)
        assertTrue(PlanRunActions.canResume(task, live))
        assertFalse(PlanRunActions.canStop(task, live))
    }
}
