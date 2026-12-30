package ru.vox.assistant.ui.tasks

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.core.data.tasks.VoxTask

class VoxTaskDetailLogicTest {
    private val task = VoxTask(
        id = 1L,
        title = "Старое",
        description = "d",
        projectId = 2L,
        projectName = "Дом",
        isCompleted = false,
        startTimeMs = null,
        endTimeMs = null,
        deadlineMs = null,
        createdAtMs = 1L,
        updatedAtMs = 1L,
        completedAtMs = null,
    )

    @Test
    fun draftFrom_copiesFields() {
        val draft = VoxTaskDetailLogic.draftFrom(task)
        assertEquals("Старое", draft.title)
        assertEquals("d", draft.description)
        assertTrue(draft.showDescription)
        assertEquals(2L, draft.projectId)
        assertFalse(draft.isCompleted)
    }

    @Test
    fun buildPatch_rejectsBlankTitle() {
        assertNull(
            VoxTaskDetailLogic.buildPatch(
                task,
                VoxTaskDetailLogic.Draft(title = "  "),
            ),
        )
    }

    @Test
    fun buildPatch_updatesChangedFields() {
        val patch = VoxTaskDetailLogic.buildPatch(
            task,
            VoxTaskDetailLogic.Draft(
                title = "Новое",
                description = "новое описание",
                projectId = null,
                deadlineText = "2026-12-26 09:00",
                isCompleted = true,
            ),
        )
        assertNotNull(patch)
        assertEquals("Новое", patch!!.title)
        assertEquals(null, patch.project?.projectId)
        assertEquals("новое описание", patch.description?.value)
        assertNotNull(patch.deadlineMs?.value)
        assertEquals(true, patch.isCompleted)
    }

    @Test
    fun canSave_requiresTitle() {
        assertFalse(VoxTaskDetailLogic.canSave(VoxTaskDetailLogic.Draft(title = " ")))
        assertTrue(VoxTaskDetailLogic.canSave(VoxTaskDetailLogic.Draft(title = "Ok")))
    }
}
