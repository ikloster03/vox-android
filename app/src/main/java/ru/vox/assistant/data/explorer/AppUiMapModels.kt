package ru.vox.assistant.data.explorer

import kotlinx.serialization.Serializable
import ru.vox.feature.a11y.explorer.AppUiMapDraft
import ru.vox.feature.a11y.explorer.AppUiMapPromptBuilder
import ru.vox.feature.a11y.explorer.ExplorationStatus
import ru.vox.feature.a11y.explorer.ExploredScreen
import ru.vox.feature.a11y.explorer.ExplorerElement
import ru.vox.feature.a11y.explorer.ExplorerTransition

@Serializable
data class PersistedExplorerElement(
    val label: String,
    val text: String? = null,
    val contentDescription: String? = null,
    val viewIdResourceName: String? = null,
    val roleOrType: String? = null,
    val clickable: Boolean = true,
)

@Serializable
data class PersistedExplorerTransition(
    val elementLabel: String,
    val targetScreenId: String,
)

@Serializable
data class PersistedExploredScreen(
    val id: String,
    val signature: String,
    val title: String = "",
    val activityHint: String = "",
    val elements: List<PersistedExplorerElement> = emptyList(),
    val transitions: List<PersistedExplorerTransition> = emptyList(),
)

@Serializable
data class AppUiMap(
    val packageName: String,
    val appLabel: String,
    val appVersionCode: Long,
    val appVersionName: String = "",
    val exploredAtMs: Long,
    val status: String = ExplorationStatus.COMPLETED.name,
    val screens: List<PersistedExploredScreen> = emptyList(),
    val promptSummary: String = "",
    val externalExits: List<String> = emptyList(),
    val stepsTaken: Int = 0,
    val detail: String? = null,
    val settleAvgMs: Long = 0L,
    val recoveries: Int = 0,
) {
    fun explorationStatus(): ExplorationStatus = when (status) {
        "PARTIAL" -> ExplorationStatus.BUDGET_REACHED
        else -> runCatching { ExplorationStatus.valueOf(status) }
            .getOrDefault(ExplorationStatus.FAILED)
    }

    fun isOutdated(currentVersionCode: Long?): Boolean {
        if (currentVersionCode == null || currentVersionCode <= 0L) return false
        return currentVersionCode != appVersionCode
    }

    fun isInjectable(currentVersionCode: Long?): Boolean {
        if (promptSummary.isBlank()) return false
        val st = explorationStatus()
        if (st == ExplorationStatus.FAILED || st == ExplorationStatus.NOTHING_TO_EXPLORE) {
            return false
        }
        if (currentVersionCode == null || currentVersionCode <= 0L) return false
        return currentVersionCode == appVersionCode
    }

    companion object {
        fun fromDraft(draft: AppUiMapDraft): AppUiMap = AppUiMap(
            packageName = draft.packageName,
            appLabel = draft.appLabel,
            appVersionCode = draft.appVersionCode,
            appVersionName = draft.appVersionName,
            exploredAtMs = draft.exploredAtMs,
            status = draft.status.name,
            screens = draft.screens.map { it.toPersisted() },
            promptSummary = draft.promptSummary.ifBlank {
                AppUiMapPromptBuilder.build(draft.appLabel, draft.packageName, draft.screens)
            },
            externalExits = draft.externalExits,
            stepsTaken = draft.stepsTaken,
            detail = draft.cancelReason,
            settleAvgMs = draft.settleAvgMs,
            recoveries = draft.recoveries,
        )
    }
}

@Serializable
data class AppUiMapFile(
    val maps: List<AppUiMap> = emptyList(),
)

private fun ExploredScreen.toPersisted(): PersistedExploredScreen = PersistedExploredScreen(
    id = id,
    signature = signature,
    title = title,
    activityHint = activityHint,
    elements = elements.map {
        PersistedExplorerElement(
            label = it.label,
            text = it.text,
            contentDescription = it.contentDescription,
            viewIdResourceName = it.viewIdResourceName,
            roleOrType = it.roleOrType,
            clickable = it.clickable,
        )
    },
    transitions = transitions.map {
        PersistedExplorerTransition(
            elementLabel = it.elementLabel,
            targetScreenId = it.targetScreenId,
        )
    },
)

fun PersistedExploredScreen.toDomain(): ExploredScreen = ExploredScreen(
    id = id,
    signature = signature,
    title = title,
    activityHint = activityHint,
    elements = elements.map {
        ExplorerElement(
            label = it.label,
            text = it.text,
            contentDescription = it.contentDescription,
            viewIdResourceName = it.viewIdResourceName,
            roleOrType = it.roleOrType,
            clickable = it.clickable,
        )
    },
    transitions = transitions.map {
        ExplorerTransition(
            elementLabel = it.elementLabel,
            targetScreenId = it.targetScreenId,
        )
    },
)
