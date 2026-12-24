package ru.vox.assistant.ui.components

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.assistant.data.MemoryFactCategory

class VoxQuickAddLogicTest {
    @Test
    fun canSubmit_rejectsBlank() {
        assertFalse(VoxQuickAddLogic.canSubmit(""))
        assertFalse(VoxQuickAddLogic.canSubmit("   "))
        assertTrue(VoxQuickAddLogic.canSubmit("Купить молоко"))
    }

    @Test
    fun buildTaskPayload_requiresTitle_andParsesDates() {
        assertNull(
            VoxQuickAddLogic.buildTaskPayload(
                VoxQuickAddLogic.TaskQuickAddDraft(title = "  "),
            ),
        )
        val payload = VoxQuickAddLogic.buildTaskPayload(
            VoxQuickAddLogic.TaskQuickAddDraft(
                title = " Отчёт ",
                description = " квартал ",
                projectId = 7L,
                deadlineText = "2026-12-25 18:00",
            ),
        )
        assertNotNull(payload)
        assertEquals("Отчёт", payload!!.title)
        assertEquals("квартал", payload.description)
        assertEquals(7L, payload.projectId)
        assertNotNull(payload.deadlineMs)
    }

    @Test
    fun buildMemoryPayload_keepsCategory() {
        assertNull(
            VoxQuickAddLogic.buildMemoryPayload(
                VoxQuickAddLogic.MemoryQuickAddDraft(text = " "),
            ),
        )
        val payload = VoxQuickAddLogic.buildMemoryPayload(
            VoxQuickAddLogic.MemoryQuickAddDraft(
                text = " Любит чай ",
                category = MemoryFactCategory.PREFERENCES,
            ),
        )
        assertNotNull(payload)
        assertEquals("Любит чай", payload!!.text)
        assertEquals(MemoryFactCategory.PREFERENCES, payload.category)
    }

    @Test
    fun buildPlanPayload_allowsDetailsOnlyTitleFallback() {
        assertNull(
            VoxQuickAddLogic.buildPlanPayload(
                VoxQuickAddLogic.PlanQuickAddDraft(),
            ),
        )
        val fromDetails = VoxQuickAddLogic.buildPlanPayload(
            VoxQuickAddLogic.PlanQuickAddDraft(details = "Открыть Telegram"),
        )
        assertNotNull(fromDetails)
        assertEquals("Открыть Telegram", fromDetails!!.title)
        assertEquals("Открыть Telegram", fromDetails.details)

        val withNote = VoxQuickAddLogic.buildPlanPayload(
            VoxQuickAddLogic.PlanQuickAddDraft(
                title = "Позвонить",
                details = "Маме",
                scheduledNote = " завтра утром ",
            ),
        )
        assertEquals("Позвонить", withNote!!.title)
        assertEquals("Маме", withNote.details)
        assertEquals("завтра утром", withNote.scheduledNote)
    }
}
