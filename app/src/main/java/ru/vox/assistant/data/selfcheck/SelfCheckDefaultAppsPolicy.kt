package ru.vox.assistant.data.selfcheck

import ru.vox.core.debug.SelfCheckStatus

/**
 * Pure Default-apps evaluation for Self-Check preflight and suite step.
 * Notes use category ids (slugs) only — never app labels or user content.
 */
object SelfCheckDefaultAppsPolicy {

    data class CategoryGap(
        val missing: List<String>,
        val uninstalled: List<String>,
    ) {
        val hasGaps: Boolean get() = missing.isNotEmpty() || uninstalled.isNotEmpty()
    }

    data class Evaluation(
        val total: Int,
        val assigned: Int,
        val missing: List<String>,
        val uninstalled: List<String>,
        val status: SelfCheckStatus,
        val note: String,
        val showPreflight: Boolean,
    )

    /**
     * @param categoryIds ordered category id slugs (e.g. DefaultAppCategory.id)
     * @param resolvedInstalled category ids that resolve to an installed / Vox built-in package
     * @param storedUninstalled category ids with a stored package that is not installed
     */
    fun evaluate(
        categoryIds: List<String>,
        resolvedInstalled: Set<String>,
        storedUninstalled: Set<String>,
    ): Evaluation {
        val total = categoryIds.size
        val missing = categoryIds.filter { id ->
            id !in resolvedInstalled && id !in storedUninstalled
        }
        val uninstalled = categoryIds.filter { it in storedUninstalled }
        val assigned = total - missing.size - uninstalled.size
        val gaps = CategoryGap(missing = missing, uninstalled = uninstalled)
        val status = if (!gaps.hasGaps) SelfCheckStatus.PASS else SelfCheckStatus.WARN
        val note = buildString {
            append("assigned=").append(assigned).append('/').append(total)
            append(" missing=").append(formatList(missing))
            append(" uninstalled=").append(formatList(uninstalled))
        }
        return Evaluation(
            total = total,
            assigned = assigned.coerceAtLeast(0),
            missing = missing,
            uninstalled = uninstalled,
            status = status,
            note = note,
            showPreflight = gaps.hasGaps,
        )
    }

    fun formatList(ids: List<String>): String =
        if (ids.isEmpty()) "[]" else ids.joinToString(prefix = "[", postfix = "]", separator = ",")

    fun preflightSlugSummary(missing: List<String>, uninstalled: List<String>): String {
        val combined = (missing + uninstalled).distinct()
        return if (combined.isEmpty()) "" else combined.joinToString(", ")
    }
}
