package ru.vox.feature.a11y

/**
 * Pure helpers for [TelegramAdapter.sendMessage]: chat aliases, chat/text
 * de-swapping, and the invariant that search always receives the chat name.
 */
object TelegramSendPlanner {

    enum class Step {
        OPEN_TELEGRAM,
        FIND_CHAT_ON_SCREEN,
        OPEN_SEARCH,
        TYPE_CHAT_IN_SEARCH,
        OPEN_CHAT_FROM_RESULTS,
        TYPE_MESSAGE_BODY,
        PRESS_SEND,
        VERIFY_SENT,
    }

    data class NormalizedArgs(
        val chat: String,
        val text: String,
        val swapped: Boolean,
    )

    /**
     * If the model swapped chat/text (long sentence in chat, short name in text),
     * put them back. Search must always receive the chat name.
     */
    fun normalizeChatAndText(chat: String, text: String): NormalizedArgs {
        val c = chat.trim()
        val t = text.trim()
        if (c.isEmpty() || t.isEmpty()) return NormalizedArgs(c, t, swapped = false)
        if (looksLikeMessageBody(c) && looksLikeChatName(t)) {
            return NormalizedArgs(chat = t, text = c, swapped = true)
        }
        return NormalizedArgs(chat = c, text = t, swapped = false)
    }

    /** Text that must be typed into Telegram search — never the message body. */
    fun searchQuery(chat: String, text: String): String =
        normalizeChatAndText(chat, text).chat

    /** Message body for the composer field — never the chat name (unless identical). */
    fun messageBody(chat: String, text: String): String =
        normalizeChatAndText(chat, text).text

    fun chatSearchQueries(chat: String): List<String> {
        val base = chat.trim()
        if (base.isEmpty()) return emptyList()
        val out = linkedSetOf(base)
        val lower = base.lowercase().replace('ё', 'е')
        when {
            lower in SAVED_ALIASES -> out += SAVED_CANONICAL
            else -> {
                for (alias in SAVED_ALIASES) {
                    if (lower.contains(alias) || alias.contains(lower)) {
                        out += SAVED_CANONICAL
                        break
                    }
                }
            }
        }
        return out.toList()
    }

    fun looksLikeSearchField(hintHaystack: String): Boolean {
        val hay = hintHaystack.lowercase()
        return SEARCH_HINTS.any { hay.contains(it) }
    }

    fun looksLikeMessageField(hintHaystack: String): Boolean {
        val hay = hintHaystack.lowercase()
        if (looksLikeSearchField(hay)) return false
        return MESSAGE_HINTS.any { hay.contains(it) }
    }

    fun looksLikeMessageBody(value: String): Boolean {
        val v = value.trim()
        if (v.length >= 40) return true
        val words = v.split(Regex("""\s+""")).filter { it.isNotEmpty() }
        if (words.size >= 4) return true
        if (v.contains('?') || v.contains('!')) return true
        if (v.count { it == '.' } >= 1 && words.size >= 3) return true
        return false
    }

    fun looksLikeChatName(value: String): Boolean {
        val v = value.trim()
        if (v.isEmpty()) return false
        if (looksLikeMessageBody(v)) return false
        val words = v.split(Regex("""\s+""")).filter { it.isNotEmpty() }
        return v.length <= 40 && words.size <= 4
    }

    /** Expected automation order for documentation / tests. */
    val expectedSteps: List<Step> = listOf(
        Step.OPEN_TELEGRAM,
        Step.FIND_CHAT_ON_SCREEN,
        Step.OPEN_SEARCH,
        Step.TYPE_CHAT_IN_SEARCH,
        Step.OPEN_CHAT_FROM_RESULTS,
        Step.TYPE_MESSAGE_BODY,
        Step.PRESS_SEND,
        Step.VERIFY_SENT,
    )

    private val SAVED_CANONICAL = listOf("Избранное", "Saved Messages", "Saved messages")
    private val SAVED_ALIASES = setOf(
        "избранное",
        "избранные",
        "saved messages",
        "saved message",
        "избранное сообщение",
        "сохранённые",
        "сохраненные",
    )
    private val SEARCH_HINTS = listOf("поиск", "search", "найти")
    private val MESSAGE_HINTS = listOf("сообщение", "message", "написать", "write a message")
}
