package ru.vox.assistant.data.scenarios.profile

import kotlin.math.abs
import ru.vox.assistant.data.scenarios.ScenarioScreenVerifiers as V
import ru.vox.assistant.data.scenarios.ScenarioScreenVerifiers.AlarmCard
import ru.vox.assistant.data.scenarios.ScenarioScreenVerifiers.ClockTab
import ru.vox.assistant.data.scenarios.ScenarioScreenVerifiers.RunState
import ru.vox.core.debug.VoxDebugLog
import ru.vox.feature.a11y.ClickOcclusionPolicy
import ru.vox.feature.a11y.ScreenDistiller.DistilledNode
import ru.vox.feature.a11y.ToggleSetPolicy

/**
 * OEM-specific Clock behaviour. Shared safety checks live in [BaseClockStrategy]
 * and cannot be relaxed by a strategy.
 */
interface ClockOemStrategy {
    val tier: ScenarioStrategyTier

    /** Delete alarms through long-press selection mode. */
    val selectionModeDelete: Boolean

    /** Create alarms and start timers through the app UI before trying intents. */
    val preferUi: Boolean

    fun alarmCards(nodes: List<DistilledNode>, label: String, time: String?): List<AlarmCard>

    fun inSelectionMode(nodes: List<DistilledNode>): Boolean

    /** True only when exactly one item is selected and that item is the artifact. */
    fun selectionIsArtifact(nodes: List<DistilledNode>, isArtifact: (DistilledNode) -> Boolean): Boolean

    fun cancelSelection(nodes: List<DistilledNode>): DistilledNode?

    fun selectionDelete(nodes: List<DistilledNode>): DistilledNode?

    fun startControl(nodes: List<DistilledNode>): DistilledNode?

    fun stopwatchStart(nodes: List<DistilledNode>): DistilledNode?

    fun pauseControl(nodes: List<DistilledNode>): DistilledNode?

    fun resetControl(nodes: List<DistilledNode>): DistilledNode?

    fun runState(nodes: List<DistilledNode>): RunState

    /** Unlabeled control that may pause a ticking clock. */
    fun unlabeledToggle(nodes: List<DistilledNode>): DistilledNode?

    /** Whether an editor that hides the label may be trusted when its time matches the card. */
    val trustEditorTime: Boolean
}

abstract class BaseClockStrategy(override val tier: ScenarioStrategyTier) : ClockOemStrategy {

    override fun alarmCards(nodes: List<DistilledNode>, label: String, time: String?): List<AlarmCard> =
        V.alarmCards(nodes, label, time)

    override fun inSelectionMode(nodes: List<DistilledNode>): Boolean =
        V.selectionHeaderCount(nodes) != null ||
            (V.deleteControl(nodes) != null && V.selectionBoxes(nodes).isNotEmpty())

    final override fun selectionIsArtifact(
        nodes: List<DistilledNode>,
        isArtifact: (DistilledNode) -> Boolean,
    ): Boolean {
        val header = V.selectionHeaderCount(nodes)
        if (header != null && header != 1) return false
        if (requireHeader && header != 1) return false
        val checked = checkedItems(nodes)
        val item = checked.singleOrNull() ?: return false
        if (isArtifact(item)) return true
        val members = V.cardMembers(nodes.filter { !V.isDeleteControl(it) }, item)
        return members.any { it.id != item.id && isArtifact(it) }
    }

    protected open val requireHeader: Boolean = false

    /** Checked selection items, merging a card and its own checkbox. */
    protected fun checkedItems(nodes: List<DistilledNode>): List<DistilledNode> {
        val raw = nodes.filter { n ->
            val cls = V.norm(n.cls)
            (n.checked == true || (n.checked == null && (n.selected == true || saysSelected(n)))) &&
                !ClickOcclusionPolicy.isNavigationTab(n) &&
                ClockTab.entries.none { V.isClockTabLabel(n, it) } &&
                !cls.contains("switch") && !cls.contains("slidingbutton") &&
                !isSelectAll(n)
        }.sortedByDescending(V::area)
        val out = mutableListOf<DistilledNode>()
        for (n in raw) {
            val merged = out.any { o ->
                V.contains(o, n) || (o.row != null && o.row == n.row) ||
                    (n.checked == null && V.cardMembers(nodes, o).any { it.id == n.id })
            }
            if (!merged) out += n
        }
        return out
    }

    private fun saysSelected(n: DistilledNode): Boolean = V.labels(n).any { l ->
        val state = l.substringAfterLast(" · ", "").trim()
        state in setOf("выбрано", "выбран", "отмечено", "selected", "checked")
    }

