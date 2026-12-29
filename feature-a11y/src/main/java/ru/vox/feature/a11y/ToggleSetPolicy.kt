package ru.vox.feature.a11y

import ru.vox.core.data.goal.GoalTimestampVerifier
import kotlin.math.abs

/**
 * Pure idempotent toggle / ensure_checked policy: click only when the live
 * checked state differs from [desired], then verify after settle.
 */
object ToggleSetPolicy {

    data class Decision(
        val shouldClick: Boolean,
        val before: Boolean?,
        val desired: Boolean,
        val reason: String,
    )

    data class Result(
        val before: Boolean?,
        val after: Boolean?,
        val desired: Boolean,
        val clicked: Boolean,
        val verified: Boolean,
        val message: String,
        val blocked: Boolean = false,
    )

    data class Resolution(
        val node: ScreenDistiller.DistilledNode?,
        val error: String? = null,
    )

    /**
     * Resolve checked from distilled node: prefer explicit [ScreenDistiller.DistilledNode.checked],
     * else infer from the control's own On/Off labels.
     */
    fun resolveChecked(node: ScreenDistiller.DistilledNode?): Boolean? {
        if (node == null) return null
        node.checked?.let { return it }
        if (!ScreenDistiller.isToggleClass(node.cls)) return null
        return inferCheckedFromLabels(listOfNotNull(node.text, node.desc))
    }

    fun inferCheckedFromLabels(labels: List<String?>): Boolean? {
        for (raw in labels) {
            val h = normalize(raw) ?: continue
            for (part in h.split('·', ',', '|')) {
                val p = part.trim().trimEnd('.', '!')
                if (p in OFF_LABELS || p.startsWith("выключен") || p.startsWith("отключен")) {
                    return false
                }
                if (p in ON_LABELS || p.startsWith("включен")) return true
            }
        }
        return null
    }

    fun decide(before: Boolean?, desired: Boolean): Decision = when (before) {
        null -> Decision(false, null, desired, "checked_unknown")
        desired -> Decision(false, before, desired, "already_desired")
        else -> Decision(true, before, desired, "needs_flip")
    }

    fun verify(
        before: Boolean?,
        after: Boolean?,
        desired: Boolean,
        clicked: Boolean,
        localeRu: Boolean = true,
        blocked: Boolean = false,
    ): Result {
        val verified = after != null && after == desired
        val message = if (localeRu) {
            when {
                verified && !clicked -> if (desired) "Уже включено" else "Уже выключено"
                verified -> if (desired) "Включено" else "Выключено"
                after == null -> "Не удалось проверить состояние переключателя"
                else -> "Состояние не совпало: нужно ${if (desired) "вкл" else "выкл"}, " +
                    "сейчас ${if (after) "вкл" else "выкл"}"
            }
        } else {
            when {
                verified && !clicked -> if (desired) "Already on" else "Already off"
                verified -> if (desired) "Turned on" else "Turned off"
                after == null -> "Could not verify the switch state"
                else -> "Switch state mismatch: wanted ${if (desired) "on" else "off"}, " +
                    "now ${if (after) "on" else "off"}"
            }
        }
        return Result(before, after, desired, clicked, verified, message, blocked)
    }

    fun isToggleAction(action: String?): Boolean {
        val a = action?.trim()?.lowercase().orEmpty()
        return a == "set_toggle" || a == "ensure_checked" || a == "ensure_toggle"
    }

    fun isToggleLike(node: ScreenDistiller.DistilledNode?): Boolean {
        if (node == null) return false
        if (ScreenDistiller.isToggleClass(node.cls)) return true
        if (node.checked == null) return false
        val cls = node.cls?.lowercase().orEmpty()
        if (cls.contains("radio") || cls.contains("tab") || cls.contains("chip")) return false
        if (ClickOcclusionPolicy.isNavigationTab(node)) return false
        return true
    }

    fun timeOf(node: ScreenDistiller.DistilledNode?): String? {
        if (node == null) return null
        return extractTime(node.row) ?: extractTime(node.text) ?: extractTime(node.desc)
    }

