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

    /**
     * When [expectedChatQueries] is empty, still require that some unique open
     * chat header is visible before typing into a message field / clicking Send
     * (identity must not be hidden). Prefer passing the intended chat queries.
     */
    fun beforeTypeOrSend(
        nodes: List<ScreenDistiller.DistilledNode>,
        packageName: String?,
        expectedChatQueries: List<String>,
        targetNode: ScreenDistiller.DistilledNode?,
        action: Action,
    ): Decision {
        if (!isTelegramPackage(packageName) && !nodes.any { isTelegramPackage(it.packageName) }) {
            return Decision(allowed = true)
        }
        if (!actionAppliesToTarget(nodes, targetNode, action)) {
            return Decision(allowed = true)
        }

        val queries = expectedChatQueries.map { it.trim() }.filter { it.isNotEmpty() }
        val evidence = if (queries.isNotEmpty()) {
            TelegramChatContext.evaluateRecipient(nodes, queries)
        } else {
            // No intended chat: require a visible unique header + composer so we
            // never type/send into a chat with hidden identity.
            requireVisibleOpenChatIdentity(nodes)
        }
        if (evidence.allowsTypeOrSend) {
            return Decision(allowed = true, evidence = evidence)
        }
        val message = when (evidence.status) {
            TelegramChatContext.RecipientStatus.AMBIGUOUS,
            TelegramChatContext.RecipientStatus.BUBBLE_ONLY,
            -> TelegramAdapter.MSG_RECIPIENT_AMBIGUOUS
            else -> TelegramAdapter.MSG_RECIPIENT_UNVERIFIED
        }
        VoxDebugLog.w(
            LOG_TAG,
            "gate refuse action=$action status=${evidence.status} ${evidence.diagnostics}",
        )
        return Decision(allowed = false, abortMessage = message, evidence = evidence)
    }

    private fun requireVisibleOpenChatIdentity(
        nodes: List<ScreenDistiller.DistilledNode>,
    ): TelegramChatContext.RecipientEvidence {
        val composer = TelegramChatContext.findMessageComposer(nodes)
            ?: return TelegramChatContext.RecipientEvidence(
                status = TelegramChatContext.RecipientStatus.MISSING,
                diagnostics = TelegramChatContext.privacySafeDiagnostics(
                    nodes,
                    emptyList(),
                    "no_composer",
                ),
            )
        // Probe with empty-incompatible: use header candidates via a synthetic
        // check — any short header present counts as identity visible only when
        // evaluate finds UNIQUE for that header's own label.
        val headerLabel = nodes.firstOrNull { node ->
            if (node.editable) return@firstOrNull false
            val top = node.top
            val composerTop = composer.top
            if (top != null && composerTop != null && top >= composerTop) return@firstOrNull false
            val hay = listOfNotNull(node.text, node.desc).joinToString(" ").trim()
            hay.isNotEmpty() && hay.length <= 80
        }?.let { listOfNotNull(it.text, it.desc).firstOrNull { s -> s.isNotBlank() } }
        if (headerLabel.isNullOrBlank()) {
            return TelegramChatContext.RecipientEvidence(
                status = TelegramChatContext.RecipientStatus.MISSING,
                diagnostics = TelegramChatContext.privacySafeDiagnostics(
                    nodes,
                    emptyList(),
                    "identity_hidden",
                ),
            )
        }
        return TelegramChatContext.evaluateRecipient(nodes, listOf(headerLabel))
    }

    private fun actionAppliesToTarget(
        nodes: List<ScreenDistiller.DistilledNode>,
        targetNode: ScreenDistiller.DistilledNode?,
        action: Action,
    ): Boolean {
        when (action) {
            Action.SET_TEXT -> {
                val target = targetNode ?: return false
                if (!target.editable) return false
                val hay = listOfNotNull(target.text, target.desc, target.viewId).joinToString(" ")
                if (TelegramSendPlanner.looksLikeSearchField(hay)) return false
                // Message composer or any non-search editable in an open chat.
                return TelegramChatContext.findMessageComposer(nodes)?.id == target.id ||
                    TelegramSendPlanner.looksLikeMessageField(hay)
            }
            Action.CLICK_SEND -> {
                if (targetNode == null) return false
                val views = TelegramSendButtonFinder.fromDistilled(nodes)
                val send = TelegramSendButtonFinder.find(views) ?: return false
                return send.nodeId == targetNode.id
            }
        }
    }

    private const val LOG_TAG = "TgRecipientGate"
}
