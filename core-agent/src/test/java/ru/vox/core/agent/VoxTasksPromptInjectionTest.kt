package ru.vox.core.agent

import org.junit.Assert.assertTrue
import org.junit.Test

class VoxTasksPromptInjectionTest {

    @Test
    fun ruPrompt_mentionsVoxTasksTools() {
        val prompt = AgentOrchestrator.DEFAULT_SYSTEM_PROMPT
        assertTrue(prompt.contains("vox_tasks_create"))
        assertTrue(prompt.contains("vox_tasks_list"))
        assertTrue(prompt.contains("vox_tasks_delete"))
        assertTrue(prompt.contains("vox_tasks_projects"))
        assertTrue(prompt.contains("vox_tasks_share"))
        assertTrue(prompt.contains("ru.vox.assistant"))
    }

    @Test
    fun enPrompt_mentionsVoxTasksTools() {
        val prompt = AgentSystemPrompts.forLocale(AgentLocale.EN)
        assertTrue(prompt.contains("vox_tasks_create"))
        assertTrue(prompt.contains("vox_tasks_list"))
        assertTrue(prompt.contains("vox_tasks_delete"))
        assertTrue(prompt.contains("Built-in offline todos"))
    }
}
