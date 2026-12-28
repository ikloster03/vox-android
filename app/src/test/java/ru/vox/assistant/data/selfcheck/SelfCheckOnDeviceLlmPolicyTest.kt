package ru.vox.assistant.data.selfcheck

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.core.debug.SelfCheckRedactor
import ru.vox.core.debug.SelfCheckStatus

class SelfCheckOnDeviceLlmPolicyTest {

    @Test
    fun notDownloaded_isSkip() {
        val outcome = SelfCheckOnDeviceLlmPolicy.notDownloaded()
        assertEquals(SelfCheckStatus.SKIP, outcome.status)
        assertTrue(outcome.note.contains("reason=not_downloaded"))
    }

    @Test
    fun success_nonEmpty_isPassWithLatencyAndSlug() {
        val outcome = SelfCheckOnDeviceLlmPolicy.success(
            modelSlug = "qwen25-1.5b-instruct-q8",
            engineId = "mediapipe-tasks-genai",
            latencyMs = 420,
            responseLen = 2,
        )
        assertEquals(SelfCheckStatus.PASS, outcome.status)
        assertTrue(outcome.note.contains("model=qwen25-1.5b-instruct-q8"))
        assertTrue(outcome.note.contains("engine=mediapipe-tasks-genai"))
        assertTrue(outcome.note.contains("latencyMs=420"))
        assertTrue(outcome.note.contains("responseLen=2"))
        assertFalse(outcome.note.contains("OK"))
        assertFalse(outcome.note.contains("Reply"))
    }

    @Test
    fun emptyResponse_isFail() {
        val outcome = SelfCheckOnDeviceLlmPolicy.success(
            modelSlug = "qwen25-1.5b-instruct-q8",
            engineId = "mediapipe-tasks-genai",
            latencyMs = 10,
            responseLen = 0,
        )
        assertEquals(SelfCheckStatus.FAIL, outcome.status)
        assertTrue(outcome.note.contains("reason=empty_response"))
    }

    @Test
    fun timeoutAndThrow_areFailWithRedactedClass() {
        val timeout = SelfCheckOnDeviceLlmPolicy.failure(
            modelSlug = "qwen25-1.5b-instruct-q8",
            engineId = "mediapipe-tasks-genai",
            errorClass = "timeout",
            timedOut = true,
        )
        assertEquals(SelfCheckStatus.FAIL, timeout.status)
        assertTrue(timeout.note.contains("reason=timeout"))

        val boom = SelfCheckOnDeviceLlmPolicy.failure(
            modelSlug = "qwen25-1.5b-instruct-q8",
            engineId = "mediapipe-tasks-genai",
            errorClass = "OutOfMemoryError",
        )
        assertEquals(SelfCheckStatus.FAIL, boom.status)
        assertTrue(boom.note.contains("OutOfMemoryError"))
        val redacted = SelfCheckRedactor.redact(boom.note)
        assertFalse(redacted.contains("sk-"))
        assertFalse(redacted.contains("@"))
    }

    @Test
    fun smokePrompt_switchesByLocale() {
        assertEquals(
            SelfCheckOnDeviceLlmPolicy.SMOKE_PROMPT_RU,
            SelfCheckOnDeviceLlmPolicy.smokePrompt("ru-RU"),
        )
        assertEquals(
            SelfCheckOnDeviceLlmPolicy.SMOKE_PROMPT_EN,
            SelfCheckOnDeviceLlmPolicy.smokePrompt("en-US"),
        )
    }
}
