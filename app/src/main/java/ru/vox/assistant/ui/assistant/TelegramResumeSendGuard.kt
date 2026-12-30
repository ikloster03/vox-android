package ru.vox.assistant.ui.assistant

import ru.vox.assistant.data.UnconfirmedTelegramSend
import ru.vox.feature.a11y.ScreenDistiller
import ru.vox.feature.a11y.TelegramChatContext
import ru.vox.feature.a11y.TelegramRecipientGate
import ru.vox.feature.a11y.TelegramSendClickPolicy
import ru.vox.feature.a11y.TelegramSendPlanner

/**
 * Blocks a second Telegram send (adapter or guarded `ui_action` Send) for the
 * same chat+text after an unconfirmed outcome until the **target** chat is open
 * per the #84 recipient check, or the user explicitly asks to send again.
 *
 * Holds several pending entries (one per chat+text). Persistable snapshot omits
 * nothing required for matching but must never be logged with message text.
 */
object TelegramResumeSendGuard {

    data class Pending(
        val chatNorm: String,
        val textNorm: String,
        val chatChecked: Boolean = false,
        val explicitResend: Boolean = false,
    ) {
        fun key(): String = keyOf(chatNorm, textNorm)

        /** Redacted — never print message text in logs / diagnostics. */
        override fun toString(): String =
            "Pending(chat=$chatNorm, textLen=${textNorm.length}, checked=$chatChecked, " +
                "explicit=$explicitResend)"
    }

    sealed class ScreenCheckResult {
        data class AlreadySent(val chat: String, val text: String) : ScreenCheckResult()
        data class TargetChatOpen(val chat: String, val text: String) : ScreenCheckResult()
        data class AskUser(val question: String) : ScreenCheckResult()
        data object NoMatch : ScreenCheckResult()
    }

    private val pending = linkedMapOf<String, Pending>()

    fun reset() {
        pending.clear()
    }

    fun noteUnconfirmed(chat: String, text: String) {
        val c = norm(chat)
        val t = norm(text)
        if (c.isEmpty() || t.isEmpty()) return
        val k = keyOf(c, t)
        pending[k] = Pending(chatNorm = c, textNorm = t)
    }

    fun noteVerified(chat: String, text: String) {
        pending.remove(keyOf(norm(chat), norm(text)))
    }

    fun noteExplicitResendAllowed(chat: String? = null, text: String? = null) {
        if (chat != null && text != null) {
            val k = keyOf(norm(chat), norm(text))
            val p = pending[k] ?: return
            pending[k] = p.copy(explicitResend = true)
            return
        }
        pending.keys.toList().forEach { k ->
            val p = pending[k] ?: return@forEach
            pending[k] = p.copy(explicitResend = true)
        }
    }

    /** When [userText] clearly asks to send again, unlock blocked resends. */
    fun noteUserText(userText: String?) {
        val t = userText?.lowercase().orEmpty()
        if (t.isEmpty()) return
        val explicit = t.contains("ещё раз") ||
            t.contains("еще раз") ||
            t.contains("отправь повторно") ||
            t.contains("повтори отправ") ||
            t.contains("send again") ||
            t.contains("resend")
        if (explicit) noteExplicitResendAllowed()
    }

    /**
     * Evaluate a Telegram screen read against pending entries.
     * Only the open target chat (#84) counts; chat list / other chats do not.
     * If the outgoing message is already visible, resolve as done.
     */
    fun evaluateScreenCheck(
        nodes: List<ScreenDistiller.DistilledNode>,
        packageName: String?,
    ): ScreenCheckResult {
        if (pending.isEmpty()) return ScreenCheckResult.NoMatch
        if (!TelegramRecipientGate.isTelegramPackage(packageName) &&
            nodes.none { TelegramRecipientGate.isTelegramPackage(it.packageName) }
        ) {
            return ScreenCheckResult.NoMatch
        }
        var ask: String? = null
        for (p in pending.values.toList()) {
            val queries = TelegramSendPlanner.chatSearchQueries(p.chatNorm)
            val evidence = TelegramChatContext.evaluateRecipient(nodes, queries)
            when (evidence.status) {
                TelegramChatContext.RecipientStatus.AMBIGUOUS,
                TelegramChatContext.RecipientStatus.BUBBLE_ONLY,
                -> {
                    ask = "Не уверен, тот ли это чат «${p.chatNorm}». " +
                        "Уточни: сообщение уже ушло, или отправить ещё раз?"
                    continue
                }
                else -> Unit
            }
            if (!evidence.allowsTypeOrSend) continue
            val labels = nodes.flatMap { listOf(it.text, it.desc) }
            val editableFlags = nodes.flatMap { listOf(it.editable, it.editable) }
            val visible = TelegramSendClickPolicy.countMessageInChat(
                nodeLabels = labels,
                messageText = p.textNorm,
                editableFlags = editableFlags,
            ) > 0
            if (visible) {
                noteVerified(p.chatNorm, p.textNorm)
                return ScreenCheckResult.AlreadySent(p.chatNorm, p.textNorm)
            }
            pending[p.key()] = p.copy(chatChecked = true)
            return ScreenCheckResult.TargetChatOpen(p.chatNorm, p.textNorm)
        }
        if (ask != null) return ScreenCheckResult.AskUser(ask)
        return ScreenCheckResult.NoMatch
    }

    /**
     * @return block message when send must not run, or null when allowed.
     */
    fun blockReason(chat: String, text: String): String? {
        val p = pending[keyOf(norm(chat), norm(text))] ?: return null
        if (p.chatChecked || p.explicitResend) return null
        return "Сначала проверь чат через read_screen — повторная отправка заблокирована. " +
            TelegramSendClickPolicy.MSG_DO_NOT_RESEND_BLINDLY
    }

    fun hasPending(): Boolean = pending.isNotEmpty()

    fun pendingCount(): Int = pending.size

    /** Persistable copy — callers must not log [UnconfirmedTelegramSend.textNorm]. */
    fun snapshotForPlan(): List<UnconfirmedTelegramSend> =
        pending.values.map {
            UnconfirmedTelegramSend(chatNorm = it.chatNorm, textNorm = it.textNorm)
        }

    fun restoreFromPlan(entries: List<UnconfirmedTelegramSend>) {
        pending.clear()
        entries.forEach { e ->
            if (e.chatNorm.isNotBlank() && e.textNorm.isNotBlank()) {
                val k = keyOf(e.chatNorm, e.textNorm)
                pending[k] = Pending(chatNorm = e.chatNorm, textNorm = e.textNorm)
            }
        }
    }

    fun clearMatching(chat: String, text: String) = noteVerified(chat, text)

    private fun norm(raw: String): String =
        raw.trim().lowercase().replace(Regex("\\s+"), " ")

    private fun keyOf(chatNorm: String, textNorm: String): String = "$chatNorm\u0000$textNorm"
}
