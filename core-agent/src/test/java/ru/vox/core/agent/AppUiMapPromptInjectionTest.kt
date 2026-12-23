package ru.vox.core.agent

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.core.llm.LlmProvider
import ru.vox.core.llm.LlmRequest
import ru.vox.core.llm.LlmResult

class AppUiMapPromptInjectionTest {

    private class NoopLlm : LlmProvider {
        override val id: String = "noop"
        override suspend fun complete(request: LlmRequest): LlmResult =
            error("unused")
    }

    @Test
    fun upToDateMap_isInjected() {
        val summary = "APP UI MAP: Demo\n- Home: Chats, Settings"
        val orch = AgentOrchestrator(
            llm = NoopLlm(),
            appUiMapPromptProvider = { summary },
        )
        val prompt = orch.buildSystemPrompt()
        assertTrue(prompt.contains(summary))
    }

    @Test
    fun outdatedMap_isSkipped() {
        val orch = AgentOrchestrator(
            llm = NoopLlm(),
            appUiMapPromptProvider = { null },
        )
        val prompt = orch.buildSystemPrompt()
        assertFalse(prompt.contains("APP UI MAP:"))
    }

    @Test
    fun outdatedHint_mayAppearWithoutFullMap() {
        val hint = "APP UI MAP: outdated (app updated) — cached map not used."
        val orch = AgentOrchestrator(
            llm = NoopLlm(),
            appUiMapPromptProvider = { hint },
        )
        val prompt = orch.buildSystemPrompt()
        assertTrue(prompt.contains(hint))
        assertFalse(prompt.contains("- Home:"))
    }
}
