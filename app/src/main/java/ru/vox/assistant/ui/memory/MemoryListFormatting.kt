package ru.vox.assistant.ui.memory

import ru.vox.assistant.data.ActionRecipe
import ru.vox.assistant.data.MemoryFact
import ru.vox.assistant.data.MemoryFactCategory
import ru.vox.assistant.data.MemoryFactSource

/**
 * Pure helpers for compact Memory list rows (unit-testable without Compose).
 */
object MemoryListFormatting {
    fun title(fact: MemoryFact): String = fact.text.trim()

    fun subtitle(fact: MemoryFact): String {
        val category = categoryLabel(fact.category)
        val source = sourceLabel(fact.source)
        return "$category · $source"
    }

    fun rowContentDescription(fact: MemoryFact): String =
        "Факт памяти: ${fact.text}. ${subtitle(fact)}"

    fun categoryLabel(category: MemoryFactCategory): String = when (category) {
        MemoryFactCategory.PEOPLE -> "Люди"
        MemoryFactCategory.PREFERENCES -> "Предпочтения"
        MemoryFactCategory.HABITS -> "Привычки"
        MemoryFactCategory.OTHER -> "Другое"
    }

    fun sourceLabel(source: MemoryFactSource): String = when (source) {
        MemoryFactSource.AUTO -> "Авто"
        MemoryFactSource.MANUAL -> "Вручную"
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
        val status = if (recipe.enabled) "Включено" else "Выключено"
        return "$app · $stepsLabel · $status"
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
