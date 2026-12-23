package ru.vox.assistant.ui.setup

import ru.vox.assistant.R

/**
 * Pure helpers for Permissions screen status labels and summary.
 * [strings] resolves Android string resource ids so labels stay locale-aware.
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
    fun statusLabel(
        connected: Boolean,
        enabledWording: Boolean = false,
        strings: (Int) -> String,
    ): String =
        when {
            connected && enabledWording -> strings(R.string.setup_status_enabled)
            connected -> strings(R.string.setup_status_connected)
            else -> strings(R.string.setup_status_missing_short)
        }

    fun talkBackDescription(
        title: String,
        connected: Boolean,
        detail: String?,
        enabledWording: Boolean = false,
        strings: (Int) -> String,
    ): String {
        val status = statusLabel(connected, enabledWording, strings)
        val done = strings(R.string.status_ok)
        val missing = strings(R.string.status_missing)
        return buildString {
            append(title)
            append(". ")
            append(status)
            if (!detail.isNullOrBlank() && !detail.equals(status, ignoreCase = true) &&
                detail != done && detail != missing
            ) {
                append(". ")
                append(detail)
            }
        }
    }
}
