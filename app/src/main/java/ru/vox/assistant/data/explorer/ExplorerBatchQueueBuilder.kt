package ru.vox.assistant.data.explorer

import ru.vox.assistant.data.defaultapps.DefaultAppCategory
import ru.vox.assistant.data.defaultapps.DefaultAppCategoryGroup
import ru.vox.assistant.data.defaultapps.DefaultAppSelection
import ru.vox.assistant.data.defaultapps.VoxBuiltInApps
import ru.vox.assistant.data.selfcheck.SelfCheckDefaultAppsPolicy
import ru.vox.feature.a11y.explorer.ExplorerActionGuard
import ru.vox.feature.a11y.explorer.ExplorerConfig

/**
 * Builds a unique, ordered explore queue from Vox default-app assignments.
 * Pure — no Android I/O; callers supply install/launchable predicates.
 */
object ExplorerBatchQueueBuilder {

    enum class SkipReason {
        VOX_BUILTIN,
        UNASSIGNED,
        NOT_INSTALLED,
        NOT_LAUNCHABLE,
        SENSITIVE,
        DUPLICATE,
    }

    data class QueueItem(
        val packageName: String,
        val appLabel: String,
        val categoryId: String,
    )

    data class Skip(
        val categoryId: String,
        val packageName: String?,
        val reason: SkipReason,
        val detail: String,
    )

    data class Result(
        val items: List<QueueItem>,
        val skips: List<Skip>,
        /** Estimated wall-clock ms = items × per-app timeout. */
        val estimatedDurationMs: Long,
    ) {
        val count: Int get() = items.size
    }

    /**
     * @param selections category → selection (may include soft Vox defaults)
     * @param orderedCategories category order (defaults to settings display order)
     * @param isInstalled true when package is currently installed
     * @param isLaunchable true when package has a MAIN/LAUNCHER activity
     * @param perAppTimeoutMs explorer time budget used for ETA
     */
    fun build(
        selections: Map<DefaultAppCategory, DefaultAppSelection?>,
        orderedCategories: List<DefaultAppCategory> = DefaultAppCategoryGroup.orderedCategories,
        isInstalled: (String) -> Boolean,
        isLaunchable: (String) -> Boolean,
        perAppTimeoutMs: Long = ExplorerConfig().timeoutMs,
    ): Result {
        val items = mutableListOf<QueueItem>()
        val skips = mutableListOf<Skip>()
        val seenPackages = linkedSetOf<String>()

        val assigned = orderedCategories.mapNotNull { category ->
            selections[category]?.packageName?.trim()?.takeIf { it.isNotEmpty() }
                ?.let { category.id to it }
        }
        val installedIds = assigned
            .filter { (_, pkg) -> VoxBuiltInApps.isVoxPackage(pkg) || isInstalled(pkg) }
            .map { it.first }
            .toSet()
        val preflight = SelfCheckDefaultAppsPolicy.evaluate(
            categoryIds = orderedCategories.map { it.id },
            resolvedInstalled = installedIds,
            storedUninstalled = assigned.map { it.first }.filter { it !in installedIds }.toSet(),
        )

        for (category in orderedCategories) {
            val selection = selections[category]
            val pkg = selection?.packageName?.trim().orEmpty()
            if (category.id in preflight.missing) {
                skips += Skip(
                    categoryId = category.id,
                    packageName = null,
                    reason = SkipReason.UNASSIGNED,
                    detail = "unassigned",
                )
                continue
            }
            if (VoxBuiltInApps.isVoxPackage(pkg)) {
                skips += Skip(
                    categoryId = category.id,
                    packageName = pkg,
                    reason = SkipReason.VOX_BUILTIN,
                    detail = "vox_builtin",
                )
                continue
            }
            val pkgKey = pkg.lowercase()
            if (pkgKey in seenPackages) {
                skips += Skip(
                    categoryId = category.id,
                    packageName = pkg,
                    reason = SkipReason.DUPLICATE,
                    detail = "duplicate",
                )
                continue
            }
            if (category.id in preflight.uninstalled) {
                skips += Skip(
                    categoryId = category.id,
                    packageName = pkg,
                    reason = SkipReason.NOT_INSTALLED,
                    detail = "not_installed",
                )
                continue
            }
            if (!isLaunchable(pkg)) {
                skips += Skip(
                    categoryId = category.id,
                    packageName = pkg,
                    reason = SkipReason.NOT_LAUNCHABLE,
                    detail = "not_launchable",
                )
                continue
            }
            val blocked = ExplorerActionGuard.canExplorePackage(pkg)
            if (blocked is ExplorerActionGuard.Decision.Block) {
                skips += Skip(
                    categoryId = category.id,
                    packageName = pkg,
                    reason = SkipReason.SENSITIVE,
                    detail = blocked.reason,
                )
                continue
            }
            seenPackages += pkgKey
            items += QueueItem(
                packageName = pkg,
                appLabel = selection?.appLabel?.trim().orEmpty().ifBlank { pkg },
                categoryId = category.id,
            )
        }

        val eta = items.size.toLong() * perAppTimeoutMs.coerceAtLeast(0L)
        return Result(
            items = items,
            skips = skips,
            estimatedDurationMs = eta,
        )
    }

    fun formatEta(ms: Long, localeIsRu: Boolean): String {
        val totalSec = (ms / 1000L).coerceAtLeast(0L)
        val minutes = totalSec / 60L
        val seconds = totalSec % 60L
        return when {
            minutes <= 0L && seconds <= 0L -> if (localeIsRu) "менее минуты" else "under a minute"
            minutes <= 0L -> if (localeIsRu) "около $seconds с" else "about ${seconds}s"
            seconds == 0L -> if (localeIsRu) "около $minutes мин" else "about ${minutes} min"
            else -> if (localeIsRu) {
                "около $minutes мин $seconds с"
            } else {
                "about ${minutes} min ${seconds}s"
            }
        }
    }
}
