package ru.vox.feature.a11y

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AppNavigationRecoveryTest {

    @Test
    fun backUnwindRecoversOnFirstPress() = runBlocking {
        var screen = "modal"
        var backs = 0
        val result = AppNavigationRecovery.backUnwind(
            isRecovered = { screen == "chats" },
            pressBack = {
                backs++
                screen = "chats"
                true
            },
            settle = { },
        )
        assertTrue(result.recovered)
        assertEquals(1, result.backsPressed)
        assertEquals(1, backs)
        assertTrue(result.steps.any { it.detail.contains("recovered_after_back_1") })
    }

    @Test
    fun backUnwindRecoversOnSecondPress() = runBlocking {
        var screen = "dialog"
        var backs = 0
        val result = AppNavigationRecovery.backUnwind(
            isRecovered = { screen == "chats" },
            pressBack = {
                backs++
                if (backs >= 2) screen = "chats"
                true
            },
            settle = { },
        )
        assertTrue(result.recovered)
        assertEquals(2, result.backsPressed)
        assertEquals(2, backs)
    }

    @Test
    fun backUnwindStopsAtMaxWithoutRecovering() = runBlocking {
        var backs = 0
        val result = AppNavigationRecovery.backUnwind(
            isRecovered = { false },
            pressBack = {
                backs++
                true
            },
            settle = { },
            maxBackSteps = 3,
        )
        assertFalse(result.recovered)
        assertEquals(3, result.backsPressed)
        assertEquals(3, backs)
        assertTrue(result.steps.any { it.detail.startsWith("exhausted") })
    }

    @Test
    fun cleanRelaunchPlannedOnceWhenBackFails() {
        val plan = AppNavigationRecovery.planCleanRelaunch(
            backRecovered = false,
            relaunchAlreadyUsed = false,
        )
        assertTrue(plan.shouldRelaunch)

        val second = AppNavigationRecovery.planCleanRelaunch(
            backRecovered = false,
            relaunchAlreadyUsed = true,
        )
        assertFalse(second.shouldRelaunch)
        assertEquals("relaunch_budget_exhausted", second.reason)
    }

    @Test
    fun recoverNavigationDoesNotLoopRelaunch() = runBlocking {
        var backs = 0
        val first = AppNavigationRecovery.recoverNavigation(
            isRecovered = { false },
            pressBack = {
                backs++
                true
            },
            settle = { },
            relaunchAlreadyUsed = false,
        )
        assertFalse(first.back.recovered)
        assertTrue(first.shouldCleanRelaunch)
        assertEquals(3, backs)

        // After the single relaunch budget is consumed, never plan another.
        val second = AppNavigationRecovery.recoverNavigation(
            isRecovered = { false },
            pressBack = { true },
            settle = { },
            relaunchAlreadyUsed = true,
        )
        assertFalse(second.shouldCleanRelaunch)
        assertEquals("relaunch_budget_exhausted", second.relaunchReason)
    }

    @Test
    fun maxCleanRelaunchConstantIsOne() {
        assertEquals(1, AppNavigationRecovery.MAX_CLEAN_RELAUNCH)
        assertEquals(3, AppNavigationRecovery.MAX_BACK_STEPS)
        assertTrue(AppNavigationRecovery.BACK_SETTLE_MS in 350L..450L)
    }

    @Test
    fun alreadyNavigableSkipsBackPresses() = runBlocking {
        var backs = 0
        val result = AppNavigationRecovery.backUnwind(
            isRecovered = { true },
            pressBack = {
                backs++
                true
            },
            settle = { },
        )
        assertTrue(result.recovered)
        assertEquals(0, result.backsPressed)
        assertEquals(0, backs)
    }
}