    protected fun isSelectAll(n: DistilledNode): Boolean {
        val h = V.hay(n)
        val id = V.viewId(n)
        return h.contains("выбрать все") || h.contains("выделить все") || h.contains("select all") ||
            id.contains("select_all") || id.contains("selectall")
    }

    override fun cancelSelection(nodes: List<DistilledNode>): DistilledNode? {
        val height = nodes.maxOfOrNull { it.bottom ?: 0 } ?: 0
        val hits = nodes.filter { n ->
            !isSelectAll(n) && !V.isDeleteControl(n) && n.checked == null &&
                (height <= 0 || (n.top ?: height) < height / 4) &&
                (V.labels(n).any { V.tabHead(it) in CANCEL } ||
                    V.viewId(n).let { id -> CANCEL_IDS.any { id.contains(it) } })
        }
        return hits.firstOrNull { it.clickable } ?: hits.firstOrNull()
    }

    override fun selectionDelete(nodes: List<DistilledNode>): DistilledNode? {
        val hits = nodes.filter { n ->
            V.isDeleteControl(n) && !n.editable && n.checked == null &&
                V.labels(n).none { it.contains("все") || it.contains("all") }
        }
        return hits.maxByOrNull { (if (it.clickable) 1_000_000 else 0) + (it.top ?: 0) }
    }

    override fun startControl(nodes: List<DistilledNode>): DistilledNode? = V.startControl(nodes)

    override fun stopwatchStart(nodes: List<DistilledNode>): DistilledNode? = startControl(nodes)

    override fun pauseControl(nodes: List<DistilledNode>): DistilledNode? = V.pauseControl(nodes)

    override fun resetControl(nodes: List<DistilledNode>): DistilledNode? = V.resetControl(nodes)

    override fun runState(nodes: List<DistilledNode>): RunState {
        val pause = pauseControl(nodes)
        val start = startControl(nodes)
        val cancel = resetControl(nodes)
        return when {
            pause != null -> RunState.RUNNING
            start != null && cancel != null -> RunState.PAUSED
            cancel != null && !V.hasTimerDurationUi(nodes) -> RunState.UNKNOWN
            V.hasTimerDurationUi(nodes) && pause == null && cancel == null -> RunState.IDLE
            start != null && cancel == null -> RunState.IDLE
            V.isZeroReadout(nodes) && pause == null && cancel == null -> RunState.IDLE
            else -> RunState.UNKNOWN
        }
    }

    override fun unlabeledToggle(nodes: List<DistilledNode>): DistilledNode? =
        V.roundButton(nodes)?.takeIf { V.label(it).isEmpty() }

    companion object {
        private val CANCEL = setOf("✕", "×", "✖", "x", "х", "отмена", "cancel", "закрыть", "close", "назад", "back")
        private val CANCEL_IDS = listOf("cancel", "close", "action_mode_close")

        internal fun candidateLines(nodes: List<DistilledNode>): List<String> =
            nodes.filter { it.clickable || V.norm(it.cls).contains("button") }.take(24).map { n ->
                "id=${n.viewId ?: "-"} cls=${n.cls ?: "-"} " +
                    "size=${V.width(n)}x${V.height(n)} top=${n.top}"
            }

        /** Debug dump of stopwatch control candidates; never logs node text. */
        fun logCandidates(nodes: List<DistilledNode>) {
            logControlDiagnostics(nodes, "stopwatch")
        }

        /** Privacy-safe dump of timer/stopwatch buttons (ids/classes/sizes only). */
        fun logControlDiagnostics(nodes: List<DistilledNode>, surface: String) {
            val lines = candidateLines(nodes)
            VoxDebugLog.w("ClockStrategy", "$surface controls: ${lines.joinToString("; ")}")
        }
    }
}

/** Xiaomi Clock on HyperOS 3. */
class HyperOsClockStrategy(tier: ScenarioStrategyTier) : BaseClockStrategy(tier) {
    override val selectionModeDelete = true
    override val preferUi = true
    override val trustEditorTime = true
    override val requireHeader = true

    override fun startControl(nodes: List<DistilledNode>): DistilledNode? =
        V.startControl(nodes) ?: if (pauseControl(nodes) == null) roundControl(nodes) else null

