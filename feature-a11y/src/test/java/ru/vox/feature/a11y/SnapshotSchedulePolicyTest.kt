package ru.vox.feature.a11y

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SnapshotSchedulePolicyTest {

    @Test
    fun idle_doesNotScheduleEventDistill() {
        assertFalse(SnapshotSchedulePolicy.shouldScheduleEventDistill(executionActive = false))
    }

    @Test
    fun activeRun_schedulesEventDistill() {
        assertTrue(SnapshotSchedulePolicy.shouldScheduleEventDistill(executionActive = true))
    }
}
