package ru.vox.core.llm

import org.junit.Assert.assertEquals
import org.junit.Test

class LlmConfigExecutionModeTest {

    @Test
    fun normalize_mapsLocalKindToLocalOnly() {
        val normalized = LlmConfig.normalize(
            LlmConfig(
                kind = LlmProviderKind.LOCAL,
                executionMode = LlmExecutionMode.HYBRID_FALLBACK,
                offlineFallbackEnabled = true,
            ),
        )
        assertEquals(LlmExecutionMode.LOCAL_ONLY, normalized.executionMode)
    }

    @Test
    fun normalize_disablesHybridWhenOfflineFallbackOff() {
        val normalized = LlmConfig.normalize(
            LlmConfig(
                kind = LlmProviderKind.DEEPSEEK,
                executionMode = LlmExecutionMode.HYBRID_FALLBACK,
                offlineFallbackEnabled = false,
            ),
        )
        assertEquals(LlmExecutionMode.CLOUD_ONLY, normalized.executionMode)
        assertEquals(false, normalized.offlineFallbackEnabled)
    }

    @Test
    fun normalize_keepsHybridWhenEnabled() {
        val normalized = LlmConfig.normalize(
            LlmConfig(
                kind = LlmProviderKind.DEEPSEEK,
                executionMode = LlmExecutionMode.HYBRID_FALLBACK,
                offlineFallbackEnabled = true,
            ),
        )
        assertEquals(LlmExecutionMode.HYBRID_FALLBACK, normalized.executionMode)
        assertEquals(true, normalized.offlineFallbackEnabled)
    }

    @Test
    fun normalize_clampsLocalParams() {
        val normalized = LlmConfig.normalize(
            LlmConfig(
                localMaxTokens = 10_000,
                localTemperature = 9.0,
            ),
        )
        assertEquals(4096, normalized.localMaxTokens)
        assertEquals(2.0, normalized.localTemperature, 0.001)
    }
}
