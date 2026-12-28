package ru.vox.assistant.data.selfcheck

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.core.debug.SelfCheckRedactor
import ru.vox.core.debug.SelfCheckStatus

class SelfCheckLocalSttPolicyTest {

    @Test
    fun notDownloaded_isSkipWithActiveStt() {
        val outcome = SelfCheckLocalSttPolicy.notDownloaded("android-speech-recognizer")
        assertEquals(SelfCheckStatus.SKIP, outcome.status)
        assertTrue(outcome.note.contains("reason=not_downloaded"))
        assertTrue(outcome.note.contains("activeStt=android-speech-recognizer"))
    }

    @Test
    fun success_isPassWithInitMs() {
        val outcome = SelfCheckLocalSttPolicy.success(
            modelSlug = "whisper-small-int8",
            engineId = "sherpa-onnx",
            initMs = 33,
        )
        assertEquals(SelfCheckStatus.PASS, outcome.status)
        assertTrue(outcome.note.contains("engine=sherpa-onnx"))
        assertTrue(outcome.note.contains("model=whisper-small-int8"))
        assertTrue(outcome.note.contains("initMs=33"))
    }

    @Test
    fun runtimeNotReady_isWarn() {
        val outcome = SelfCheckLocalSttPolicy.runtimeNotReady(
            modelSlug = "gigaam-v3-ctc-int8",
            engineId = "sherpa-onnx",
            initMs = 5,
        )
        assertEquals(SelfCheckStatus.WARN, outcome.status)
        assertTrue(outcome.note.contains("runtime=not_ready"))
        assertTrue(outcome.note.contains("files=ok"))
    }

    @Test
    fun corruptOrInitFail_isFailWithoutPii() {
        val file = SelfCheckLocalSttPolicy.fileInvalid("whisper-small-int8", "sherpa-onnx")
        assertEquals(SelfCheckStatus.FAIL, file.status)
        assertTrue(file.note.contains("file_invalid"))

        val init = SelfCheckLocalSttPolicy.initFailed(
            "whisper-small-int8",
            "sherpa-onnx",
            "IllegalStateException",
        )
        assertEquals(SelfCheckStatus.FAIL, init.status)
        val redacted = SelfCheckRedactor.redact(init.note + " prompt=\"call mom at +79161234567\"")
        assertFalse(redacted.contains("79161234567"))
        assertFalse(redacted.contains("call mom"))
    }
}
