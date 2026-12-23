package ru.vox.assistant.data.actionmemory

import ru.vox.assistant.data.ActionRecipeStep
import ru.vox.feature.a11y.NodeRematchPolicy
import ru.vox.feature.a11y.ScreenDistiller

/**
 * Pure helpers for ActionMemory list/toggle click safety.
 */
object ActionRecipeRowGuard {

    data class ResolveResult(
        val node: ScreenDistiller.DistilledNode? = null,
        val abortReason: String? = null,
    )

    fun resolveClickTarget(
        step: ActionRecipeStep,
        liveNodes: List<ScreenDistiller.DistilledNode>,
        slotValues: Map<String, String>,
        userQueryHint: String? = null,
    ): ResolveResult {
        val target = ActionNodeSelectorFactory.toDistilledTarget(step.selector)
        val ambiguous = isAmbiguousClick(step, target, liveNodes)
        if (!ambiguous) {
            val matched = NodeRematchPolicy.findBestMatch(liveNodes, target)
            return if (matched == null) {
                ResolveResult(abortReason = "node_not_found")
            } else {
                ResolveResult(node = matched)
            }
        }

        val resolvedCtx = resolveRowContext(step.rowContext, slotValues, userQueryHint)
        if (resolvedCtx.isNullOrBlank()) {
            return ResolveResult(abortReason = "ambiguous_list_click_missing_row")
        }
        val byRow = NodeRematchPolicy.findByRowContext(liveNodes, target, resolvedCtx)
        if (byRow != null) {
            return ResolveResult(node = byRow)
        }
        // Also accept a unique live node whose row simply contains the context.
        val rowHits = liveNodes.filter { live ->
            val row = live.row?.trim().orEmpty()
            row.contains(resolvedCtx, ignoreCase = true) &&
                (live.clickable || live.checked != null || ScreenDistiller.isToggleClass(live.cls))
        }
        return when (rowHits.size) {
            1 -> ResolveResult(node = rowHits.single())
            0 -> ResolveResult(abortReason = "ambiguous_list_click_row_mismatch")
            else -> ResolveResult(abortReason = "ambiguous_list_click_row_not_unique")
        }
    }

    fun isAmbiguousClick(
        step: ActionRecipeStep,
        target: ScreenDistiller.DistilledNode,
        liveNodes: List<ScreenDistiller.DistilledNode>,
    ): Boolean {
        if (ActionMemoryMigration.isAmbiguousToggleStep(step)) return true
        if (target.checked != null) return true
        if (ScreenDistiller.isToggleClass(target.cls)) return true
        val matches = NodeRematchPolicy.countLabelMatches(liveNodes, target)
        return matches > 1
    }

    fun resolveRowContext(
        rowContext: String?,
        slotValues: Map<String, String>,
        userQueryHint: String? = null,
    ): String? {
        var raw = rowContext?.trim().orEmpty()
        // Legacy recipes without stored rowContext must abort — do not invent one.
        if (raw.isEmpty()) return null
        for ((name, value) in slotValues) {
            if (value.isBlank()) continue
            raw = raw.replace("{$name}", value, ignoreCase = true)
        }
        // If still contains unresolved {time}, try query hint / slot values.
        if (raw.contains("{time}", ignoreCase = true)) {
            val fromSlot = slotValues["time"]?.trim()?.takeIf { it.isNotEmpty() }
            val fromQuery = TIME_IN_TEXT.find(userQueryHint.orEmpty())?.value
            val replacement = fromSlot ?: fromQuery
            if (replacement != null) {
                raw = raw.replace("{time}", replacement, ignoreCase = true)
            }
        }
        // Prefer the concrete time token inside the context when present.
        return TIME_IN_TEXT.find(raw)?.value ?: raw.takeIf { it.isNotBlank() && !it.contains('{') }
    }

    private val TIME_IN_TEXT = Regex("""\b([01]?\d|2[0-3]):([0-5]\d)\b""")
}
