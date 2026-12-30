package ru.vox.assistant.ui.plan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.assistant.R
import ru.vox.assistant.data.PlanTask
import ru.vox.assistant.data.PlanTaskStatus

class PlanListFormattingTest {

    private val ru: (Int) -> String = { id ->
        when (id) {
            R.string.plan_status_in_progress -> "Активна"
            R.string.plan_status_paused -> "На паузе"
            R.string.plan_status_planned -> "Запланировано"
            R.string.plan_status_completed -> "Выполнено"
            R.string.plan_status_cancelled -> "Отменена"
            R.string.plan_section_done -> "Выполненные"
            else -> error("unexpected string id $id")
        }
    }

    @Test
    fun statusLabels_matchCompactCopy() {
        assertEquals("Активна", PlanListFormatting.statusLabel(PlanTaskStatus.IN_PROGRESS, ru))
        assertEquals("На паузе", PlanListFormatting.statusLabel(PlanTaskStatus.PAUSED, ru))
        assertEquals("Запланировано", PlanListFormatting.statusLabel(PlanTaskStatus.PLANNED, ru))
        assertEquals("Выполнено", PlanListFormatting.statusLabel(PlanTaskStatus.COMPLETED, ru))
        assertEquals("Отменена", PlanListFormatting.statusLabel(PlanTaskStatus.CANCELLED, ru))
    }

    @Test
    fun subtitle_includesLastStepWhenPresent() {
        val task = sample(status = PlanTaskStatus.PAUSED, lastStep = "Открываю Telegram")
        assertEquals("На паузе · Открываю Telegram", PlanListFormatting.subtitle(task, ru))
    }

    @Test
    fun subtitle_isStatusOnlyWithoutStep() {
        val task = sample(status = PlanTaskStatus.PLANNED, lastStep = null)
        assertEquals("Запланировано", PlanListFormatting.subtitle(task, ru))
    }

    @Test
    fun openTasks_excludeCompleted_andPreferActive() {
        val tasks = listOf(
            sample(id = "done", status = PlanTaskStatus.COMPLETED, updatedAt = 50),
            sample(id = "cancelled", status = PlanTaskStatus.CANCELLED, updatedAt = 45),
            sample(id = "planned", status = PlanTaskStatus.PLANNED, updatedAt = 40),
            sample(id = "paused", status = PlanTaskStatus.PAUSED, updatedAt = 30),
            sample(id = "active", status = PlanTaskStatus.IN_PROGRESS, updatedAt = 20),
        )
        val open = PlanListFormatting.openTasks(tasks)
        assertEquals(listOf("active", "paused", "planned"), open.map { it.id })
        val closed = PlanListFormatting.completedTasks(tasks)
        assertEquals(2, closed.size)
        assertTrue(closed.any { it.status == PlanTaskStatus.COMPLETED })
        assertTrue(closed.any { it.status == PlanTaskStatus.CANCELLED })
        assertFalse(PlanListFormatting.isOpen(PlanTaskStatus.COMPLETED))
        assertFalse(PlanListFormatting.isOpen(PlanTaskStatus.CANCELLED))
    }

    @Test
    fun completedLinkLabel_includesCount() {
        assertEquals("Выполненные · 3", PlanListFormatting.completedLinkLabel(3, ru))
        assertEquals("Выполненные", PlanListFormatting.completedLinkLabel(0, ru))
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
