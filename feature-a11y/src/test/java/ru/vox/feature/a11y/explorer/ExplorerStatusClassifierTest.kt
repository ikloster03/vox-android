package ru.vox.feature.a11y.explorer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

class ExplorerStatusClassifierTest {

    private fun base(
        screens: Int = 1,
        steps: Int = 5,
        recipes: Int = 2,
        actionable: Int = 3,
        maxSteps: Int = 30,
        queueEmpty: Boolean = true,
    ) = ExplorerStatusClassifier.Input(
        screens = screens,
        stepsTaken = steps,
        recipes = recipes,
        actionableOnRoot = actionable,
        maxSteps = maxSteps,
        timedOut = false,
        cancelled = false,
        cancelReason = null,
        recoveryExhausted = false,
        emptySnapshot = false,
        queueEmpty = queueEmpty,
    )

    @Test
    fun completed_whenSaturated() {
        val out = ExplorerStatusClassifier.classify(base(steps = 8, recipes = 4))
        assertEquals(ExplorationStatus.COMPLETED, out.status)
    }

    @Test
    fun budgetReached_whenStepsHit() {
        val out = ExplorerStatusClassifier.classify(
            base(steps = 31, recipes = 10, maxSteps = 30, queueEmpty = false),
        )
        assertEquals(ExplorationStatus.BUDGET_REACHED, out.status)
    }

    @Test
    fun lostApp_whenRecoveryExhausted() {
        val out = ExplorerStatusClassifier.classify(
            base(screens = 4, steps = 12).copy(recoveryExhausted = true),
        )
        assertEquals(ExplorationStatus.LOST_APP, out.status)
        assertEquals(ExplorerStatusClassifier.REASON_RECOVERY_EXHAUSTED, out.detail)
    }

    @Test
    fun nothingToExplore_ottaiStyle() {
        val out = ExplorerStatusClassifier.classify(
            base(screens = 1, steps = 1, recipes = 0, actionable = 0, queueEmpty = true),
        )
        assertEquals(ExplorationStatus.NOTHING_TO_EXPLORE, out.status)
        assertEquals(ExplorerStatusClassifier.REASON_NO_ACTIONABLE, out.detail)
    }

    @Test
    fun nothingToExplore_weatherPlugin() {
        val out = ExplorerStatusClassifier.classify(
            base(screens = 1, steps = 0, recipes = 0, actionable = 0, queueEmpty = true),
        )
        assertEquals(ExplorationStatus.NOTHING_TO_EXPLORE, out.status)
    }

    @Test
    fun nothingToExplore_loginHint() {
        val out = ExplorerStatusClassifier.classify(
            base(screens = 1, steps = 0, recipes = 0, actionable = 0).copy(
                rootTitle = "Sign in",
                rootLabels = listOf("Continue with Google", "Email"),
            ),
        )
        assertEquals(ExplorationStatus.NOTHING_TO_EXPLORE, out.status)
        assertEquals(ExplorerStatusClassifier.REASON_LOGIN_REQUIRED, out.detail)
    }

    @Test
    fun nothingToExplore_webViewHint() {
        val out = ExplorerStatusClassifier.classify(
            base(screens = 1, steps = 0, recipes = 0, actionable = 0).copy(hasWebViewHint = true),
        )
        assertEquals(ExplorationStatus.NOTHING_TO_EXPLORE, out.status)
        assertEquals(ExplorerStatusClassifier.REASON_WEBVIEW_ONLY, out.detail)
    }

    @Test
    fun failed_emptySnapshot() {
        val out = ExplorerStatusClassifier.classify(
            base(screens = 0, steps = 0, recipes = 0).copy(emptySnapshot = true),
        )
        assertEquals(ExplorationStatus.FAILED, out.status)
    }

    @Test
    fun neverCompleted_withZeroOneStepsAndZeroRecipes() {
        val out = ExplorerStatusClassifier.classify(
            base(screens = 1, steps = 1, recipes = 0, actionable = 2, queueEmpty = true),
        )
        assertNotEquals(ExplorationStatus.COMPLETED, out.status)
        assertEquals(ExplorationStatus.NOTHING_TO_EXPLORE, out.status)
    }
}
