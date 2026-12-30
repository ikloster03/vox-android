package ru.vox.assistant.data.selfcheck

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SelfCheckTtsPolicyTest {

    @Test
    fun sessionReady_reportsOkWithoutColdPath() {
        val decision = SelfCheckTtsPolicy.decide(sessionReady = true)
        assertEquals(SelfCheckTtsPolicy.ProbePath.SESSION, decision.path)
        assertTrue(decision.ttsOk)
        assertTrue(decision.ttsNote.contains("source=session"))
        assertTrue(decision.ttsNote.contains("init=ok"))
    }

    @Test
    fun sessionNotReady_selectsColdPath() {
        val decision = SelfCheckTtsPolicy.decide(sessionReady = false)
        assertEquals(SelfCheckTtsPolicy.ProbePath.COLD, decision.path)
        assertFalse(decision.ttsOk)
        assertTrue(decision.ttsNote.contains("source=cold"))
    }

    @Test
    fun coldResult_okFailAndTimeout() {
        val ok = SelfCheckTtsPolicy.coldResult(initOk = true, timedOut = false)
        assertTrue(ok.ttsOk)
        assertTrue(ok.ttsNote.contains("init=ok"))

        val fail = SelfCheckTtsPolicy.coldResult(initOk = false, timedOut = false)
        assertFalse(fail.ttsOk)
        assertTrue(fail.ttsNote.contains("init=fail"))

        val timeout = SelfCheckTtsPolicy.coldResult(initOk = false, timedOut = true)
        assertFalse(timeout.ttsOk)
        assertTrue(timeout.ttsNote.contains("init=timeout"))
    }

    @Test
    fun coldTimeout_isMoreGenerousThanThreeSeconds() {
        assertTrue(SelfCheckTtsPolicy.COLD_INIT_TIMEOUT_MS >= 5_000L)
    }
}
