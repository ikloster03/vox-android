package ru.vox.assistant.ui.plan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.assistant.data.PlanTask
import ru.vox.assistant.data.PlanTaskStatus

class PlanListFormattingTest {

    @Test
    fun statusLabels_matchCompactCopy() {
        assertEquals("Активна", PlanListFormatting.statusLabel(PlanTaskStatus.IN_PROGRESS))
        assertEquals("На паузе", PlanListFormatting.statusLabel(PlanTaskStatus.PAUSED))
        assertEquals("Запланировано", PlanListFormatting.statusLabel(PlanTaskStatus.PLANNED))
        assertEquals("Выполнено", PlanListFormatting.statusLabel(PlanTaskStatus.COMPLETED))
    }

    @Test
    fun subtitle_includesLastStepWhenPresent() {
        val task = sample(status = PlanTaskStatus.PAUSED, lastStep = "Открываю Telegram")
        assertEquals("На паузе · Открываю Telegram", PlanListFormatting.subtitle(task))
    }

    @Test
    fun subtitle_isStatusOnlyWithoutStep() {
        val task = sample(status = PlanTaskStatus.PLANNED, lastStep = null)
        assertEquals("Запланировано", PlanListFormatting.subtitle(task))
    }

    @Test
    fun openTasks_excludeCompleted_andPreferActive() {
        val tasks = listOf(
            sample(id = "done", status = PlanTaskStatus.COMPLETED, updatedAt = 50),
            sample(id = "planned", status = PlanTaskStatus.PLANNED, updatedAt = 40),
            sample(id = "paused", status = PlanTaskStatus.PAUSED, updatedAt = 30),
            sample(id = "active", status = PlanTaskStatus.IN_PROGRESS, updatedAt = 20),
        )
        val open = PlanListFormatting.openTasks(tasks)
        assertEquals(listOf("active", "paused", "planned"), open.map { it.id })
        assertTrue(PlanListFormatting.completedTasks(tasks).all { it.status == PlanTaskStatus.COMPLETED })
        assertFalse(PlanListFormatting.isOpen(PlanTaskStatus.COMPLETED))
    }

    @Test
    fun completedLinkLabel_includesCount() {
        assertEquals("Выполненные · 3", PlanListFormatting.completedLinkLabel(3))
        assertEquals("Выполненные", PlanListFormatting.completedLinkLabel(0))
    }

    private fun sample(
        id: String = "1",
        status: PlanTaskStatus,
        lastStep: String? = null,
        updatedAt: Long = 1L,
    ): PlanTask = PlanTask(
        id = id,
        title = "Задача $id",
        details = "детали",
        status = status,
        lastCompletedStep = lastStep,
        updatedAt = updatedAt,
        createdAt = updatedAt,
    )
}
