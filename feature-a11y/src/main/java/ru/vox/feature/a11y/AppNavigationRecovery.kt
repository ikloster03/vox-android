package ru.vox.feature.a11y

/**
 * Multi-level navigation recovery policy for UI adapters.
 *
 * Level 1 — Back unwind (≤[MAX_BACK_STEPS]).
 * Level 2 — Clean relaunch signal (caller performs HOME + relaunch + exactly one retry).
 *
 * Pure orchestration via callbacks so unit tests do not need Android framework I/O.
 */
object AppNavigationRecovery {

    const val MAX_BACK_STEPS = 3
    const val BACK_SETTLE_MS = 400L
    const val RELAUNCH_SETTLE_MS = 900L
    /** Exactly one clean relaunch retry — never loop. */
    const val MAX_CLEAN_RELAUNCH = 1

    const val LOG_TAG = "Recovery"

    enum class Level {
        BACK,
        RELAUNCH,
    }

    data class Step(
        val level: Level,
        val detail: String,
        val success: Boolean,
    )

    data class BackUnwindResult(
        val recovered: Boolean,
        val backsPressed: Int,
        val steps: List<Step>,
    )

    data class RelaunchPlan(
        /** True when the caller should HOME + clean-relaunch and retry once. */
        val shouldRelaunch: Boolean,
        val reason: String,
    )

    /**
     * Level 1: press Back until [isRecovered] or [maxBackSteps] exhausted.
     */
    suspend fun backUnwind(
        isRecovered: suspend () -> Boolean,
        pressBack: suspend () -> Boolean,
        settle: suspend (Long) -> Unit,
        maxBackSteps: Int = MAX_BACK_STEPS,
        settleMs: Long = BACK_SETTLE_MS,
    ): BackUnwindResult {
        val steps = mutableListOf<Step>()
        if (isRecovered()) {
            steps += Step(Level.BACK, "already_navigable", success = true)
            return BackUnwindResult(recovered = true, backsPressed = 0, steps = steps)
        }
        var pressed = 0
        while (pressed < maxBackSteps) {
            val ok = pressBack()
            pressed++
            steps += Step(
                level = Level.BACK,
                detail = "global_back #$pressed ok=$ok",
                success = ok,
            )
            settle(settleMs)
            if (isRecovered()) {
                steps += Step(Level.BACK, "recovered_after_back_$pressed", success = true)
                return BackUnwindResult(recovered = true, backsPressed = pressed, steps = steps)
            }
        }
        steps += Step(Level.BACK, "exhausted_after_$pressed", success = false)
        return BackUnwindResult(recovered = false, backsPressed = pressed, steps = steps)
    }

    /**
     * Level 2 gate: allow at most [MAX_CLEAN_RELAUNCH] relaunch when Back failed
     * and [relaunchAlreadyUsed] is false.
     */
    fun planCleanRelaunch(
        backRecovered: Boolean,
        relaunchAlreadyUsed: Boolean,
        maxRelaunch: Int = MAX_CLEAN_RELAUNCH,
    ): RelaunchPlan {
        if (backRecovered) {
            return RelaunchPlan(shouldRelaunch = false, reason = "back_already_recovered")
        }
        if (relaunchAlreadyUsed || maxRelaunch < 1) {
            return RelaunchPlan(shouldRelaunch = false, reason = "relaunch_budget_exhausted")
        }
        return RelaunchPlan(shouldRelaunch = true, reason = "back_exhausted_try_clean_relaunch")
    }

    /**
     * Full Level 1 → Level 2 decision helper used by adapters and tests.
     * Does not itself relaunch; returns whether the caller should.
     */
    suspend fun recoverNavigation(
        isRecovered: suspend () -> Boolean,
        pressBack: suspend () -> Boolean,
        settle: suspend (Long) -> Unit,
        relaunchAlreadyUsed: Boolean,
        maxBackSteps: Int = MAX_BACK_STEPS,
        settleMs: Long = BACK_SETTLE_MS,
    ): RecoveryDecision {
        val unwind = backUnwind(
            isRecovered = isRecovered,
            pressBack = pressBack,
            settle = settle,
            maxBackSteps = maxBackSteps,
            settleMs = settleMs,
        )
        val plan = planCleanRelaunch(
            backRecovered = unwind.recovered,
            relaunchAlreadyUsed = relaunchAlreadyUsed,
        )
        return RecoveryDecision(
            back = unwind,
            shouldCleanRelaunch = plan.shouldRelaunch,
            relaunchReason = plan.reason,
            steps = unwind.steps + listOfNotNull(
                plan.shouldRelaunch.takeIf { it }?.let {
                    Step(Level.RELAUNCH, plan.reason, success = true)
                },
            ),
        )
    }

    data class RecoveryDecision(
        val back: BackUnwindResult,
        val shouldCleanRelaunch: Boolean,
        val relaunchReason: String,
        val steps: List<Step>,
    )

    fun formatSteps(steps: List<Step>): List<String> =
        steps.map { step ->
            val mark = if (step.success) "ok" else "fail"
            "${step.level.name.lowercase()}: ${step.detail} [$mark]"
        }

    /** Intent flags for a clean task relaunch (documented contract for AppLauncher). */
    const val CLEAN_RELAUNCH_FLAGS_DOC =
        "FLAG_ACTIVITY_NEW_TASK | FLAG_ACTIVITY_CLEAR_TOP | FLAG_ACTIVITY_RESET_TASK_IF_NEEDED"
}
