package ru.vox.core.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class StallDetectorTest {

    @Test
    fun stopsOnThreeIdenticalCalls() {
        val d = StallDetector()
        val obs = StallDetector.Observation(
            toolName = BuiltinTools.UI_ACTION,
            argumentsNormalized = """{"action":"click","node":1}""",
            screenFingerprint = "pkg=x;nodes=3;h=1",
            isError = false,
        )
        assertNull(d.observe(obs))
        assertNull(d.observe(obs))
        val stall = d.observe(obs)
        assertNotNull(stall)
        assertEquals(StallDetector.StallReason.IDENTICAL_TOOL_CALLS, stall!!.reason)
        assertTrue(stall.likelyCause.isNotBlank())
    }

    @Test
    fun stopsOnFourNoChangeUiActions() {
        val d = StallDetector()
        val fp = "pkg=com.android.deskclock;nodes=5;h=42"
        repeat(3) {
            assertNull(
                d.observe(
                    StallDetector.Observation(
                        toolName = BuiltinTools.UI_ACTION,
                        argumentsNormalized = """{"action":"click","node":${it + 1}}""",
                        screenFingerprint = fp,
                        isError = false,
                    ),
                ),
            )
        }
        // First sets fingerprint; next three with same fp → streak 3; fourth same → stall at 4
        // Re-check: first observe with fp sets last and streak=0; then same fp increments.
        // So we need 1 setup + 4 same = 5 calls, OR start with last already set.
        d.reset()
        // Seed fingerprint via read_screen
        d.observe(
            StallDetector.Observation(
                toolName = BuiltinTools.READ_SCREEN,
                argumentsNormalized = "{}",
                screenFingerprint = fp,
                isError = false,
            ),
        )
        repeat(3) { i ->
            assertNull(
                d.observe(
                    StallDetector.Observation(
                        toolName = BuiltinTools.UI_ACTION,
                        argumentsNormalized = """{"action":"click","node":$i}""",
                        screenFingerprint = fp,
                        isError = false,
                    ),
                ),
            )
        }
        val stall = d.observe(
            StallDetector.Observation(
                toolName = BuiltinTools.UI_ACTION,
                argumentsNormalized = """{"action":"click","node":99}""",
                screenFingerprint = fp,
                isError = false,
            ),
        )
        assertNotNull(stall)
        assertEquals(StallDetector.StallReason.UI_NO_SCREEN_CHANGE, stall!!.reason)
    }

    @Test
    fun changingFingerprintResetsUiStreak() {
        val d = StallDetector()
        val fp1 = "pkg=a;nodes=1;h=1"
        val fp2 = "pkg=a;nodes=2;h=2"
        d.observe(
            StallDetector.Observation(
                toolName = BuiltinTools.READ_SCREEN,
                argumentsNormalized = "{}",
                screenFingerprint = fp1,
                isError = false,
            ),
        )
        repeat(3) {
            assertNull(
                d.observe(
                    StallDetector.Observation(
                        toolName = BuiltinTools.UI_ACTION,
                        argumentsNormalized = """{"action":"click","node":$it}""",
                        screenFingerprint = fp1,
                        isError = false,
                    ),
                ),
            )
        }
        assertNull(
            d.observe(
                StallDetector.Observation(
                    toolName = BuiltinTools.UI_ACTION,
                    argumentsNormalized = """{"action":"click","node":9}""",
                    screenFingerprint = fp2,
                    isError = false,
                ),
            ),
        )
    }
}