    fun rowIdentity(node: ScreenDistiller.DistilledNode?): String? {
        if (node == null) return null
        val time = timeOf(node)
        val row = normalize(node.row)
        if (time != null) {
            val stable = row.orEmpty().split(',')
                .map { it.trim() }
                .filter { it.isNotEmpty() && extractTime(it) == null && !isVolatileRowPart(it) }
                .joinToString(",")
            return "time:$time|$stable"
        }
        if (row != null) return "row:$row"
        val label = normalize(node.desc) ?: normalize(node.text)
        val viewId = node.viewId?.trim().orEmpty()
        if (viewId.isNotEmpty() || label != null) return "ctl:$viewId|${label.orEmpty()}"
        val bounds = listOfNotNull(node.left, node.top, node.right, node.bottom)
        if (bounds.size == 4) return "bounds:${bounds.joinToString(",")}"
        return null
    }

    fun extractTime(raw: String?): String? = GoalTimestampVerifier.extractClockTime(raw)

    fun normalizeTime(raw: String): String? = extractTime(raw)

    fun togglesForTime(
        nodes: List<ScreenDistiller.DistilledNode>,
        timeHhMm: String,
        subtitleHint: String? = null,
    ): List<ScreenDistiller.DistilledNode> {
        val needle = normalizeTime(timeHhMm) ?: return emptyList()
        val subtitle = normalize(subtitleHint)
        val toggles = nodes.filter { isToggleLike(it) && !ClickOcclusionPolicy.isNavigationTab(it) }
        val direct = toggles.filter { timeOf(it) == needle }
        val matching = direct.ifEmpty {
            nodes.filter { !isToggleLike(it) && extractTime(it.text) == needle }
                .mapNotNull { switchInSameRow(it, nodes) }
                .distinctBy { it.id }
        }
        if (subtitle == null) return matching
        return matching.filter { node ->
            val hay = normalize(listOfNotNull(node.row, node.text, node.desc).joinToString(" "))
            hay?.contains(subtitle) == true
        }
    }

    fun findToggleForTime(
        nodes: List<ScreenDistiller.DistilledNode>,
        timeHhMm: String,
        subtitleHint: String? = null,
    ): ScreenDistiller.DistilledNode? = togglesForTime(nodes, timeHhMm, subtitleHint).firstOrNull()

    /** The switch that belongs to the same list row as [anchor]. */
    fun switchInSameRow(
        anchor: ScreenDistiller.DistilledNode,
        nodes: List<ScreenDistiller.DistilledNode>,
    ): ScreenDistiller.DistilledNode? {
        if (isToggleLike(anchor)) return anchor
        val top = anchor.top ?: return null
        val bottom = anchor.bottom ?: return null
        if (bottom <= top) return null
        val mid = (top + bottom) / 2
        val time = timeOf(anchor)
        val candidates = nodes.filter { peer ->
            if (peer.id == anchor.id || !isToggleLike(peer)) return@filter false
            if (ClickOcclusionPolicy.isNavigationTab(peer)) return@filter false
            val pt = peer.top ?: return@filter false
            val pb = peer.bottom ?: return@filter false
            if (pb <= pt) return@filter false
            val pm = (pt + pb) / 2
            val overlaps = pt < bottom && pb > top
            val near = abs(pm - mid) <= maxOf(bottom - top, pb - pt)
            (overlaps || near) && (time == null || timeOf(peer) == null || timeOf(peer) == time)
        }
        return candidates.minByOrNull { peer ->
            abs(((peer.top ?: 0) + (peer.bottom ?: 0)) / 2 - mid)
        }
    }

