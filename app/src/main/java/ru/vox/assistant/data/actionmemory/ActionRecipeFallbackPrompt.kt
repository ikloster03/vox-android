package ru.vox.assistant.data.actionmemory

import ru.vox.assistant.data.ActionRecipe
import ru.vox.assistant.data.ActionRecipeStep

/**
 * Builds the LLM-facing instruction when local replay stops early.
 */
object ActionRecipeFallbackPrompt {
    fun build(
        originalQuery: String,
        recipe: ActionRecipe,
        completedSteps: List<ActionRecipeStep>,
        reason: String,
    ): String {
        val done = if (completedSteps.isEmpty()) {
            "Локальный автопрогон не выполнил ни одного шага."
        } else {
            completedSteps.joinToString(separator = "; ") { step ->
                "${step.ordinal + 1}) ${step.humanLabel.ifBlank { step.actionType }}"
            }.let { "Уже выполнено локально: $it." }
        }
        return buildString {
            append(originalQuery.trim())
            append("\n\n[ActionMemory fallback] Рецепт «")
            append(recipe.title)
            append("» остановился (")
            append(reason)
            append("). ")
            append(done)
            append(" Продолжи задачу с текущего экрана инструментами. ")
            append("Не повторяй уже выполненные шаги без необходимости.")
        }
    }
}
