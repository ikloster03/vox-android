package vox.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class TaskStateTest {
    @Test
    fun planLookupPrefersOnlyUnfinishedTasks() {
        assertEquals(
            listOf(PlanStatus.PLANNED, PlanStatus.IN_PROGRESS, PlanStatus.PAUSED),
            PlanStatus.entries.filter { it.unfinished },
        )
    }
}
