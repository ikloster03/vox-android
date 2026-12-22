package ru.vox.core.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DefaultAppsPromptFormatterTest {

    @Test
    fun formatBlock_nullWhenEmpty() {
        assertNull(DefaultAppsPromptFormatter.formatBlock(emptyList()))
    }

    @Test
    fun formatBlock_includesLabelsAndPackages() {
        val block = DefaultAppsPromptFormatter.formatBlock(
            listOf(
                DefaultAppPromptEntry(
                    categoryId = "messenger",
                    categoryLabelRu = "Мессенджер",
                    packageName = "org.telegram.messenger",
                    appLabel = "Telegram",
                ),
                DefaultAppPromptEntry(
                    categoryId = "clocks",
                    categoryLabelRu = "Время и часы",
                    packageName = "com.android.deskclock",
                    appLabel = "Часы",
                ),
            ),
        )
        assertNotNull(block)
        assertTrue(block!!.startsWith(DefaultAppsPromptFormatter.BLOCK_HEADER))
        assertTrue(block.contains("мессенджер = Telegram (org.telegram.messenger)"))
        assertTrue(block.contains("время и часы = Часы (com.android.deskclock)"))
    }

    @Test
    fun shouldAskChannelOrApp_falseWhenDefaultSet() {
        assertFalse(
            DefaultAppsPromptFormatter.shouldAskChannelOrApp(
                userExplicitlyNamedAppOrChannel = false,
                hasRelevantDefault = true,
            ),
        )
    }

    @Test
    fun shouldAskChannelOrApp_trueWhenNoDefault() {
        assertTrue(
            DefaultAppsPromptFormatter.shouldAskChannelOrApp(
                userExplicitlyNamedAppOrChannel = false,
                hasRelevantDefault = false,
            ),
        )
    }

    @Test
    fun shouldAskChannelOrApp_falseWhenUserNamedExplicitlyEvenWithoutDefault() {
        assertFalse(
            DefaultAppsPromptFormatter.shouldAskChannelOrApp(
                userExplicitlyNamedAppOrChannel = true,
                hasRelevantDefault = false,
            ),
        )
    }

    @Test
    fun shouldAskChannelOrApp_explicitOverridesDefault() {
        // Policy helper: explicit naming means "do not ask" (agent follows named app).
        assertFalse(
            DefaultAppsPromptFormatter.shouldAskChannelOrApp(
                userExplicitlyNamedAppOrChannel = true,
                hasRelevantDefault = true,
            ),
        )
    }
}

class AgentOrchestratorDefaultAppsPromptTest {

    private fun unusedLlm(): ru.vox.core.llm.LlmProvider =
        object : ru.vox.core.llm.LlmProvider {
            override val id: String = "unused"
            override suspend fun complete(request: ru.vox.core.llm.LlmRequest) =
                error("unused")
        }

    @Test
    fun buildSystemPrompt_includesDefaultAppsBlock() {
        val orch = AgentOrchestrator(
            llm = unusedLlm(),
            defaultAppsProvider = {
                listOf(
                    DefaultAppPromptEntry(
                        categoryId = "messenger",
                        categoryLabelRu = "Мессенджер",
                        packageName = "org.telegram.messenger.web",
                        appLabel = "Telegram",
                    ),
                    DefaultAppPromptEntry(
                        categoryId = "clocks",
                        categoryLabelRu = "Время и часы",
                        packageName = "com.google.android.deskclock",
                        appLabel = "Clock",
                    ),
                )
            },
            clock = {
                java.time.ZonedDateTime.parse("2024-01-15T12:00:00+03:00[Europe/Moscow]")
            },
        )
        val prompt = orch.buildSystemPrompt()
        assertTrue(prompt.contains(DefaultAppsPromptFormatter.BLOCK_HEADER))
        assertTrue(prompt.contains("org.telegram.messenger.web"))
        assertTrue(prompt.contains("com.google.android.deskclock"))
        assertTrue(prompt.contains("Через что отправить"))
        assertTrue(AgentOrchestrator.DEFAULT_SYSTEM_PROMPT.contains("время и часы"))
    }

    @Test
    fun buildSystemPrompt_omitsBlockWhenNoDefaults() {
        val orch = AgentOrchestrator(llm = unusedLlm())
        assertFalse(
            orch.buildSystemPrompt().contains(DefaultAppsPromptFormatter.BLOCK_HEADER),
        )
    }

    @Test
    fun defaultPrompt_documentsDefaultVsAskPolicy() {
        val prompt = AgentOrchestrator.DEFAULT_SYSTEM_PROMPT
        assertTrue(prompt.contains("Приложения по умолчанию в Vox"))
        assertTrue(prompt.contains("Через что отправить"))
        assertTrue(prompt.contains("ВСЕГДА важнее"))
        assertTrue(prompt.contains("Будильник") || prompt.contains("будильник"))
        assertTrue(prompt.contains("время и часы"))
    }
}
