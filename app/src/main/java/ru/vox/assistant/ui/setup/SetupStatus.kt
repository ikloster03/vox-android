package ru.vox.assistant.ui.setup

/**
 * Pure helpers for Permissions screen status labels and summary.
 */
object SetupStatus {

    data class Item(
        val id: String,
        val connected: Boolean,
        /** Extra detail (e.g. assistant component name); never a second status word. */
        val detail: String? = null,
    )

    data class Summary(
        val connectedCount: Int,
        val totalCount: Int,
        val requiredCount: Int,
    ) {
        val allConnected: Boolean get() = requiredCount == 0
    }

    fun summarize(items: List<Item>): Summary {
        val connected = items.count { it.connected }
        return Summary(
            connectedCount = connected,
            totalCount = items.size,
            requiredCount = items.size - connected,
        )
    }

    /** Single status label — never «Готово — Готово». */
    fun statusLabel(connected: Boolean, enabledWording: Boolean = false): String =
        when {
            connected && enabledWording -> "Включено"
            connected -> "Подключено"
            else -> "Не подключено"
        }

    fun talkBackDescription(
        title: String,
        connected: Boolean,
        detail: String?,
        enabledWording: Boolean = false,
    ): String {
        val status = statusLabel(connected, enabledWording)
        return buildString {
            append(title)
            append(". Статус: ")
            append(status)
            if (!detail.isNullOrBlank() && !detail.equals(status, ignoreCase = true) &&
                detail != "Готово" && detail != "Требуется настройка"
            ) {
                append(". ")
                append(detail)
            }
        }
    }
}
