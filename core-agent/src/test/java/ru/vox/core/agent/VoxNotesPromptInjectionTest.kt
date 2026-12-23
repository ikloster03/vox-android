package ru.vox.core.agent

import org.junit.Assert.assertTrue
import org.junit.Test

class VoxNotesPromptInjectionTest {

    @Test
    fun russianDefaultPrompt_mentionsVoxNotesOfflineAndPreserveRules() {
        val prompt = AgentOrchestrator.DEFAULT_SYSTEM_PROMPT
        assertTrue(prompt.contains("vox_notes_create"))
        assertTrue(prompt.contains("vox_notes_list"))
        assertTrue(prompt.contains("vox_notes_open"))
        assertTrue(prompt.contains("vox_notes_read"))
        assertTrue(prompt.contains("vox_notes_navigate"))
        assertTrue(prompt.contains("vox_notes_search"))
        assertTrue(prompt.contains("vox_notes_edit"))
        assertTrue(prompt.contains("vox_notes_delete"))
        assertTrue(prompt.contains("vox_notes_notebooks"))
        assertTrue(prompt.contains("vox_notes_share"))
        assertTrue(prompt.contains("preserve_original_text"))
        assertTrue(
            prompt.contains("спроси разрешение") ||
                prompt.contains("спроси разрешение ПЕРЕД"),
        )
    }

    @Test
    fun englishSystemPrompt_mentionsVoxNotesOfflineAndPreserveRules() {
        val prompt = AgentSystemPrompts.forLocale(AgentLocale.EN)
        assertTrue(prompt.contains("vox_notes_create"))
        assertTrue(prompt.contains("vox_notes_list"))
        assertTrue(prompt.contains("vox_notes_delete"))
        assertTrue(prompt.contains("vox_notes_share"))
        assertTrue(prompt.contains("preserve_original_text"))
        assertTrue(prompt.contains("ask permission"))
        assertTrue(prompt.contains("verbatim") || prompt.contains("exact wording"))
    }
}