    override fun stopwatchStart(nodes: List<DistilledNode>): DistilledNode? {
        val byId = nodes.firstOrNull { n ->
            usable(n) && V.viewId(n).let { id -> STOPWATCH_IDS.any { id.contains(it) } } &&
                !isSecondary(n)
        }
        if (byId != null) return byId
        val byDesc = nodes.firstOrNull { n ->
            usable(n) && V.labels(n).any { l -> START_HINTS.any { l.contains(it) } } && !isSecondary(n)
        }
        return byDesc ?: V.startControl(nodes) ?: roundControl(nodes)
    }

    override fun pauseControl(nodes: List<DistilledNode>): DistilledNode? =
        V.pauseControl(nodes) ?: nodes.firstOrNull { n ->
            usable(n) && V.labels(n).any { l -> PAUSE_HINTS.any { V.tabHead(l).startsWith(it) } }
        }

    override fun resetControl(nodes: List<DistilledNode>): DistilledNode? =
        V.resetControl(nodes) ?: nodes.firstOrNull { n ->
            usable(n) && V.labels(n).any { l -> RESET_HINTS.any { V.tabHead(l).startsWith(it) } }
        }

    override fun unlabeledToggle(nodes: List<DistilledNode>): DistilledNode? = roundControl(nodes)

    private fun usable(n: DistilledNode): Boolean =
        n.clickable && !V.isForbidden(n) && !V.isDeleteControl(n) && !ToggleSetPolicy.isToggleLike(n) &&
            !ClickOcclusionPolicy.isNavigationTab(n) && ClockTab.entries.none { V.isClockTabLabel(n, it) }

    private fun isLap(n: DistilledNode): Boolean =
        V.viewId(n).contains("lap") || V.labels(n).any { V.tabHead(it) in LAPS }

    private fun isSecondary(n: DistilledNode): Boolean =
        isLap(n) || V.resetControl(listOf(n)) != null || V.pauseControl(listOf(n)) != null

    /** Largest clickable near-circular control in the lower half. */
    private fun roundControl(nodes: List<DistilledNode>): DistilledNode? {
        val height = nodes.maxOfOrNull { it.bottom ?: 0 } ?: 0
        if (height <= 0) return null
        return nodes.filter { n ->
            val w = V.width(n)
            val h = V.height(n)
            val cls = V.norm(n.cls)
            val id = V.viewId(n)
            usable(n) && !isSecondary(n) && (n.top ?: 0) > height / 2 && w >= 80 && h >= 80 &&
                abs(w - h) <= maxOf(w, h) / 3 &&
                (cls.contains("button") || cls.contains("image") || cls == "view" ||
                    id.contains("btn") || id.contains("button") || id.contains("fab") || id.contains("center"))
        }.maxByOrNull(V::area)
    }

    private companion object {
        val STOPWATCH_IDS = listOf(
            "stopwatch_start", "start_stopwatch", "center_button", "btn_center", "center_btn",
            "stopwatch_button", "stopwatch_btn", "btn_start", "start_button", "fab",
        )
        val START_HINTS = listOf("старт", "запуск", "запустить", "начать", "start", "play")
        val PAUSE_HINTS = listOf("пауза", "приостанов", "pause")
        val RESET_HINTS = listOf(
            "сброс", "сбросить", "обнулить", "reset", "отмена", "отменить", "cancel",
            "стоп", "stop", "останов", "удалить", "delete",
        )
        val LAPS = setOf("круг", "lap", "отсечка")
    }
}

/** AOSP-like Clock heuristics; aborts on ambiguity. */
class GenericClockStrategy(tier: ScenarioStrategyTier = ScenarioStrategyTier.GENERIC) : BaseClockStrategy(tier) {
    override val selectionModeDelete = false
    override val preferUi = false
    override val trustEditorTime = false

    override fun stopwatchStart(nodes: List<DistilledNode>): DistilledNode? {
        val labelled = nodes.filter { n ->
            !V.isForbidden(n) && V.labels(n).any { V.tabHead(it) in START }
        }
        if (labelled.size > 1) return null
        return labelled.singleOrNull() ?: V.startControl(nodes)
    }

    private companion object {
        val START = setOf("старт", "start", "запуск", "запустить", "начать", "play")
    }
}

object ClockStrategyFactory {
    fun create(profile: DeviceRomProfile, packageName: String = DeviceRomProfile.DESKCLOCK): ClockOemStrategy {
        val tier = ScenarioStrategySelector.tierFor(profile, StrategyDomain.CLOCK, packageName)
        return if (ScenarioStrategySelector.usesOemHyperOs(tier)) {
            HyperOsClockStrategy(tier)
        } else {
            GenericClockStrategy(tier)
        }
    }
}
