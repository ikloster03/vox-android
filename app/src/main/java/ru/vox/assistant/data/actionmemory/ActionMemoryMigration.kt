package ru.vox.assistant.data.actionmemory

import ru.vox.assistant.data.ActionRecipe
import ru.vox.assistant.data.ActionRecipeStep
import ru.vox.core.debug.VoxDebugLog
import ru.vox.feature.a11y.ScreenDistiller

/**
 * Cleans legacy / unsafe action recipes on [ru.vox.assistant.data.ActionMemoryStore] load.
 */
object ActionMemoryMigration {
    private const val LOG_TAG = "ActionMemory"

    /** `{recipient}` immediately followed by `:` and digits — e.g. `{recipient}:30`. */
    private val CORRUPT_RECIPIENT_TIME =
        Regex("""\{recipient\}\s*:\s*\d""", RegexOption.IGNORE_CASE)

    fun migrate(recipes: List<ActionRecipe>): List<ActionRecipe> {
        var changed = false
        val next = recipes.map { recipe ->
            val reasons = mutableListOf<String>()
            if (CORRUPT_RECIPIENT_TIME.containsMatchIn(recipe.intentKey)) {
                reasons += "corrupt_recipient_time_slot"
            }
            if (hasUnsafeAmbiguousToggle(recipe)) {
                reasons += "legacy_ambiguous_toggle"
            }
            if (reasons.isEmpty()) {
                if (recipe.schemaVersion >= ActionRecipe.CURRENT_SCHEMA_VERSION) {
                    recipe
                } else {
                    changed = true
                    recipe.copy(schemaVersion = ActionRecipe.CURRENT_SCHEMA_VERSION)
                }
            } else {
                changed = true
                VoxDebugLog.w(
                    LOG_TAG,
                    "migrate disable id=${recipe.id} reasons=${reasons.joinToString(",")}",
                )
                recipe.copy(
                    enabled = false,
                    schemaVersion = ActionRecipe.CURRENT_SCHEMA_VERSION,
                    updatedAt = maxOf(recipe.updatedAt, System.currentTimeMillis()),
                )
            }
        }
        return if (changed) next else recipes
    }

    fun hasCorruptRecipientTimeSlot(intentKey: String): Boolean =
        CORRUPT_RECIPIENT_TIME.containsMatchIn(intentKey)

    fun hasUnsafeAmbiguousToggle(recipe: ActionRecipe): Boolean {
        if (recipe.schemaVersion >= ActionRecipe.CURRENT_SCHEMA_VERSION &&
            recipe.steps.none { isAmbiguousToggleStep(it) && it.rowContext.isNullOrBlank() }
        ) {
            return false
        }
        return recipe.steps.any { step ->
            isAmbiguousToggleStep(step) && step.rowContext.isNullOrBlank()
        }
    }

    fun isAmbiguousToggleStep(step: ActionRecipeStep): Boolean {
        if (!step.actionType.equals("click", ignoreCase = true) &&
            !step.actionType.equals(ActionRecipeRecorder.ACTION_SET_TOGGLE, ignoreCase = true)
        ) {
            return false
        }
        val sel = step.selector
        if (sel.checkable == true) return true
        if (ScreenDistiller.isToggleClass(sel.cls)) return true
        val label = (sel.staticText ?: sel.desc)?.trim().orEmpty()
        if (label.isNotEmpty() && ScreenDistiller.isGenericControlLabel(label)) return true
        return false
    }
}
