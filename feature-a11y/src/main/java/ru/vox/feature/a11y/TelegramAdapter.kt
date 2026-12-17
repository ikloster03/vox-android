package ru.vox.feature.a11y

import android.content.Context
import android.content.Intent
import android.net.Uri
import kotlinx.coroutines.delay

/**
 * High-level Telegram automation using semantic a11y actions
 * (open → locate chat → ACTION_SET_TEXT → click Send).
 */
class TelegramAdapter(
    private val context: Context,
    private val serviceProvider: () -> VoxAccessibilityService? = { VoxAccessibilityService.instance },
) {
    data class Result(val ok: Boolean, val message: String)

    suspend fun openTelegram(): Result {
        val launch = context.packageManager.getLaunchIntentForPackage(TELEGRAM_PACKAGE)
            ?: context.packageManager.getLaunchIntentForPackage(TELEGRAM_X_PACKAGE)
        if (launch == null) {
            val deep = Intent(Intent.ACTION_VIEW, Uri.parse("tg://")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            return try {
                context.startActivity(deep)
                Result(true, "Telegram открыт через deep link")
            } catch (t: Throwable) {
                Result(false, "Telegram не установлен: ${t.message}")
            }
        }
        launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(launch)
        delay(OPEN_SETTLE_MS)
        return Result(true, "Telegram открыт")
    }

    suspend fun sendMessage(chatQuery: String, text: String): Result {
        val open = openTelegram()
        if (!open.ok) return open

        val service = serviceProvider()
            ?: return Result(false, "Сервис доступности Vox не активен")

        delay(SCREEN_SETTLE_MS)
        val screen = service.currentScreenJson()

        val chatField = findEditableNodeId(service, preferHint = listOf("поиск", "search", "chat"))
        if (chatField != null) {
            service.performSetText(chatField, chatQuery)
            delay(300)
            val chatNode = findNodeIdContaining(service, listOf(chatQuery))
            if (chatNode != null) {
                service.performSemanticClick(chatNode)
                delay(SCREEN_SETTLE_MS)
            }
        }

        val messageField = findEditableNodeId(service, preferHint = listOf("сообщение", "message"))
            ?: return Result(false, "Не найдено поле ввода сообщения. Экран: $screen")

        if (!service.performSetText(messageField, text)) {
            return Result(false, "Не удалось вставить текст через ACTION_SET_TEXT")
        }
        delay(200)

        val sendNode = findNodeIdContaining(service, listOf("отправить", "send"))
            ?: findClickableNearSend(service)
            ?: return Result(false, "Кнопка Отправить не найдена")

        val clicked = service.performSemanticClick(sendNode)
        return if (clicked) {
            TalkBackBridge.announce(service, "Сообщение отправлено в $chatQuery")
            Result(true, "Сообщение отправлено")
        } else {
            Result(false, "Не удалось нажать Отправить")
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
        return (preferred ?: editable.last()).id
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
                node.cls?.contains("Image", ignoreCase = true) == true ||
                    node.viewId?.contains("send", ignoreCase = true) == true
                )
        }?.id
    }

    companion object {
        const val TELEGRAM_PACKAGE = "org.telegram.messenger"
        const val TELEGRAM_X_PACKAGE = "org.thunderdog.challegram"
        private const val OPEN_SETTLE_MS = 800L
        private const val SCREEN_SETTLE_MS = 500L
    }
}
