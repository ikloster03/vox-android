package ru.vox.feature.a11y

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.delay
import ru.vox.core.debug.VoxDebugLog

/**
 * High-level Telegram automation using semantic a11y actions
 * (open → locate chat by name → ACTION_SET_TEXT message → click Send).
 *
 * Search always receives the chat name from [TelegramSendPlanner.searchQuery],
 * never the message body. Never reports fake "Сообщение отправлено".
 */
class TelegramAdapter(
    private val context: Context,
    private val serviceProvider: () -> VoxAccessibilityService? = { VoxAccessibilityService.instance },
) {
    data class Result(val ok: Boolean, val message: String)

    suspend fun openTelegram(): Result {
        for (pkg in TELEGRAM_PACKAGES) {
            val launch = context.packageManager.getLaunchIntentForPackage(pkg) ?: continue
            launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            return try {
                context.startActivity(launch)
                delay(OPEN_SETTLE_MS)
                Result(true, MSG_OPENED)
            } catch (t: Throwable) {
                Result(false, "Не удалось открыть Telegram ($pkg): ${t.message}")
            }
        }
        val deep = Intent(Intent.ACTION_VIEW, Uri.parse("tg://")).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return try {
            context.startActivity(deep)
            Result(true, "Открыт Telegram через deep link — продолжаю через экран")
        } catch (t: Throwable) {
            Result(false, "Telegram не установлен: ${t.message}")
        }
    }

    suspend fun sendMessage(chatQuery: String, text: String): Result {
        val normalized = TelegramSendPlanner.normalizeChatAndText(chatQuery, text)
        val chat = normalized.chat
        val body = normalized.text
        if (chat.isBlank()) {
            return Result(false, "Нужно имя чата (chat), а не только текст сообщения.")
        }
        if (body.isBlank()) {
            return Result(false, "Нужен текст сообщения (text).")
        }

        val open = openTelegram()
        if (!open.ok) return open

        val service = serviceProvider()
            ?: return Result(false, "$MSG_OPENED_CONTINUE ${MSG_A11Y_REQUIRED}")

        delay(SCREEN_SETTLE_MS)
        val chatQueries = TelegramSendPlanner.chatSearchQueries(chat)

        // 1) Try to open chat from the visible chat list (no search).
        var chatOpened = clickChatOnScreen(service, chatQueries, excludeEditable = true)
        if (chatOpened) {
            // List / gesture taps need a settle before the composer appears.
            delay(SCREEN_SETTLE_MS)
        }

        // 2) Otherwise open search and type the CHAT name only — never the message body.
        if (!chatOpened) {
            ensureSearchOpen(service)
            delay(250)
            val searchField = findSearchFieldId(service)
                ?: return Result(
                    false,
                    "$MSG_OPENED_CONTINUE Не найдено поле поиска. Чат «$chat» не открыт. " +
                        MSG_SEND_NOT_CONFIRMED,
                )
            val searchText = TelegramSendPlanner.searchQuery(chat, body)
            if (searchText != chat && !normalized.swapped) {
                // Defensive: planner must never hand the message body to search.
                return Result(
                    false,
                    "$MSG_OPENED_CONTINUE Внутренняя ошибка: в поиск попал не chat.",
                )
            }
            if (!service.performSetText(searchField, searchText)) {
                return Result(
                    false,
                    "$MSG_OPENED_CONTINUE Не удалось ввести «$searchText» в поиск Telegram.",
                )
            }
            delay(450)
            chatOpened = clickChatOnScreen(
                service,
                chatQueries,
                excludeEditable = true,
                excludeNodeId = searchField,
            )
            if (!chatOpened) {
                return Result(
                    false,
                    "$MSG_OPENED_CONTINUE Чат «$chat» не найден в результатах поиска. " +
                        MSG_SEND_NOT_CONFIRMED,
                )
            }
            delay(SCREEN_SETTLE_MS)
        }

        // 3) Message composer must be present and must not be the search field.
        val messageField = findMessageFieldId(service)
            ?: return Result(
                false,
                "$MSG_OPENED_CONTINUE Чат «$chat» не открыт как экран переписки " +
                    "(нет поля «Сообщение»). $MSG_SEND_NOT_CONFIRMED",
            )

        val messageText = TelegramSendPlanner.messageBody(chat, body)
        if (!service.performSetText(messageField, messageText)) {
            return Result(
                false,
                "$MSG_OPENED_CONTINUE Не удалось вставить текст в поле сообщения.",
            )
        }

        val sendMatch = findSendButtonWithPolling(service)
            ?: return Result(
                false,
                "$MSG_OPENED_CONTINUE Кнопка Отправить не найдена. $MSG_SEND_NOT_CONFIRMED",
            )

        if (!service.performSemanticClick(sendMatch.nodeId)) {
            VoxDebugLog.w(
                TAG,
                "sendButton click failed id=${sendMatch.nodeId} method=${sendMatch.method.name.lowercase()}",
            )
            return Result(false, "$MSG_OPENED_CONTINUE Не удалось нажать Отправить.")
        }
        delay(350)

        if (messageFieldStillContains(service, messageText)) {
            return Result(
                false,
                "$MSG_OPENED_CONTINUE Нажата кнопка Отправить, но текст остался в поле ввода. " +
                    MSG_SEND_NOT_CONFIRMED,
            )
        }

        TalkBackBridge.announce(service, "Текст отправлен в чат $chat")
        return Result(true, MSG_SEND_VERIFIED)
    }

    private suspend fun ensureSearchOpen(service: VoxAccessibilityService) {
        if (findSearchFieldId(service) != null) return
        val searchButton = findNodeIdContaining(service, listOf("поиск", "search"))
            ?: liveNodes(service).firstOrNull { node ->
                node.clickable && (
                    node.viewId?.contains("search", ignoreCase = true) == true ||
                        node.desc?.contains("search", ignoreCase = true) == true ||
                        node.desc?.contains("поиск", ignoreCase = true) == true
                    )
            }?.id
        if (searchButton != null) {
            service.performSemanticClick(searchButton)
            delay(350)
        }
    }

    private fun clickChatOnScreen(
        service: VoxAccessibilityService,
        queries: List<String>,
        excludeEditable: Boolean,
        excludeNodeId: Int? = null,
    ): Boolean {
        val lowered = queries.map { it.lowercase() }
        val matches = liveNodes(service).filter { candidate ->
            if (excludeNodeId != null && candidate.id == excludeNodeId) return@filter false
            if (excludeEditable && candidate.editable) return@filter false
            val hay = listOfNotNull(candidate.text, candidate.desc).joinToString(" ").lowercase()
            if (hay.isBlank()) return@filter false
            lowered.any { q -> hay == q || hay.contains(q) || hay.startsWith("$q,") || hay.startsWith("$q ") }
        }
        if (matches.isEmpty()) return false
        // Prefer clickable rows; text/ViewGroup hits still go through click fallbacks (parent / gesture).
        val node = matches.firstOrNull { it.clickable } ?: matches.first()
        return service.performSemanticClick(node.id)
    }

    private fun findSearchFieldId(service: VoxAccessibilityService): Int? {
        val editable = liveNodes(service).filter { it.editable }
        return editable.firstOrNull { node ->
            val hay = listOfNotNull(node.text, node.desc, node.viewId).joinToString(" ")
            TelegramSendPlanner.looksLikeSearchField(hay)
        }?.id
    }

    private fun findMessageFieldId(service: VoxAccessibilityService): Int? {
        val editable = liveNodes(service).filter { it.editable }
        val preferred = editable.firstOrNull { node ->
            val hay = listOfNotNull(node.text, node.desc, node.viewId).joinToString(" ")
            TelegramSendPlanner.looksLikeMessageField(hay)
        }
        if (preferred != null) return preferred.id
        // Fallback: last editable that is NOT a search field.
        return editable.lastOrNull { node ->
            val hay = listOfNotNull(node.text, node.desc, node.viewId).joinToString(" ")
            !TelegramSendPlanner.looksLikeSearchField(hay)
        }?.id
    }

    private fun messageFieldStillContains(service: VoxAccessibilityService, text: String): Boolean {
        val needle = text.trim()
        if (needle.isEmpty()) return false
        return liveNodes(service).any { node ->
            node.editable && node.text?.contains(needle) == true
        }
    }

    private fun liveNodes(service: VoxAccessibilityService): List<ScreenDistiller.DistilledNode> {
        // Same preferred non-Vox window as clicks / read_screen — never the overlay tree.
        return service.currentDistilledNodes()
    }

    private fun findNodeIdContaining(
        service: VoxAccessibilityService,
        queries: List<String>,
    ): Int? {
        val lowered = queries.map { it.lowercase() }
        return liveNodes(service).firstOrNull { node ->
            val hay = listOfNotNull(node.text, node.desc, node.viewId).joinToString(" ").lowercase()
            lowered.any { hay.contains(it) }
        }?.id
    }

    /**
     * Telegram animates mic → Send after SET_TEXT; poll until the control appears
     * (label / viewId / geometric fallback beside the composer).
     */
    private suspend fun findSendButtonWithPolling(
        service: VoxAccessibilityService,
    ): TelegramSendButtonFinder.Match? {
        val deadline = android.os.SystemClock.elapsedRealtime() + TelegramSendButtonFinder.POLL_TIMEOUT_MS
        var attempt = 0
        var lastViews: List<TelegramSendButtonFinder.NodeView> = emptyList()
        while (true) {
            attempt++
            val views = TelegramSendButtonFinder.fromDistilled(liveNodes(service))
            lastViews = views
            val match = TelegramSendButtonFinder.find(views)
            if (match != null) {
                VoxDebugLog.i(
                    TAG,
                    "sendButton matched id=${match.nodeId} method=${match.method.name.lowercase()} " +
                        "attempt=$attempt",
                )
                return match
            }
            val now = android.os.SystemClock.elapsedRealtime()
            if (now >= deadline) break
            delay(TelegramSendButtonFinder.POLL_INTERVAL_MS)
        }
        VoxDebugLog.w(
            TAG,
            "sendButton not found after ${TelegramSendButtonFinder.POLL_TIMEOUT_MS}ms " +
                "attempts=$attempt row=${TelegramSendButtonFinder.rowDiagnostics(lastViews)}",
        )
        return null
    }

    companion object {
        private const val TAG = "Telegram"

        const val TELEGRAM_PACKAGE = "org.telegram.messenger"
        const val TELEGRAM_WEB_PACKAGE = "org.telegram.messenger.web"
        const val TELEGRAM_X_PACKAGE = "org.thunderdog.challegram"

        val TELEGRAM_PACKAGES = listOf(
            TELEGRAM_PACKAGE,
            TELEGRAM_WEB_PACKAGE,
            TELEGRAM_X_PACKAGE,
        )

        const val MSG_OPENED = "Telegram открыт"
        const val MSG_OPENED_CONTINUE = "Открыт Telegram — продолжаю через экран."
        const val MSG_A11Y_REQUIRED =
            "Сервис доступности Vox не активен — автоматическая отправка невозможна."
        const val MSG_SEND_NOT_CONFIRMED =
            "Не удалось отправить автоматически. Не сообщай пользователю, что сообщение отправлено."
        const val MSG_SEND_VERIFIED =
            "Текст убран из поля ввода после Отправить — похоже, сообщение ушло. " +
                "Если нужно, проверь чат через read_screen."

        /** Legacy / forbidden success copy — must never be returned by [sendMessage]. */
        const val FORBIDDEN_FAKE_SUCCESS = "Сообщение отправлено"

        private const val OPEN_SETTLE_MS = 800L
        private const val SCREEN_SETTLE_MS = 500L
    }
}
