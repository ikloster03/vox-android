package ru.vox.feature.a11y.explorer

/**
 * JVM-pure models for App Explorer Mode (engine + tests). Persistence DTOs live in `:app`.
 */
enum class ExplorationStatus {
    COMPLETED,
    BUDGET_REACHED,
    LOST_APP,
    NOTHING_TO_EXPLORE,
    FAILED,

    /** Legacy maps from before honest statuses; treated as BUDGET_REACHED when loading. */
    @Deprecated("Use BUDGET_REACHED / LOST_APP / NOTHING_TO_EXPLORE")
    PARTIAL,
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
    /** Recovery Back / relaunch actions — not counted against [stepsTaken] budget. */
    val recoverySteps: Int = 0,
    val cancelReason: String? = null,
    val settleAvgMs: Long = 0L,
    val recoveries: Int = 0,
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
    /** Accessibility live region — content updates without structural navigation. */
    val isLiveRegion: Boolean = false,
    /** Node exposes a range value (progress bar / slider). */
    val isProgress: Boolean = false,
    val left: Int? = null,
    val top: Int? = null,
    val right: Int? = null,
    val bottom: Int? = null,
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
        left = left,
        top = top,
        right = right,
        bottom = bottom,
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
    /** Approximate status-bar bottom Y in screen px (0 = unknown / ignore). */
    val statusBarBottomPx: Int = 0,
    /** Approximate navigation-bar top Y in screen px (Int.MAX_VALUE = unknown / ignore). */
    val navBarTopPx: Int = Int.MAX_VALUE,
)

/**
 * Injectable I/O boundary so [AppExplorerEngine] unit tests stay JVM-pure.
 */
interface ExplorerTreeDriver {
    fun currentSnapshot(): ExplorerScreenSnapshot
    fun click(nodeId: Int): Boolean
    fun pressBack(): Boolean
    fun settle()

    /** Bring [packageName] to the foreground (recovery / launch). */
    fun openApp(packageName: String): Boolean = false

    /** Called after a tap has settled, with the engine's progress verdict. */
    fun onTapSettled(outcome: ExplorerTapOutcome) = Unit
}

/**
 * Result of one settled explorer tap.
 * [progressed] is true only for a new structural screen or a new recipe.
 */
data class ExplorerTapOutcome(
    val sourceSignature: String,
    val actionKey: String,
    val progressed: Boolean,
)

data class ExplorerProgress(
    val stepsTaken: Int,
    val screensFound: Int,
    val currentTitle: String,
    val message: String,
    val highlightLeft: Int? = null,
    val highlightTop: Int? = null,
    val highlightRight: Int? = null,
    val highlightBottom: Int? = null,
)

data class ExplorerConfig(
    val maxSteps: Int = 30,
    val timeoutMs: Long = 60_000L,
    val maxScreens: Int = 20,
    val maxElementsPerScreen: Int = 24,
    /** Max wait after launch / re-open for [targetPackage] to own the foreground. */
    val foregroundWaitMs: Long = 3_500L,
    val foregroundPollMs: Long = 150L,
    /** Failed recoveries (still outside target after Back+openApp) before LOST_APP. */
    val maxRecoveryAttempts: Int = 3,
    /** Back presses while trying to return to target before relaunch. */
    val maxBackRecovery: Int = 3,
    /** First stable snapshot wait after launch. */
    val firstSnapshotTimeoutMs: Long = 5_000L,
    val firstSnapshotQuietMs: Long = 600L,
    /** Post-action settle bounds. */
    val settleMinMs: Long = 300L,
    val settleMaxMs: Long = 2_500L,
    val settleQuietMs: Long = 400L,
    val settlePollMs: Long = 50L,
    /**
     * When true (unit tests), settle/first-snapshot sleeps advance via [ExplorerConfig]
     * explore clock helpers instead of wall-clock Thread.sleep.
     */
    val useExploreClockForWaits: Boolean = false,
) {
    companion object {
        val STEP_BUDGET_CHOICES: List<Int> = listOf(30, 60, 100)

        fun sanitizeMaxSteps(raw: Int): Int =
            STEP_BUDGET_CHOICES.minByOrNull { kotlin.math.abs(it - raw) } ?: 30
    }
}
