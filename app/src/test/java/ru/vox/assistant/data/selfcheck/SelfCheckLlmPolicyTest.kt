package ru.vox.assistant.data.selfcheck

import org.junit.Assert.assertEquals
import org.junit.Test

class SelfCheckLlmPolicyTest {

    @Test
    fun unloadedEngine_reportsConfiguredMediaPipeId() {
        assertEquals(
            "mediapipe-tasks-genai",
            SelfCheckLlmPolicy.resolveEngineId(null),
        )
        assertEquals(
            SelfCheckLlmPolicy.DEFAULT_ENGINE_ID,
            SelfCheckLlmPolicy.resolveEngineId(""),
        )
        assertEquals("mediapipe-tasks-genai", SelfCheckLlmPolicy.DEFAULT_ENGINE_ID)
    }

    @Test
    fun liveEngineId_winsOverDefault() {
        assertEquals(
            "custom-engine",
            SelfCheckLlmPolicy.resolveEngineId("custom-engine"),
        )
    }

    @Test
    fun activeModelSlug_orNone() {
        assertEquals(
            "qwen25-1.5b-instruct-q8",
            SelfCheckLlmPolicy.resolveActiveModelId("qwen25-1.5b-instruct-q8"),
        )
        assertEquals("none", SelfCheckLlmPolicy.resolveActiveModelId(null))
        assertEquals("none", SelfCheckLlmPolicy.resolveActiveModelId("  "))
    }
}
