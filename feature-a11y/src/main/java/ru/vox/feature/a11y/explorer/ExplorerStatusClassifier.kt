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
    const val REASON_SCREEN_BUDGET = "screen_budget_reached"
    const val REASON_UNREACHABLE = "unreachable_nodes"
    const val REASON_TIMEOUT = "timeout"
    const val REASON_STALL = "stall"

    data class Input(
        val screens: Int,
        val stepsTaken: Int,
        val recipes: Int,
        val actionableOnRoot: Int,
        val maxSteps: Int,
        val timedOut: Boolean = false,
        val cancelled: Boolean = false,
        val cancelReason: String? = null,
        val recoveryExhausted: Boolean = false,
        val emptySnapshot: Boolean = false,
        /** True when no reachable actionable node is left unexplored. */
        val queueEmpty: Boolean = true,
        val screenBudgetReached: Boolean = false,
        val rootTitle: String = "",
        val rootLabels: List<String> = emptyList(),
        val hasWebViewHint: Boolean = false,
        val hasPasswordField: Boolean = false,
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
        if (input.cancelled) {
            val reason = input.cancelReason ?: "cancelled"
            return if (input.screens == 0 || reason == REASON_STALL) {
                Outcome(ExplorationStatus.FAILED, reason)
            } else {
                Outcome(ExplorationStatus.BUDGET_REACHED, reason)
            }
        }
        if (input.screens == 0) {
            return Outcome(ExplorationStatus.FAILED, input.cancelReason ?: "no_screens")
        }
        if (input.timedOut) {
            return Outcome(ExplorationStatus.BUDGET_REACHED, REASON_TIMEOUT)
        }
        if (!input.queueEmpty && input.stepsTaken >= input.maxSteps) {
            return Outcome(ExplorationStatus.BUDGET_REACHED, REASON_BUDGET)
        }
        if (!input.queueEmpty && input.screenBudgetReached) {
            return Outcome(ExplorationStatus.BUDGET_REACHED, REASON_SCREEN_BUDGET)
        }
        detectNothingToExplore(input)?.let {
            return Outcome(ExplorationStatus.NOTHING_TO_EXPLORE, it)
        }
        if (!input.queueEmpty) {
            return Outcome(ExplorationStatus.BUDGET_REACHED, REASON_UNREACHABLE)
        }
        return Outcome(ExplorationStatus.COMPLETED, null)
    }

    fun detectNothingToExplore(input: Input): String? {
        if (input.screens == 0 || input.recipes > 0) return null
        val trivial = input.actionableOnRoot == 0 || input.stepsTaken <= 1 || input.screens <= 1
        if (!trivial) return null
        return when {
            input.hasPasswordField || looksLikeLogin(input.rootTitle, input.rootLabels) ->
                REASON_LOGIN_REQUIRED
            input.hasWebViewHint -> REASON_WEBVIEW_ONLY
            else -> REASON_NO_ACTIONABLE
        }
    }

    fun looksLikeLogin(title: String, labels: List<String>): Boolean {
        val blob = (listOf(title) + labels).joinToString(" ").lowercase()
        return LOGIN_KEYS.any { blob.contains(it) }
    }

    fun looksLikeWebView(nodes: List<ExplorerNode>): Boolean = nodes.any { isWebViewClass(it.className) }

    fun isWebViewClass(className: String?): Boolean {
        val cls = className?.lowercase() ?: return false
        return cls.contains("webview") || cls.contains("flutter")
    }

    private val LOGIN_KEYS = listOf(
        "войти", "вход в аккаунт", "вход в систему", "логин", "авториз",
        "зарегистрир", "пароль", "login", "log in", "sign in", "signin",
        "sign up", "password", "create account", "continue with google",
    )
}
