package ru.vox.feature.a11y

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.delay

/**
 * High-level Telegram automation using semantic a11y actions
 * (open → locate chat → ACTION_SET_TEXT → click Send).
 *
 * Never reports "Сообщение отправлено" unless the message field was cleared after Send —
 * merely opening Telegram or dispatching a click is not enough.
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
        val open = openTelegram()
        if (!open.ok) return open

        val service = serviceProvider()
            ?: return Result(
                false,
                "$MSG_OPENED_CONTINUE ${MSG_A11Y_REQUIRED}",
            )

        delay(SCREEN_SETTLE_MS)
        val screen = service.currentScreenJson()

        val chatField = findEditableNodeId(service, preferHint = listOf("поиск", "search", "chat"))
        var chatOpened = false
        if (chatField != null) {
            val typed = service.performSetText(chatField, chatQuery)
            if (!typed) {
                return Result(
                    false,
                    "$MSG_OPENED_CONTINUE Не удалось ввести «$chatQuery» в поиск Telegram.",
                )
            }
            delay(300)
            val chatNode = findNodeIdContaining(service, listOf(chatQuery))
            if (chatNode != null && chatNode != chatField) {
                service.performSemanticClick(chatNode)
                delay(SCREEN_SETTLE_MS)
                chatOpened = true
            }
        }

        val messageField = findEditableNodeId(service, preferHint = listOf("сообщение", "message"))
        if (messageField == null) {
            return Result(
                false,
                buildString {
                    append(MSG_OPENED_CONTINUE)
                    append(' ')
                    append(MSG_SEND_NOT_CONFIRMED)
                    if (!chatOpened) {
                        append(" Чат «$chatQuery» не открыт.")
                    }
                    append(" Экран: ")
                    append(screen.take(180))
                },
            )
        }

        if (!service.performSetText(messageField, text)) {
            return Result(
                false,
                "$MSG_OPENED_CONTINUE Не удалось вставить текст через ACTION_SET_TEXT.",
            )
        }
        delay(200)

        val sendNode = findNodeIdContaining(service, listOf("отправить", "send"))
            ?: findClickableNearSend(service)
        if (sendNode == null) {
            return Result(
                false,
                "$MSG_OPENED_CONTINUE Кнопка Отправить не найдена. $MSG_SEND_NOT_CONFIRMED",
            )
        }

        val clicked = service.performSemanticClick(sendNode)
        if (!clicked) {
            return Result(false, "$MSG_OPENED_CONTINUE Не удалось нажать Отправить.")
        }
        delay(350)

        // Verify: if the message field still holds our text, the send did not complete.
        val stillThere = messageFieldStillContains(service, text)
        if (stillThere) {
            return Result(
                false,
                "$MSG_OPENED_CONTINUE Нажата кнопка Отправить, но текст остался в поле ввода. " +
                    MSG_SEND_NOT_CONFIRMED,
            )
        }

        TalkBackBridge.announce(service, "Текст отправлен в чат $chatQuery")
        return Result(true, MSG_SEND_VERIFIED)
    }

    private fun messageFieldStillContains(service: VoxAccessibilityService, text: String): Boolean {
        val needle = text.trim()
        if (needle.isEmpty()) return false
        return liveNodes(service).any { node ->
            node.editable && node.text?.contains(needle) == true
        }
    }

    private fun liveNodes(service: VoxAccessibilityService): List<ScreenDistiller.DistilledNode> {
        val root = service.rootInActiveWindow ?: return emptyList()
        return try {
            ScreenDistiller().distillNodes(root)
        } finally {
            root.recycle()
        }
    }

    private fun findEditableNodeId(
        service: VoxAccessibilityService,
        preferHint: List<String>,
    ): Int? {
        val editable = liveNodes(service).filter { it.editable }
        if (editable.isEmpty()) return null
        val preferred = editable.firstOrNull { node ->
            val hay = listOfNotNull(node.text, node.desc, node.viewId).joinToString(" ").lowercase()
            preferHint.any { hint -> hay.contains(hint) }
        }
        return preferred?.id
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

    private fun findClickableNearSend(service: VoxAccessibilityService): Int? {
        return liveNodes(service).lastOrNull { node ->
            node.clickable && (
                node.viewId?.contains("send", ignoreCase = true) == true ||
                    node.desc?.contains("send", ignoreCase = true) == true ||
                    node.desc?.contains("отправить", ignoreCase = true) == true
                )
        }?.id
    }

    companion object {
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
