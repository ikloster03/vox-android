package ru.vox.feature.a11y.explorer

/**
 * Maps exploration outcomes to honest [ExplorationStatus] values.
 */
object ExplorerStatusClassifier {

    const val REASON_NO_ACTIONABLE = "no_actionable_nodes"
    const val REASON_LOGIN_REQUIRED = "login_required"
    const val REASON_WEBVIEW_ONLY = "webview_only"
    const val REASON_EMPTY_SNAPSHOT = "empty_target_snapshot"
    const val REASON_RECOVERY_EXHAUSTED = "recovery_exhausted"
    const val REASON_BUDGET = "step_budget_reached"
    const val REASON_TIME_BUDGET = "time_budget_reached"
    const val REASON_STALL = "stall"
    const val REASON_CANCELLED = "cancelled"

    @Deprecated("Use REASON_TIME_BUDGET", ReplaceWith("REASON_TIME_BUDGET"))
    const val REASON_TIMEOUT = REASON_TIME_BUDGET

    data class Input(
        val screens: Int,
        val stepsTaken: Int,
        val recipes: Int,
        val actionableOnRoot: Int,
        val maxSteps: Int,
        val timedOut: Boolean,
        val cancelled: Boolean,
        val cancelReason: String?,
        val recoveryExhausted: Boolean,
        val emptySnapshot: Boolean,
        val queueEmpty: Boolean,
        val rootTitle: String = "",
        val rootLabels: List<String> = emptyList(),
        val hasWebViewHint: Boolean = false,
    )

    data class Outcome(
        val status: ExplorationStatus,
        val detail: String?,
    )

    fun classify(input: Input): Outcome {
        if (input.emptySnapshot) {
            return Outcome(ExplorationStatus.FAILED, REASON_EMPTY_SNAPSHOT)
        }
        if (input.recoveryExhausted) {
            return Outcome(ExplorationStatus.LOST_APP, REASON_RECOVERY_EXHAUSTED)
        }
        if (input.cancelReason == REASON_STALL ||
            (input.cancelled && input.cancelReason == REASON_STALL)
        ) {
            return Outcome(ExplorationStatus.FAILED, REASON_STALL)
        }
        if (input.timedOut) {
            return if (input.screens == 0) {
                Outcome(ExplorationStatus.FAILED, REASON_TIME_BUDGET)
            } else {
                Outcome(ExplorationStatus.BUDGET_REACHED, REASON_TIME_BUDGET)
            }
        }
        if (input.cancelled && input.cancelReason != null &&
            input.cancelReason != REASON_RECOVERY_EXHAUSTED
        ) {
            // User / overlay / a11y stop — keep FAILED only when nothing was mapped.
            return if (input.screens == 0) {
                Outcome(ExplorationStatus.FAILED, input.cancelReason)
            } else {
                Outcome(ExplorationStatus.BUDGET_REACHED, input.cancelReason)
            }
        }

        val nothing = detectNothingToExplore(input)
        if (nothing != null) {
            return Outcome(ExplorationStatus.NOTHING_TO_EXPLORE, nothing)
        }

        if (input.stepsTaken >= input.maxSteps && !input.queueEmpty) {
            return Outcome(ExplorationStatus.BUDGET_REACHED, REASON_BUDGET)
        }
        if (input.stepsTaken >= input.maxSteps) {
            // Budget hit but queue drained — still budget if graph may be incomplete.
            return Outcome(ExplorationStatus.BUDGET_REACHED, REASON_BUDGET)
        }

        // Saturated: queue empty, still within budget.
        if (input.queueEmpty && input.screens > 0 && input.stepsTaken > 1) {
            return Outcome(ExplorationStatus.COMPLETED, null)
        }
        if (input.queueEmpty && input.screens > 0 && input.recipes > 0) {
            return Outcome(ExplorationStatus.COMPLETED, null)
        }

        // Guard: never COMPLETED with 0–1 steps and 0 recipes.
        if (input.stepsTaken <= 1 && input.recipes == 0) {
            return Outcome(
                ExplorationStatus.NOTHING_TO_EXPLORE,
                nothing ?: REASON_NO_ACTIONABLE,
            )
        }

        return if (input.screens == 0) {
            Outcome(ExplorationStatus.FAILED, input.cancelReason ?: "no_screens")
        } else {
            Outcome(ExplorationStatus.COMPLETED, null)
        }
    }

    fun detectNothingToExplore(input: Input): String? {
        if (input.screens == 0) return null
        if (input.actionableOnRoot > 0 && input.stepsTaken > 1) return null
        if (input.hasWebViewHint && input.actionableOnRoot == 0) {
            return REASON_WEBVIEW_ONLY
        }
        if (looksLikeLogin(input.rootTitle, input.rootLabels)) {
            return REASON_LOGIN_REQUIRED
        }
        if (input.actionableOnRoot == 0 && input.stepsTaken <= 1 && input.recipes == 0) {
            return REASON_NO_ACTIONABLE
        }
        if (input.stepsTaken <= 1 && input.recipes == 0 && input.queueEmpty) {
            return REASON_NO_ACTIONABLE
        }
        return null
    }

    fun looksLikeLogin(title: String, labels: List<String>): Boolean {
        val blob = (listOf(title) + labels)
            .joinToString(" ")
            .lowercase()
        val keys = listOf(
            "войти", "вход", "логин", "login", "sign in", "signin", "log in",
            "зарегистрир", "sign up", "password", "пароль", "email",
            "продолжить с google", "continue with google", "create account",
        )
        return keys.any { blob.contains(it) }
    }

    fun looksLikeWebView(nodes: List<ExplorerNode>): Boolean {
        if (nodes.isEmpty()) return true
        return nodes.any { n ->
            val cls = n.className.orEmpty().lowercase()
            cls.contains("webview") || cls.contains("flutter") ||
                cls.contains("surfaceview")
        } && nodes.none { it.isClickable && !it.isEditable }
    }
}
