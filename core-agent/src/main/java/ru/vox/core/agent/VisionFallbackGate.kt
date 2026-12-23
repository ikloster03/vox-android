package ru.vox.core.agent

/**
 * Decides when [BuiltinTools.ANALYZE_SCREEN_VISION] is allowed as a fallback.
 * Pure string/policy helpers — no Android dependency.
 */
object VisionFallbackGate {
    const val SPARSE_NODE_THRESHOLD = 3
    const val MAX_CALLS_PER_TURN = 3

    data class Decision(
        val allowed: Boolean,
        val reasonCode: String,
        val messageRu: String,
        val messageEn: String,
    )

    fun evaluate(
        enabled: Boolean,
        callsThisTurn: Int,
        latestReadScreenJson: String?,
        userText: String?,
        stallRecoveryHint: Boolean,
        localeIsRu: Boolean = true,
    ): Decision {
        if (!enabled) {
            return Decision(
                allowed = false,
                reasonCode = "vision_disabled",
                messageRu = "Vision-фоллбэк выключен. Включите «Vision-фоллбэк по скриншоту» в Настройках → LLM.",
                messageEn = "Vision fallback is off. Enable “Screenshot vision fallback” in Settings → LLM.",
            )
        }
        if (callsThisTurn >= MAX_CALLS_PER_TURN) {
            return Decision(
                allowed = false,
                reasonCode = "vision_cap_exceeded",
                messageRu = "Лимит vision-вызовов в этом ходе исчерпан (макс. $MAX_CALLS_PER_TURN).",
                messageEn = "Vision call limit for this turn reached (max $MAX_CALLS_PER_TURN).",
            )
        }
        val sparse = isSparseScreen(latestReadScreenJson)
        val visualAsk = userAskedForVisualInspection(userText)
        if (sparse || stallRecoveryHint || visualAsk) {
            val code = when {
                visualAsk -> "user_visual_ask"
                stallRecoveryHint -> "stall_recovery"
                else -> "sparse_screen"
            }
            return Decision(
                allowed = true,
                reasonCode = code,
                messageRu = "ok",
                messageEn = "ok",
            )
        }
        return Decision(
            allowed = false,
            reasonCode = "fallback_not_needed",
            messageRu = "Сначала вызови read_screen. analyze_screen_vision — только если дерево пустое/редкое, " +
                "застряли на ui_action, или пользователь явно просит осмотреть экран визуально.",
            messageEn = "Call read_screen first. Use analyze_screen_vision only when the tree is empty/sparse, " +
                "ui_action is stalled, or the user explicitly asked for a visual screen check.",
        )
    }

    fun isSparseScreen(screenJson: String?): Boolean {
        if (screenJson.isNullOrBlank()) return true
        val trimmed = screenJson.trim()
        if (trimmed == "[]" || trimmed == "{}") return true
        if (ScreenHistoryCompactor.isAlreadyStalePlaceholder(trimmed)) {
            // Stale placeholder still carries a node estimate.
            val nodes = ScreenHistoryCompactor.estimateNodeCount(trimmed)
            return nodes <= SPARSE_NODE_THRESHOLD
        }
        val nodes = ScreenHistoryCompactor.estimateNodeCount(trimmed)
        if (nodes <= SPARSE_NODE_THRESHOLD) return true
        return !hasMeaningfulInteractiveOrText(trimmed)
    }

    fun hasMeaningfulInteractiveOrText(screenJson: String): Boolean {
        val clickable = Regex(""""clickable"\s*:\s*true""").containsMatchIn(screenJson)
        val editable = Regex(""""editable"\s*:\s*true""").containsMatchIn(screenJson)
        val textField = Regex(""""text"\s*:\s*"([^"\\]|\\.){2,}"""").containsMatchIn(screenJson)
        val descField = Regex(""""desc"\s*:\s*"([^"\\]|\\.){2,}"""").containsMatchIn(screenJson)
        return clickable || editable || textField || descField
    }

    fun userAskedForVisualInspection(userText: String?): Boolean {
        if (userText.isNullOrBlank()) return false
        val t = userText.lowercase()
        val ru = listOf(
            "визуальн",
            "по скриншоту",
            "скриншот",
            "что видишь на экране",
            "осмотри экран",
            "посмотри визуально",
            "картинк",
            "по изображению",
            "vision",
        )
        val en = listOf(
            "visually",
            "screenshot",
            "look at the screen",
            "what do you see",
            "inspect the screen visually",
            "from the image",
            "vision fallback",
        )
        return (ru + en).any { t.contains(it) }
    }

    fun refusalMessage(decision: Decision, localeIsRu: Boolean): String {
        val code = decision.reasonCode
        val body = if (localeIsRu) decision.messageRu else decision.messageEn
        return "error: $code — $body"
    }

    /** Hint appended to stall finalization when vision is enabled but unused. */
    fun stallVisionHint(localeIsRu: Boolean, visionEnabled: Boolean, visionUsedThisTurn: Boolean): String? {
        if (!visionEnabled || visionUsedThisTurn) return null
        return if (localeIsRu) {
            " Если дерево доступности пустое или экран кастомный (Canvas/WebView/Flutter), " +
                "включите Vision-фоллбэк в настройках и попросите осмотреть экран визуально " +
                "(analyze_screen_vision)."
        } else {
            " If the accessibility tree is empty or the UI is custom (Canvas/WebView/Flutter), " +
                "enable Vision fallback in Settings and ask for a visual screen check " +
                "(analyze_screen_vision)."
        }
    }
}
