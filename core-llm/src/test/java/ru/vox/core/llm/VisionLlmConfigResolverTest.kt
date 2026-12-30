package ru.vox.core.llm

import org.junit.Assert.assertEquals
import org.junit.Test

class VisionLlmConfigResolverTest {

    private val main = LlmConfig(
        kind = LlmProviderKind.DEEPSEEK,
        baseUrl = "https://api.deepseek.com/v1",
        model = "deepseek-chat",
        apiKey = "main-key",
        extraHeaders = mapOf("X-Custom" to "1"),
        timeoutMs = 30_000L,
        temperature = 0.3,
    )

    @Test
    fun blankFields_fallBackToMain() {
        val resolved = VisionLlmConfigResolver.resolve(
            main = main,
            visionBaseUrl = "  ",
            visionModel = "",
            visionApiKey = null,
        )
        assertEquals(main.kind, resolved.kind)
        assertEquals(main.baseUrl, resolved.baseUrl)
        assertEquals(main.model, resolved.model)
        assertEquals(main.apiKey, resolved.apiKey)
        assertEquals(main.extraHeaders, resolved.extraHeaders)
        assertEquals(main.timeoutMs, resolved.timeoutMs)
        assertEquals(main.temperature, resolved.temperature, 0.0)
    }

    @Test
    fun overrides_replaceMatchingFields() {
        val resolved = VisionLlmConfigResolver.resolve(
            main = main,
            visionBaseUrl = " https://api.openai.com/v1 ",
            visionModel = " gpt-4o-mini ",
            visionApiKey = " vision-key ",
        )
        assertEquals(LlmProviderKind.CUSTOM_OPENAI, resolved.kind)
        assertEquals("https://api.openai.com/v1", resolved.baseUrl)
        assertEquals("gpt-4o-mini", resolved.model)
        assertEquals("vision-key", resolved.apiKey)
        assertEquals(main.extraHeaders, resolved.extraHeaders)
    }

    @Test
    fun modelOnlyOverride_keepsMainUrlAndKind() {
        val resolved = VisionLlmConfigResolver.resolve(
            main = main,
            visionBaseUrl = "",
            visionModel = "deepseek-vl",
            visionApiKey = "",
        )
        assertEquals(LlmProviderKind.DEEPSEEK, resolved.kind)
        assertEquals(main.baseUrl, resolved.baseUrl)
        assertEquals("deepseek-vl", resolved.model)
        assertEquals(main.apiKey, resolved.apiKey)
    }

    @Test
    fun apiKeyOnlyOverride_keepsMainModelAndUrl() {
        val resolved = VisionLlmConfigResolver.resolve(
            main = main,
            visionBaseUrl = null,
            visionModel = null,
            visionApiKey = "other-key",
        )
        assertEquals(main.kind, resolved.kind)
        assertEquals(main.baseUrl, resolved.baseUrl)
        assertEquals(main.model, resolved.model)
        assertEquals("other-key", resolved.apiKey)
    }
}
