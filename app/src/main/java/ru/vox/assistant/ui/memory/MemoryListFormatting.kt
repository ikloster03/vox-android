package ru.vox.assistant.ui.memory

import ru.vox.assistant.R
import ru.vox.assistant.data.ActionRecipe
import ru.vox.assistant.data.MemoryFact
import ru.vox.assistant.data.MemoryFactCategory
import ru.vox.assistant.data.MemoryFactSource

/**
 * Pure helpers for compact Memory list rows (unit-testable without Compose).
 * Category/source labels resolve via [strings] so they stay locale-aware.
 */
object MemoryListFormatting {
    fun title(fact: MemoryFact): String = fact.text.trim()

    fun subtitle(fact: MemoryFact, strings: (Int) -> String): String {
        val category = categoryLabel(fact.category, strings)
        val source = sourceLabel(fact.source, strings)
        return "$category · $source"
    }

    fun rowContentDescription(fact: MemoryFact, strings: (Int) -> String): String =
        "Факт памяти: ${fact.text}. ${subtitle(fact, strings)}"

    fun categoryLabel(category: MemoryFactCategory, strings: (Int) -> String): String = when (category) {
        MemoryFactCategory.PEOPLE -> strings(R.string.memory_category_people)
        MemoryFactCategory.PREFERENCES -> strings(R.string.memory_category_preferences)
        MemoryFactCategory.HABITS -> strings(R.string.memory_category_habits)
        MemoryFactCategory.OTHER -> strings(R.string.memory_category_other)
    }

    fun sourceLabel(source: MemoryFactSource, strings: (Int) -> String): String = when (source) {
        MemoryFactSource.AUTO -> strings(R.string.memory_source_auto)
        MemoryFactSource.MANUAL -> strings(R.string.memory_source_manual)
    }

    fun actionTitle(recipe: ActionRecipe): String =
        recipe.title.trim().ifBlank { "Сценарий" }

    fun actionSubtitle(recipe: ActionRecipe): String {
        val app = recipe.appLabel.trim().ifBlank {
            recipe.packageName.trim().ifBlank { "Приложение" }
        }
        val steps = recipe.steps.size
        val stepsLabel = when (steps) {
            0 -> "0 шагов"
            1 -> "1 шаг"
            in 2..4 -> "$steps шага"
            else -> "$steps шагов"
        }
        val status = enabledStatusLabel(recipe)
        val stats = "✓${recipe.successCount} · ✗${recipe.failCount}"
        return "$app · $stepsLabel · $status · $stats"
    }

    fun enabledStatusLabel(recipe: ActionRecipe): String = when {
        recipe.enabled -> "Включено"
        recipe.failCount >= 3 -> "Отключено (ошибки)"
        else -> "Отключено"
    }

    fun actionStatsLine(recipe: ActionRecipe): String {
        val version = if (recipe.appVersionCode > 0L) {
            "версия ${recipe.appVersionCode}"
        } else {
            "версия неизвестна"
        }
        return "Успехи: ${recipe.successCount} · Ошибки: ${recipe.failCount} · $version"
    }

    fun actionSlotsLine(recipe: ActionRecipe): String {
        if (recipe.slots.isEmpty()) return "Слоты не заданы"
        return recipe.slots.joinToString(separator = ", ") { slot ->
            val example = slot.example?.takeIf { it.isNotBlank() }
            if (example != null) "${slot.name}=«$example»" else slot.name
        }
    }

    fun actionRowContentDescription(recipe: ActionRecipe): String =
        "Сценарий действия: ${actionTitle(recipe)}. ${actionSubtitle(recipe)}"

    fun stepLabel(ordinal: Int, humanLabel: String, actionType: String): String {
        val label = humanLabel.trim().ifBlank { actionType.trim().ifBlank { "Шаг" } }
        return "${ordinal + 1}. $label"
    }
}

enum class MemorySubsection {
    FACTS,
    ACTIONS,
}
