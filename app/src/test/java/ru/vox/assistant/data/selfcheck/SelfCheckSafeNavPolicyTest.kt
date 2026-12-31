package ru.vox.assistant.data.selfcheck

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SelfCheckSafeNavPolicyTest {

    @Test
    fun ignoresSystemUiOwnImeAndOemPlugins() {
        assertTrue(SelfCheckSafeNavPolicy.isIgnoredSettlePackage("com.android.systemui"))
        assertTrue(SelfCheckSafeNavPolicy.isIgnoredSettlePackage("ru.vox.assistant"))
        assertTrue(SelfCheckSafeNavPolicy.isIgnoredSettlePackage("miui.systemui.plugin"))
        assertTrue(SelfCheckSafeNavPolicy.isIgnoredSettlePackage("com.miui.systemui.plugin"))
        assertTrue(SelfCheckSafeNavPolicy.isIgnoredSettlePackage("com.google.android.inputmethod.latin"))
        assertTrue(SelfCheckSafeNavPolicy.isIgnoredSettlePackage(""))
        assertTrue(SelfCheckSafeNavPolicy.isIgnoredSettlePackage(null))
    }

    @Test
    fun acceptsRealSettingsOrClockTarget() {
        assertTrue(
            SelfCheckSafeNavPolicy.isSettledTarget(
                packageName = "com.android.settings",
                nodesCount = 23,
                windowsCount = 2,
                launchedPkg = "com.android.settings",
            ),
        )
        assertTrue(
            SelfCheckSafeNavPolicy.isSettledTarget(
                packageName = "com.android.deskclock",
                nodesCount = 10,
                windowsCount = 1,
                launchedPkg = "com.android.settings",
            ),
        )
    }

    @Test
    fun rejectsSystemUiEvenWithNodes() {
        assertFalse(
            SelfCheckSafeNavPolicy.isSettledTarget(
                packageName = "com.android.systemui",
                nodesCount = 23,
                windowsCount = 3,
                launchedPkg = "com.android.settings",
            ),
        )
        val outcome = SelfCheckSafeNavPolicy.evaluateSettle(
            packageName = "com.android.systemui",
            nodesCount = 23,
            windowsCount = 3,
            launchedPkg = "com.android.settings",
        )
        assertFalse(outcome.settled)
        assertTrue(outcome.warnOnlySystemUi)
        assertEquals("com.android.systemui", outcome.targetPkg)
    }

    @Test
    fun settleTimeoutWindow_isTwoPointFiveToThreeSeconds() {
        assertTrue(SelfCheckSafeNavPolicy.SETTLE_TIMEOUT_MS in 2_500L..3_000L)
    }

    @Test
    fun neverPressesBackInsideVox() {
        assertEquals(
            0,
            SelfCheckSafeNavPolicy.allowedBackPresses("ru.vox.assistant"),
        )
        assertFalse(
            SelfCheckSafeNavPolicy.shouldPressBack(
                foregroundPackage = "ru.vox.assistant",
                backsAlreadyPressed = 0,
            ),
        )
        assertTrue(
            SelfCheckSafeNavPolicy.shouldPressBack(
                foregroundPackage = "com.android.settings",
                backsAlreadyPressed = 0,
            ),
        )
        assertFalse(
            SelfCheckSafeNavPolicy.shouldPressBack(
                foregroundPackage = "com.android.settings",
                backsAlreadyPressed = 1,
            ),
        )
    }
}
