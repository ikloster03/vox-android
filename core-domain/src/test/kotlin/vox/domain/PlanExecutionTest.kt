package vox.domain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PlanExecutionTest {
    private val id = TaskId("old-id")
    private val first = PlanRun(id, 1)
    private val second = PlanRun(id, 2)

    @Test
    fun legalEventsByPersistedStatus() {
        for (status in PlanStatus.entries) {
            val state = PlanExecution(TaskState(id, status), first)
            val allowed = when (status) {
                PlanStatus.PLANNED -> setOf(PlanEvent.START)
                PlanStatus.PAUSED -> setOf(PlanEvent.START, PlanEvent.STOP)
                PlanStatus.IN_PROGRESS -> PlanEvent.entries.toSet()
                PlanStatus.CANCELLED, PlanStatus.COMPLETED -> emptySet()
            }
            for (event in PlanEvent.entries) {
                val owner = if (event == PlanEvent.START) second else first
                assertEquals("$status $event", event in allowed, state.transition(owner, event) != null)
                assertNull(state.transition(owner.copy(task = TaskId("other")), event))
            }
        }
    }

    @Test
    fun confirmationAndCompetingOutcomes() {
        val active = PlanExecution(TaskState(id, PlanStatus.PLANNED)).transition(first, PlanEvent.START)!!
        val asking = active.transition(first, PlanEvent.ASK)!!
        assertTrue(asking.awaitingInput)
        val paused = asking.transition(first, PlanEvent.INTERRUPT)!!
        val resumed = paused.transition(second, PlanEvent.START)!!
        assertNull(resumed.transition(first, PlanEvent.VERIFIED))
        assertNull(resumed.transition(first, PlanEvent.START))
        val cancelled = resumed.transition(second, PlanEvent.STOP)!!
        assertNull(cancelled.transition(second, PlanEvent.VERIFIED))
        val completed = resumed.transition(second, PlanEvent.VERIFIED)!!
        assertNull(completed.transition(second, PlanEvent.STOP))
    }
}
