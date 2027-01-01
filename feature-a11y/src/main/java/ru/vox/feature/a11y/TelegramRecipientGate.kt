package ru.vox.feature.a11y

import ru.vox.core.debug.VoxDebugLog

/**
 * Shared recipient gate for Telegram type/send paths outside [TelegramAdapter]
 * (ReAct `ui_action`, action-memory replay). Fail closed when the foreground
 * package is Telegram and the action would type into the composer or press Send
 * without unique recipient evidence.
 */
object TelegramRecipientGate {

    enum class Action {
        SET_TEXT,
        CLICK_SEND,
    }

    data class Decision(
        val allowed: Boolean,
        val abortMessage: String? = null,
        val evidence: TelegramChatContext.RecipientEvidence? = null,
    )

    fun isTelegramPackage(packageName: String?): Boolean {
        val pkg = packageName?.trim().orEmpty()
        if (pkg.isEmpty()) return false
        return TelegramAdapter.TELEGRAM_PACKAGES.any {
            pkg.equals(it, ignoreCase = true) || pkg.startsWith("$it.")
        }
    }

    /** An open header verifies an independently supplied recipient. It cannot supply one. */
    fun beforeTypeOrSend(
        nodes: List<ScreenDistiller.DistilledNode>,
        packageName: String?,
        expectedChatQueries: List<String>,
        targetNode: ScreenDistiller.DistilledNode?,
        action: Action,
    ): Decision {
        if (!isTelegramPackage(packageName) && !isTelegramPackage(targetNode?.packageName) &&
            nodes.none { isTelegramPackage(it.packageName) }
        ) {
            return Decision(allowed = true)
        }
        // An unresolved id or a blind coordinate tap cannot be classified safely.
        if (targetNode == null || nodes.none { it == targetNode } ||
            (!packageName.isNullOrBlank() && !isTelegramPackage(packageName))
        ) {
            return Decision(false, TelegramAdapter.MSG_RECIPIENT_UNVERIFIED)
        }
        if (!actionAppliesToTarget(nodes, targetNode, action)) {
            return Decision(allowed = true)
        }

        val evidence = TelegramChatContext.evaluateRecipient(nodes, expectedChatQueries)
        if (evidence.allowsTypeOrSend) {
            return Decision(allowed = true, evidence = evidence)
        }
        val message = when {
            expectedChatQueries.none { it.isNotBlank() } -> TelegramAdapter.MSG_RECIPIENT_REQUIRED
            evidence.status == TelegramChatContext.RecipientStatus.AMBIGUOUS ||
                evidence.status == TelegramChatContext.RecipientStatus.BUBBLE_ONLY ->
                TelegramAdapter.MSG_RECIPIENT_AMBIGUOUS
            else -> TelegramAdapter.MSG_RECIPIENT_UNVERIFIED
        }
        VoxDebugLog.w(
            LOG_TAG,
            "gate refuse action=$action status=${evidence.status} ${evidence.diagnostics}",
        )
        return Decision(allowed = false, abortMessage = message, evidence = evidence)
    }

    /** Re-evaluate on every poll, including the retry. Both decisions use one snapshot. */
    data class SendProbe(
        val match: TelegramSendButtonFinder.Match? = null,
        val refusal: TelegramChatContext.RecipientEvidence? = null,
    )

    fun probeSend(nodes: List<ScreenDistiller.DistilledNode>, expectedChatQueries: List<String>): SendProbe {
        val evidence = TelegramChatContext.evaluateRecipient(nodes, expectedChatQueries)
        if (!evidence.allowsTypeOrSend) return SendProbe(refusal = evidence)
        val views = TelegramSendButtonFinder.fromDistilled(nodes)
        return SendProbe(match = TelegramSendButtonFinder.find(views))
    }

    private fun actionAppliesToTarget(
        nodes: List<ScreenDistiller.DistilledNode>,
        target: ScreenDistiller.DistilledNode,
        action: Action,
    ): Boolean = when (action) {
        Action.SET_TEXT -> {
            // A draft may itself contain "search". Only exempt a positively identified search field.
            !TelegramChatContext.isSearchField(target)
        }
        Action.CLICK_SEND -> {
            val views = TelegramSendButtonFinder.fromDistilled(nodes)
            // More than one Send control may be visible. Check the requested control,
            // not just the first label selected by the high-level adapter.
            listOfNotNull(target.desc, target.viewId, target.text).any(TelegramSendButtonFinder::looksLikeSendLabel) ||
                TelegramSendButtonFinder.findByBounds(views)?.nodeId == target.id
        }
    }

    private const val LOG_TAG = "TgRecipientGate"
}
