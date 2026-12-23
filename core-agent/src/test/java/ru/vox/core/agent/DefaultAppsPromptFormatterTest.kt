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
                    categoryLabel = "Мессенджер",
                    packageName = "org.telegram.messenger",
                    appLabel = "Telegram",
                ),
                DefaultAppPromptEntry(
                    categoryId = "clocks",
                    categoryLabel = "Время и часы",
                    packageName = "com.android.deskclock",
                    appLabel = "Часы",
                ),
                DefaultAppPromptEntry(
                    categoryId = "blood_glucose",
                    categoryLabel = "Сахар в крови",
                    packageName = "com.ottai.cgm",
                    appLabel = "Ottai",
                ),
                DefaultAppPromptEntry(
                    categoryId = "streaming_music",
                    categoryLabel = "Музыка онлайн",
                    packageName = "com.spotify.music",
                    appLabel = "Spotify",
                ),
            ),
            locale = AgentLocale.RU,
        )
        assertNotNull(block)
        assertTrue(block!!.startsWith(DefaultAppsPromptFormatter.BLOCK_HEADER_RU))
        assertTrue(block.contains("мессенджер = Telegram (org.telegram.messenger)"))
        assertTrue(block.contains("время и часы = Часы (com.android.deskclock)"))
        assertTrue(block.contains("сахар в крови = Ottai (com.ottai.cgm)"))
        assertTrue(block.contains("музыка онлайн = Spotify (com.spotify.music)"))
        assertTrue(
            DefaultAppsPromptFormatter.hasCategory(
                listOf(
                    DefaultAppPromptEntry(
                        categoryId = "sms",
                        categoryLabel = "SMS",
                        packageName = "com.google.android.apps.messaging",
                        appLabel = "Messages",
                    ),
                ),
                "sms",
            ),
        )
    }

    @Test
    fun formatBlock_englishLocale_usesEnglishHeader() {
        val block = DefaultAppsPromptFormatter.formatBlock(
            listOf(
                DefaultAppPromptEntry(
                    categoryId = "messenger",
                    categoryLabel = "Messenger",
                    packageName = "org.telegram.messenger",
                    appLabel = "Telegram",
                ),
            ),
            locale = AgentLocale.EN,
        )
        assertNotNull(block)
        assertTrue(block!!.startsWith(DefaultAppsPromptFormatter.BLOCK_HEADER_EN))
        assertTrue(block.contains("messenger = Telegram (org.telegram.messenger)"))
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
                        categoryLabel = "Мессенджер",
                        packageName = "org.telegram.messenger.web",
                        appLabel = "Telegram",
                    ),
                    DefaultAppPromptEntry(
                        categoryId = "clocks",
                        categoryLabel = "Время и часы",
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
        assertTrue(prompt.contains(DefaultAppsPromptFormatter.BLOCK_HEADER_RU))
        assertTrue(prompt.contains("org.telegram.messenger.web"))
        assertTrue(prompt.contains("com.google.android.deskclock"))
        assertTrue(prompt.contains("Через что отправить"))
        assertTrue(AgentOrchestrator.DEFAULT_SYSTEM_PROMPT.contains("время и часы"))
    }

    @Test
    fun buildSystemPrompt_englishLocale_usesEnglishPromptAndHeader() {
        val orch = AgentOrchestrator(
            llm = unusedLlm(),
            defaultAppsProvider = {
                listOf(
                    DefaultAppPromptEntry(
                        categoryId = "messenger",
                        categoryLabel = "Messenger",
                        packageName = "org.telegram.messenger",
                        appLabel = "Telegram",
                    ),
                )
            },
            agentLocaleProvider = { AgentLocale.EN },
            clock = {
                java.time.ZonedDateTime.parse("2024-01-15T12:00:00+03:00[Europe/Moscow]")
            },
        )
        val prompt = orch.buildSystemPrompt()
        assertTrue(prompt.contains(DefaultAppsPromptFormatter.BLOCK_HEADER_EN))
        assertTrue(prompt.startsWith(AgentSystemPrompts.EN.take(40)) || prompt.contains("Reply briefly in natural English"))
        assertTrue(prompt.contains(AgentUserCopy.memoryHeader(AgentLocale.EN)))
    }

    @Test
    fun buildSystemPrompt_omitsBlockWhenNoDefaults() {
        val orch = AgentOrchestrator(llm = unusedLlm())
        assertFalse(
            orch.buildSystemPrompt().contains(DefaultAppsPromptFormatter.BLOCK_HEADER_RU),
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
        assertTrue(prompt.contains("мессенджер, SMS или почта") || prompt.contains("SMS"))
        assertTrue(prompt.contains("музыка на устройстве"))
        assertTrue(prompt.contains("музыка онлайн"))
        assertTrue(prompt.contains("видео на устройстве"))
        assertTrue(prompt.contains("видео онлайн"))
        assertTrue(prompt.contains("аудиокниг"))
        assertTrue(prompt.contains("сахар в крови"))
        assertTrue(prompt.contains("здоровье и фитнес"))
        assertTrue(prompt.contains("открой погоду"))
        assertTrue(prompt.contains("get_weather"))
        assertTrue(prompt.contains("браузер"))
        assertTrue(prompt.contains("open_url"))
    }

    @Test
    fun buildSystemPrompt_includesExtendedCategoryDefaults() {
        val orch = AgentOrchestrator(
            llm = unusedLlm(),
            defaultAppsProvider = {
                listOf(
                    DefaultAppPromptEntry(
                        categoryId = "sms",
                        categoryLabel = "SMS",
                        packageName = "com.google.android.apps.messaging",
                        appLabel = "Messages",
                    ),
                    DefaultAppPromptEntry(
                        categoryId = "weather",
                        categoryLabel = "Погода",
                        packageName = "ru.yandex.weatherplugin",
                        appLabel = "Яндекс Погода",
                    ),
                    DefaultAppPromptEntry(
                        categoryId = "blood_glucose",
                        categoryLabel = "Сахар в крови",
                        packageName = "com.ottai.cgm",
                        appLabel = "Ottai",
                    ),
                    DefaultAppPromptEntry(
                        categoryId = "browser",
                        categoryLabel = "Браузер",
                        packageName = "com.android.chrome",
                        appLabel = "Chrome",
                    ),
                )
            },
            clock = {
                java.time.ZonedDateTime.parse("2024-01-15T12:00:00+03:00[Europe/Moscow]")
            },
        )
        val prompt = orch.buildSystemPrompt()
        assertTrue(prompt.contains("com.google.android.apps.messaging"))
        assertTrue(prompt.contains("ru.yandex.weatherplugin"))
        assertTrue(prompt.contains("com.ottai.cgm"))
        assertTrue(prompt.contains("браузер = Chrome (com.android.chrome)"))
        assertTrue(prompt.contains("open_url"))
    }
}
