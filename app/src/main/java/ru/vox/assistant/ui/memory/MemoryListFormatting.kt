package ru.vox.assistant.ui.memory

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import ru.vox.assistant.data.MemoryFact

/**
 * Pure helpers for compact Memory list rows (unit-testable without Compose).
 */
object MemoryListFormatting {
    private val dateFormat = SimpleDateFormat("d MMM yyyy", Locale("ru"))

    fun title(fact: MemoryFact): String {
        val text = fact.text.trim()
        val colon = text.indexOf(':')
        if (colon in 1..40) {
            return text.substring(0, colon).trim()
        }
        return text
    }

    fun subtitle(fact: MemoryFact, nowMs: Long = System.currentTimeMillis()): String {
        val text = fact.text.trim()
        val colon = text.indexOf(':')
        val valuePart = if (colon in 1..40) {
            text.substring(colon + 1).trim().ifBlank { null }
        } else {
            null
        }
        val date = formatCreatedAt(fact.createdAt)
        return when {
            valuePart != null -> "$valuePart · $date"
            else -> date
        }
    }

    fun rowContentDescription(fact: MemoryFact): String =
        "Факт памяти: ${fact.text}. ${subtitle(fact)}"

    fun formatCreatedAt(createdAt: Long): String =
        dateFormat.format(Date(createdAt))
}
