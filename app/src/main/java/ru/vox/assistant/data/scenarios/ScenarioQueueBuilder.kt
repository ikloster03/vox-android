package ru.vox.assistant.data.scenarios

import ru.vox.assistant.data.defaultapps.DefaultAppCategory
import ru.vox.assistant.data.defaultapps.DefaultAppCategoryGroup
import ru.vox.assistant.data.defaultapps.DefaultAppSelection
import ru.vox.assistant.data.defaultapps.VoxBuiltInApps
import ru.vox.feature.a11y.explorer.ExplorerActionGuard

/**
 * Builds an ordered scenario run queue from enabled scenarios + default-app assignments.
 */
object ScenarioQueueBuilder {

    enum class SkipReason {
        UNASSIGNED,
        NOT_INSTALLED,
        NOT_LAUNCHABLE,
        SENSITIVE,
        UNKNOWN_CATEGORY,
    }

    data class QueueItem(
        val scenario: Scenario,
        val packageName: String,
        val appLabel: String,
        val categoryId: String,
    )

    data class Skip(
        val scenarioId: String,
        val categoryId: String,
        val packageName: String?,
        val reason: SkipReason,
        val detail: String,
    )

    data class Result(
        val items: List<QueueItem>,
        val skips: List<Skip>,
        val estimatedDurationMs: Long,
    )

    fun build(
        scenarios: List<Scenario>,
        selections: Map<DefaultAppCategory, DefaultAppSelection?>,
        orderedCategories: List<DefaultAppCategory> = DefaultAppCategoryGroup.orderedCategories,
        isInstalled: (String) -> Boolean,
        isLaunchable: (String) -> Boolean,
        perScenarioTimeoutMs: Long = 45_000L,
        categoryFilter: String? = null,
        scenarioIdFilter: String? = null,
    ): Result {
        val items = mutableListOf<QueueItem>()
        val skips = mutableListOf<Skip>()
        val categoryOrder = orderedCategories.map { it.id }
        val byId = scenarios.associateBy { it.id }
        val selected = scenarios.filter { s ->
            when {
                scenarioIdFilter != null -> s.id == scenarioIdFilter
                else -> s.enabled && (categoryFilter == null || s.categoryId == categoryFilter)
            }
        }
        // A dependent step needs its own run-created artifact, so pull in its creator.
        val wanted = linkedSetOf<String>()
        for (s in selected) {
            s.definition.requiresScenarioId?.takeIf { it in byId }?.let { wanted += it }
            wanted += s.id
        }
        val filtered = scenarios
            .filter { it.id in wanted }
            .sortedBy { s ->
                categoryOrder.indexOf(s.categoryId).let { if (it < 0) Int.MAX_VALUE else it }
            }

        for (scenario in filtered) {
            fun skip(pkg: String?, reason: SkipReason, detail: String) {
                skips += Skip(scenario.id, scenario.categoryId, pkg, reason, detail)
            }
            val category = DefaultAppCategory.fromId(scenario.categoryId)
            if (category == null) {
                skip(null, SkipReason.UNKNOWN_CATEGORY, "unknown_category")
                continue
            }
            val selection = selections[category]
            val pkg = selection?.packageName?.trim().orEmpty()
            if (pkg.isEmpty()) {
                skip(null, SkipReason.UNASSIGNED, "unassigned")
                continue
            }
            val isVox = VoxBuiltInApps.isVoxPackage(pkg)
            if (!isVox) {
                if (!isInstalled(pkg)) {
                    skip(pkg, SkipReason.NOT_INSTALLED, "not_installed")
                    continue
                }
                if (!isLaunchable(pkg)) {
                    skip(pkg, SkipReason.NOT_LAUNCHABLE, "not_launchable")
                    continue
                }
                val blocked = ExplorerActionGuard.canExplorePackage(pkg)
                if (blocked is ExplorerActionGuard.Decision.Block) {
                    skip(pkg, SkipReason.SENSITIVE, blocked.reason)
                    continue
                }
            }
            items += QueueItem(
                scenario = scenario,
                packageName = pkg,
                appLabel = selection?.appLabel?.trim().orEmpty().ifEmpty { pkg },
                categoryId = scenario.categoryId,
            )
        }

        return Result(
            items = items,
            skips = skips,
            estimatedDurationMs = items.size * perScenarioTimeoutMs,
        )
    }
}