    /**
     * Resolve the switch for a set_toggle call. A row time wins over a stale id;
     * a row card or time label maps to the switch in that same row.
     */
    fun resolveTarget(
        nodes: List<ScreenDistiller.DistilledNode>,
        nodeId: Int?,
        selector: UiNodeSelector?,
        rowTime: String?,
        rowSubtitle: String?,
    ): Resolution {
        val byId = nodeId?.let { id -> nodes.firstOrNull { it.id == id } }
        val time = rowTime?.let { normalizeTime(it) }
        if (time != null) {
            if (byId != null) {
                val sw = switchInSameRow(byId, nodes)
                if (sw != null && (timeOf(sw) ?: timeOf(byId)) == time &&
                    (rowSubtitle.isNullOrBlank() || sw in togglesForTime(nodes, time, rowSubtitle))
                ) {
                    return Resolution(sw)
                }
            }
            val hits = togglesForTime(nodes, time, rowSubtitle)
            return when (hits.size) {
                0 -> Resolution(null, "set_toggle: switch for $time not found — scroll or read_screen")
                1 -> Resolution(hits.single())
                else -> Resolution(
                    null,
                    "set_toggle: several rows at $time — pass row_subtitle or the switch node id",
                )
            }
        }
        if (nodeId != null) {
            if (byId == null) return Resolution(null, "node $nodeId not found — call read_screen again")
            if (ClickOcclusionPolicy.isNavigationTab(byId)) {
                return Resolution(null, "set_toggle: target is a navigation tab, not a switch")
            }
            val sw = switchInSameRow(byId, nodes)
                ?: return Resolution(null, "set_toggle: no switch in that row — call read_screen again")
            return Resolution(sw)
        }
        if (selector != null) {
            val hits = UiNodeSelectorMatcher.findAll(nodes, selector)
                .filterNot { ClickOcclusionPolicy.isNavigationTab(it) }
                .mapNotNull { switchInSameRow(it, nodes) }
                .distinctBy { it.id }
            return when {
                hits.isEmpty() -> Resolution(null, "set_toggle target not found — call read_screen again")
                hits.size == 1 -> Resolution(hits.single())
                selector.index > 0 && selector.index < hits.size -> Resolution(hits[selector.index])
                else -> Resolution(null, "set_toggle: selector is ambiguous — pass row_time or node")
            }
        }
        return Resolution(null, "set_toggle requires node, row_time, or selector")
    }

    /** Find the same switch in a later snapshot without trusting shifted ids. */
    fun rematch(
        original: ScreenDistiller.DistilledNode,
        nodes: List<ScreenDistiller.DistilledNode>,
    ): ScreenDistiller.DistilledNode? {
        val key = rowIdentity(original)
        val toggles = nodes.filter { isToggleLike(it) }
        val same = toggles.filter { key != null && rowIdentity(it) == key }
        val pool = same.ifEmpty {
            val time = timeOf(original)
            if (time != null) togglesForTime(nodes, time).takeIf { it.size == 1 }.orEmpty()
            else emptyList()
        }
        val top = original.top ?: 0
        return pool.minByOrNull { abs((it.top ?: 0) - top) }
    }

    /**
     * Runs one idempotent toggle. [read] returns a fresh snapshot; [click] performs
     * the single flip; [settle] waits for the UI.
     */
    suspend fun execute(
        target: ScreenDistiller.DistilledNode,
        desired: Boolean,
        guard: ToggleFlapGuard,
        read: suspend () -> List<ScreenDistiller.DistilledNode>,
        click: suspend (ScreenDistiller.DistilledNode) -> Boolean,
        settle: suspend () -> Unit,
        localeRu: Boolean = true,
        allowRecoveryFlip: Boolean = false,
        log: (String) -> Unit = {},
    ): Result {
        val before = resolveChecked(target)
        val decision = decide(before, desired)
        if (!decision.shouldClick) {
            return verify(before, before, desired, clicked = false, localeRu = localeRu)
        }
        val key = rowIdentity(target).orEmpty()
        if (!guard.tryRecordFlip(key)) {
            if (!allowRecoveryFlip) {
                log("${ToggleFlapGuard.BLOCKED_LOG} key=$key")
                val after = resolveChecked(rematch(target, read()))
                return verify(before, after, desired, clicked = false, localeRu = localeRu, blocked = true)
            }
            log("toggle recovery flip key=$key")
        }
        val clicked = click(target)
        if (clicked) settle()
        val after = resolveChecked(rematch(target, read()))
        val result = verify(before, after, desired, clicked = clicked, localeRu = localeRu)
        log("set_toggle key=$key before=$before after=$after desired=$desired verified=${result.verified}")
        return result
    }

    private fun isVolatileRowPart(part: String): Boolean =
        part.startsWith("через ") || part.contains("через ") || part.startsWith("in ") ||
            part.contains("alarm in") || inferCheckedFromLabels(listOf(part)) != null

    private fun normalize(raw: String?): String? {
        val t = raw?.trim()?.lowercase()?.replace('ё', 'е').orEmpty()
        return t.ifBlank { null }
    }

    private val ON_LABELS = setOf("вкл", "on", "enabled", "checked", "включено")
    private val OFF_LABELS = setOf("выкл", "откл", "off", "disabled", "unchecked", "выключено", "отключено")
}
