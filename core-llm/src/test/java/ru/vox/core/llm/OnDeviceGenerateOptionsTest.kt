package ru.vox.core.llm

import org.junit.Assert.assertEquals
import org.junit.Test

class OnDeviceGenerateOptionsTest {

    @Test
    fun sanitized_clampsToDefaultUpperBound() {
        val options = OnDeviceGenerateOptions.sanitized(maxTokens = 10_000)
        assertEquals(4096, options.maxTokens)
    }

    @Test
    fun sanitized_clampsToModelContextLimit_1280() {
        val options = OnDeviceGenerateOptions.sanitized(
            maxTokens = 4096,
            contextLimit = 1280,
        )
        assertEquals(1280, options.maxTokens)
    }

    @Test
    fun sanitized_keepsConfiguredWhenBelowContextLimit() {
        val options = OnDeviceGenerateOptions.sanitized(
            maxTokens = 512,
            contextLimit = 1280,
        )
        assertEquals(512, options.maxTokens)
    }

    @Test
    fun sanitized_respects4096ContextModels() {
        val options = OnDeviceGenerateOptions.sanitized(
            maxTokens = 2048,
            contextLimit = 4096,
        )
        assertEquals(2048, options.maxTokens)
    }

    @Test
    fun sanitized_neverGoesBelowFloor() {
        val options = OnDeviceGenerateOptions.sanitized(
            maxTokens = 1,
            contextLimit = 1280,
        )
        assertEquals(64, options.maxTokens)
    }
}
