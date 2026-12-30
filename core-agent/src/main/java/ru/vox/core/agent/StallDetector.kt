package ru.vox.core.agent

/**
 * Detects ReAct stalls: identical tool calls in a row, or ui_action steps that
 * do not change the screen fingerprint / keep erroring.
 */
class StallDetector(
    private val identicalCallLimit: Int = DEFAULT_IDENTICAL_CALL_LIMIT,
    private val noChangeUiActionLimit: Int = DEFAULT_NO_CHANGE_UI_LIMIT,
) {
    data class Observation(
        val toolName: String,
        val argumentsNormalized: String,
        val screenFingerprint: String?,
        val isError: Boolean,
    )

    data class Stall(
        val reason: StallReason,
        val stuckOn: String,
        val likelyCause: String,
        val consecutiveCount: Int,
    )

    enum class StallReason {
        IDENTICAL_TOOL_CALLS,
        UI_NO_SCREEN_CHANGE,
    }

    private var lastSignature: String? = null
    private var identicalStreak: Int = 0
    private var lastUiFingerprint: String? = null
    private var uiNoChangeStreak: Int = 0
    private var lastToolName: String = ""
    private var lastArgs: String = ""

    fun reset() {
        lastSignature = null
        identicalStreak = 0
        lastUiFingerprint = null
        uiNoChangeStreak = 0
        lastToolName = ""
        lastArgs = ""
    }

    fun observe(observation: Observation): Stall? {
        // Observation-only tools are often repeated on purpose (e.g. read_screen).
        if (observation.toolName !in IDENTICAL_STALL_EXEMPT) {
            val signature = "${observation.toolName}|${observation.argumentsNormalized}"
            if (signature == lastSignature) {
                identicalStreak += 1
            } else {
                lastSignature = signature
                identicalStreak = 1
            }
            lastToolName = observation.toolName
            lastArgs = observation.argumentsNormalized

            if (identicalStreak >= identicalCallLimit) {
                return Stall(
                    reason = StallReason.IDENTICAL_TOOL_CALLS,
                    stuckOn = "${observation.toolName}(${observation.argumentsNormalized})",
                    likelyCause = likelyCauseForIdentical(observation),
                    consecutiveCount = identicalStreak,
                )
            }
        } else {
            // Break the identical streak when the agent inspects the screen / updates progress.
            lastSignature = null
            identicalStreak = 0
        }

        if (observation.toolName == BuiltinTools.UI_ACTION) {
            val fp = observation.screenFingerprint
            when {
                observation.isError -> {
                    uiNoChangeStreak += 1
                }
                fp == null -> {
                    // Unknown post-action screen — do not inflate the streak.
                }
                lastUiFingerprint == null -> {
                    lastUiFingerprint = fp
                    // First observed fingerprint after a click — not yet a stall.
                    uiNoChangeStreak = 0
                }
                fp == lastUiFingerprint -> {
                    uiNoChangeStreak += 1
                }
                else -> {
                    lastUiFingerprint = fp
                    uiNoChangeStreak = 0
                }
            }
            if (uiNoChangeStreak >= noChangeUiActionLimit) {
                return Stall(
                    reason = StallReason.UI_NO_SCREEN_CHANGE,
                    stuckOn = "ui_action(${observation.argumentsNormalized})",
                    likelyCause = likelyCauseForUi(observation),
                    consecutiveCount = uiNoChangeStreak,
                )
            }
        } else if (
            observation.toolName in setOf(BuiltinTools.READ_SCREEN, BuiltinTools.WAIT_FOR) &&
            observation.screenFingerprint != null
        ) {
            if (observation.screenFingerprint != lastUiFingerprint) {
                lastUiFingerprint = observation.screenFingerprint
                uiNoChangeStreak = 0
            }
        }
        return null
    }

    private fun likelyCauseForIdentical(obs: Observation): String = when {
        obs.toolName == BuiltinTools.UI_ACTION && obs.isError ->
            "button not clickable or node missing / repeated error"
        obs.toolName == BuiltinTools.UI_ACTION ->
            "screen did not respond to the same click/scroll"
        obs.toolName == BuiltinTools.READ_SCREEN &&
            (obs.screenFingerprint == null || obs.screenFingerprint.contains("nodes=0")) ->
            "empty accessibility tree"
        else -> "repeated identical tool call without progress"
    }

    private fun likelyCauseForUi(obs: Observation): String = when {
        obs.isError -> "button not clickable, missing permission, or repeated ui_action error"
        obs.screenFingerprint == null || obs.screenFingerprint.contains("nodes=0") ->
            "empty accessibility tree"
        else -> "screen did not change after click/scroll"
    }

    companion object {
        const val DEFAULT_IDENTICAL_CALL_LIMIT = 3
        const val DEFAULT_NO_CHANGE_UI_LIMIT = 4

        private val IDENTICAL_STALL_EXEMPT = setOf(
            BuiltinTools.READ_SCREEN,
            BuiltinTools.WAIT_FOR,
            BuiltinTools.ANALYZE_SCREEN_VISION,
            BuiltinTools.UPDATE_PROGRESS,
            BuiltinTools.GET_CURRENT_TIME,
            BuiltinTools.GET_LAST_ACTION,
            BuiltinTools.LIST_PLAN_TASKS,
            BuiltinTools.GET_WEATHER,
        )

        fun normalizeArgs(argsJson: String): String {
            val trimmed = argsJson.trim()
            if (trimmed.isEmpty()) return "{}"
            // Drop insignificant whitespace for stable comparison.
            return trimmed.replace(Regex("\\s+"), "")
        }

        /**
         * Lightweight fingerprint: package + hash of text/bounds-ish content.
         * Pure string ops — no Android dependency.
         */
        fun fingerprint(screenJson: String?): String? {
            if (screenJson.isNullOrBlank()) return null
            val pkg = ScreenHistoryCompactor.extractPackage(screenJson) ?: "?"
            val nodes = ScreenHistoryCompactor.estimateNodeCount(screenJson)
            val digest = screenJson.hashCode()
            return "pkg=$pkg;nodes=$nodes;h=$digest"
        }
    }
}
