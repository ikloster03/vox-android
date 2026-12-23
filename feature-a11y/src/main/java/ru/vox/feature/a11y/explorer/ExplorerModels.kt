package ru.vox.feature.a11y.explorer

/**
 * JVM-pure models for App Explorer Mode (engine + tests). Persistence DTOs live in `:app`.
 */
enum class ExplorationStatus {
    COMPLETED,
    PARTIAL,
    FAILED,
}

data class ExplorerElement(
    val label: String,
    val text: String? = null,
    val contentDescription: String? = null,
    val viewIdResourceName: String? = null,
    val roleOrType: String? = null,
    val clickable: Boolean = true,
)

data class ExplorerTransition(
    val elementLabel: String,
    val targetScreenId: String,
)

data class ExploredScreen(
    val id: String,
    val signature: String,
    val title: String = "",
    val activityHint: String = "",
    val elements: List<ExplorerElement> = emptyList(),
    val transitions: List<ExplorerTransition> = emptyList(),
)

data class AppUiMapDraft(
    val packageName: String,
    val appLabel: String,
    val appVersionCode: Long,
    val appVersionName: String,
    val exploredAtMs: Long,
    val status: ExplorationStatus,
    val screens: List<ExploredScreen>,
    val promptSummary: String,
    val externalExits: List<String> = emptyList(),
    val stepsTaken: Int = 0,
    val cancelReason: String? = null,
)

data class ExplorerNode(
    val id: Int,
    val text: String? = null,
    val contentDescription: String? = null,
    val viewIdResourceName: String? = null,
    val className: String? = null,
    val packageName: String? = null,
    val isClickable: Boolean = false,
    val isEditable: Boolean = false,
    val isCheckable: Boolean = false,
    val isPassword: Boolean = false,
    val isScrollable: Boolean = false,
) {
    fun toProbe(): ExplorerActionGuard.ElementProbe = ExplorerActionGuard.ElementProbe(
        text = text,
        contentDescription = contentDescription,
        viewIdResourceName = viewIdResourceName,
        className = className,
        packageName = packageName,
        isClickable = isClickable,
        isEditable = isEditable,
        isCheckable = isCheckable,
        isPassword = isPassword,
        isScrollable = isScrollable,
    )

    fun displayLabel(): String {
        val raw = text?.takeIf { it.isNotBlank() }
            ?: contentDescription?.takeIf { it.isNotBlank() }
            ?: viewIdResourceName?.substringAfterLast('/')?.takeIf { it.isNotBlank() }
            ?: className?.substringAfterLast('.')
            ?: "node-$id"
        return raw.trim().take(80)
    }
}

data class ExplorerScreenSnapshot(
    val packageName: String?,
    val title: String = "",
    val activityHint: String = "",
    val nodes: List<ExplorerNode>,
)

/**
 * Injectable I/O boundary so [AppExplorerEngine] unit tests stay JVM-pure.
 */
interface ExplorerTreeDriver {
    fun currentSnapshot(): ExplorerScreenSnapshot
    fun click(nodeId: Int): Boolean
    fun pressBack(): Boolean
    fun settle()
}

data class ExplorerProgress(
    val stepsTaken: Int,
    val screensFound: Int,
    val currentTitle: String,
    val message: String,
)

data class ExplorerConfig(
    val maxSteps: Int = 30,
    val timeoutMs: Long = 60_000L,
    val maxScreens: Int = 20,
    val maxElementsPerScreen: Int = 24,
)
