package ru.vox.assistant.data.actionmemory

import ru.vox.assistant.data.ActionMemoryStore
import ru.vox.assistant.data.ActionRecipe
import ru.vox.assistant.data.defaultapps.DefaultAppCategory
import ru.vox.assistant.data.defaultapps.DefaultAppSelection
import ru.vox.core.debug.VoxDebugLog

/**
 * Matches a user utterance to an enabled [ActionRecipe] and extracts slot values.
 */
class ActionRecipeMatcher(
    private val store: ActionMemoryStore,
) {
    data class Match(
        val recipe: ActionRecipe,
        val slots: Map<String, String>,
    )

    fun findMatch(
        userQuery: String,
        defaultApps: Map<DefaultAppCategory, DefaultAppSelection> = emptyMap(),
        mentionedPackage: String? = null,
    ): Match? {
        val query = userQuery.trim()
        if (query.isEmpty()) return null
        if (ActionRecipeDestructivePolicy.isDestructiveQuery(query)) {
            VoxDebugLog.i(LOG_TAG, "match skip — destructive query")
            return null
        }
        val enabled = store.listEnabled()
        if (enabled.isEmpty()) return null

        val defaultPackages = defaultApps.values
            .map { it.packageName.trim().lowercase() }
            .filter { it.isNotEmpty() }
            .toSet()

        val candidates = mutableListOf<Pair<Match, Int>>()
        for (recipe in enabled) {
            if (recipe.steps.isEmpty()) continue
            if (recipe.intentKey.isBlank()) continue
            val slots = ActionSlotParameterizer.extractSlots(
                userQuery = query,
                intentKey = recipe.intentKey,
                declared = recipe.slots,
            ) ?: continue
            if (!packageCompatible(recipe, defaultPackages, mentionedPackage)) continue
            val score = score(recipe, slots, mentionedPackage, defaultPackages)
            candidates += Match(recipe, slots) to score
        }
        val best = candidates.maxByOrNull { it.second }?.first
        if (best != null) {
            VoxDebugLog.i(
                LOG_TAG,
                "hit id=${best.recipe.id} intent=${best.recipe.intentKey} slots=${best.slots.keys}",
            )
        }
        return best
    }

    private fun packageCompatible(
        recipe: ActionRecipe,
        defaultPackages: Set<String>,
        mentionedPackage: String?,
    ): Boolean {
        val target = recipe.packageName.trim().lowercase()
        if (target.isEmpty()) return true
        val mentioned = mentionedPackage?.trim()?.lowercase().orEmpty()
        if (mentioned.isNotEmpty()) {
            return mentioned == target
        }
        // Prefer recipes whose package is a configured default, but still allow others.
        return true
    }

    private fun score(
        recipe: ActionRecipe,
        slots: Map<String, String>,
        mentionedPackage: String?,
        defaultPackages: Set<String>,
    ): Int {
        var score = 10 + recipe.successCount - recipe.failCount
        score += slots.size * 2
        val target = recipe.packageName.trim().lowercase()
        val mentioned = mentionedPackage?.trim()?.lowercase().orEmpty()
        if (mentioned.isNotEmpty() && mentioned == target) score += 20
        if (target.isNotEmpty() && target in defaultPackages) score += 8
        score += recipe.steps.size
        return score
    }

    companion object {
        private const val LOG_TAG = "ActionMemory"
    }
}
