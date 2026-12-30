package ru.vox.assistant.ui.assistant

import ru.vox.feature.a11y.TelegramSendClickPolicy

/**
 * Blocks a second [send_telegram_message] adapter call for the same chat+text
 * after an unconfirmed / do-not-resend outcome until the open chat has been
 * checked via [read_screen] or the user explicitly asks to send again.
 */
object TelegramResumeSendGuard {
    data class Pending(val chatNorm: String, val textNorm: String)

    @Volatile
    private var pending: Pending? = null

    @Volatile
    private var chatCheckedSincePending: Boolean = false

    @Volatile
    private var explicitResendAllowed: Boolean = false

    fun reset() {
        pending = null
        chatCheckedSincePending = false
        explicitResendAllowed = false
    }

    fun noteUnconfirmed(chat: String, text: String) {
        pending = Pending(norm(chat), norm(text))
        chatCheckedSincePending = false
        explicitResendAllowed = false
    }

    fun noteVerified(chat: String, text: String) {
        val p = pending ?: return
        if (p.chatNorm == norm(chat) && p.textNorm == norm(text)) {
            reset()
        }
    }

    fun noteChatChecked() {
        if (pending != null) {
            chatCheckedSincePending = true
        }
    }

    fun noteExplicitResendAllowed() {
        explicitResendAllowed = true
    }

    /** When [userText] clearly asks to send again, unlock a blocked resend. */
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
     * @return block message when the adapter must not run, or null when allowed.
     */
    fun blockReason(chat: String, text: String): String? {
        val p = pending ?: return null
        if (p.chatNorm != norm(chat) || p.textNorm != norm(text)) return null
        if (chatCheckedSincePending || explicitResendAllowed) return null
        return "Сначала проверь чат через read_screen — повторная отправка заблокирована. " +
            TelegramSendClickPolicy.MSG_DO_NOT_RESEND_BLINDLY
    }

    fun hasPending(): Boolean = pending != null

    private fun norm(raw: String): String =
        raw.trim().lowercase().replace(Regex("\\s+"), " ")
}
