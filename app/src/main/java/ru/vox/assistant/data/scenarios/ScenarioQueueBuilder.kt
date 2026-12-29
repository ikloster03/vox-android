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
        DISABLED,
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
        selections: Map<DefaultAppCategory, DefaultAppSelection>,
        orderedCategories: List<DefaultAppCategory> = DefaultAppCategoryGroup.orderedCategories,
        isInstalled: (String) -> Boolean,
        isLaunchable: (String) -> Boolean,
        perScenarioTimeoutMs: Long = 90_000L,
        enabledOnly: Boolean = true,
        categoryFilter: String? = null,
        scenarioIdFilter: String? = null,
    ): Result {
        val items = mutableListOf<QueueItem>()
        val skips = mutableListOf<Skip>()
        val categoryOrder = orderedCategories.map { it.id }
        val filtered = scenarios
            .filter { categoryFilter == null || it.categoryId == categoryFilter }
            .filter { scenarioIdFilter == null || it.id == scenarioIdFilter }
            .sortedWith(
                compareBy<Scenario> { categoryOrder.indexOf(it.categoryId).let { i -> if (i < 0) Int.MAX_VALUE else i } }
                    .thenBy { it.id },
            )

        for (scenario in filtered) {
            if (enabledOnly && !scenario.enabled) {
                skips += Skip(
                    scenarioId = scenario.id,
                    categoryId = scenario.categoryId,
                    packageName = null,
                    reason = SkipReason.DISABLED,
                    detail = "disabled",
                )
                continue
            }
            val category = DefaultAppCategory.fromId(scenario.categoryId)
            if (category == null) {
                skips += Skip(
                    scenarioId = scenario.id,
                    categoryId = scenario.categoryId,
                    packageName = null,
                    reason = SkipReason.UNKNOWN_CATEGORY,
                    detail = "unknown_category",
                )
                continue
            }
            val selection = selections[category]
            val pkg = selection?.packageName?.trim().orEmpty()
            if (pkg.isEmpty()) {
                skips += Skip(
                    scenarioId = scenario.id,
                    categoryId = scenario.categoryId,
                    packageName = null,
                    reason = SkipReason.UNASSIGNED,
                    detail = "unassigned",
                )
                continue
            }
            // Vox Tasks/Notes are allowed for their CRUD scenarios.
            val allowVox = VoxBuiltInApps.isVoxPackage(pkg) &&
                (category == DefaultAppCategory.TASKS || category == DefaultAppCategory.NOTES)
            if (!allowVox && !isInstalled(pkg)) {
                skips += Skip(
                    scenarioId = scenario.id,
                    categoryId = scenario.categoryId,
                    packageName = pkg,
                    reason = SkipReason.NOT_INSTALLED,
                    detail = "not_installed",
                )
                continue
            }
            if (!allowVox && !isLaunchable(pkg)) {
                skips += Skip(
                    scenarioId = scenario.id,
                    categoryId = scenario.categoryId,
                    packageName = pkg,
                    reason = SkipReason.NOT_LAUNCHABLE,
                    detail = "not_launchable",
                )
                continue
            }
            if (!allowVox) {
                val blocked = ExplorerActionGuard.canExplorePackage(pkg)
                if (blocked is ExplorerActionGuard.Decision.Block) {
                    skips += Skip(
                        scenarioId = scenario.id,
                        categoryId = scenario.categoryId,
                        packageName = pkg,
                        reason = SkipReason.SENSITIVE,
                        detail = blocked.reason,
                    )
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
