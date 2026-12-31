package ru.vox.feature.a11y

/**
 * Detects switch targets hidden under a FAB, a navigation bar, or a higher
 * window, and keeps row/switch intents from landing on navigation tabs.
 */
object ClickOcclusionPolicy {

    private val TAB_LABELS = setOf(
        "будильник", "будильники", "alarm", "alarms",
        "мировые часы", "мировое время", "world clock", "world clocks", "clock",
        "секундомер", "stopwatch",
        "таймер", "таймеры", "timer", "timers",
        "режим сна", "bedtime",
    )

    data class Refusal(
        val reason: String,
        val message: String,
    )

    data class Bounds(val left: Int, val top: Int, val right: Int, val bottom: Int) {
        fun contains(x: Int, y: Int): Boolean = x in left until right && y in top until bottom
    }

    /**
     * @param occludingWindows bounds of windows layered above the app window.
     * @param visibleToUser live `isVisibleToUser` of the target when known.
     */
    fun shouldRefuse(
        target: ScreenDistiller.DistilledNode?,
        allNodes: List<ScreenDistiller.DistilledNode>,
        occludingWindows: List<Bounds> = emptyList(),
        visibleToUser: Boolean = true,
    ): Refusal? {
        if (target == null || !ToggleSetPolicy.isToggleLike(target)) return null
        if (!visibleToUser) {
            return Refusal("not_visible", "refused — switch is not visible; scroll or re-read")
        }
        val b = bounds(target) ?: return null
        val cx = (b.left + b.right) / 2
        val cy = (b.top + b.bottom) / 2
        if (occludingWindows.any { it.contains(cx, cy) }) {
            return Refusal("window_occlusion", "refused — switch is covered by another window")
        }
        for (peer in allNodes) {
            if (peer.id == target.id) continue
            val pb = bounds(peer) ?: continue
            if (!pb.contains(cx, cy)) continue
            if (looksLikeFab(peer)) {
                return Refusal("fab_occlusion", "refused — switch is covered by the add button; scroll the row into view")
            }
            if (isNavigationTab(peer)) {
                return Refusal("tab_occlusion", "refused — switch is covered by the navigation bar; scroll the row into view")
            }
            if (isLaterFloatingSibling(target, b, peer, pb)) {
                return Refusal("sibling_occlusion", "refused — switch is covered by another control; scroll the row into view")
            }
        }
        return null
    }

    /**
     * When a selector matches both a navigation tab and a list switch (e.g.
     * «Будильник»), never let the tab stand in for the switch.
     */
    fun selectorCollidesWithTab(
        nodes: List<ScreenDistiller.DistilledNode>,
        selector: UiNodeSelector,
    ): Boolean {
        val hits = UiNodeSelectorMatcher.findAll(nodes, selector)
        return hits.any { isNavigationTab(it) } && hits.any { ToggleSetPolicy.isToggleLike(it) }
    }

    fun isNavigationTab(node: ScreenDistiller.DistilledNode): Boolean {
        if (ScreenDistiller.isToggleClass(node.cls)) return false
        val cls = node.cls?.lowercase().orEmpty()
        val viewId = node.viewId?.lowercase().orEmpty()
        if (cls.contains("tabview") || cls.contains("bottomnavigationitem") ||
            cls.contains("navigationbaritem") || cls.endsWith("tab")
        ) {
            return true
        }
        if (viewId.contains("navigation_bar_item") || viewId.startsWith("tab_") ||
            viewId.endsWith("_tab") || viewId == "tab"
        ) {
            return true
        }
        val label = label(node)
        if (label !in TAB_LABELS) return false
        // A checkable «Будильник» inside an alarm row is the switch itself.
        if (node.checked != null && ToggleSetPolicy.extractTime(node.row) != null) return false
        return true
    }

    fun looksLikeFab(node: ScreenDistiller.DistilledNode): Boolean {
        if (ScreenDistiller.isToggleClass(node.cls)) return false
        val cls = node.cls?.lowercase().orEmpty()
        val viewId = node.viewId?.lowercase().orEmpty()
        if (cls.contains("floatingactionbutton") || cls.contains("fab")) return true
        if (viewId == "fab" || viewId.startsWith("fab_") || viewId.endsWith("_fab") ||
            viewId.contains("add_alarm") || viewId.contains("alarm_add") ||
            viewId == "add_button" || viewId == "add_btn"
        ) {
            return true
        }
        val label = label(node)
        return label == "+" || label == "добавить" || label == "add" ||
            label.contains("добавить будильник") || label.contains("создать будильник") ||
            label.contains("add alarm") || label.contains("new alarm")
    }

    /** A compact clickable control drawn after the switch and outside its row. */
    private fun isLaterFloatingSibling(
        target: ScreenDistiller.DistilledNode,
        tb: Bounds,
        peer: ScreenDistiller.DistilledNode,
        pb: Bounds,
    ): Boolean {
        if (!peer.clickable || peer.scrollable || ToggleSetPolicy.isToggleLike(peer)) return false
        // Distilled ids follow tree order, which is the default drawing order.
        if (peer.id <= target.id) return false
        val w = pb.right - pb.left
        val h = pb.bottom - pb.top
        if (w > (tb.right - tb.left) * 3 || h > (tb.bottom - tb.top) * 3) return false
        val peerTime = ToggleSetPolicy.timeOf(peer)
        val targetTime = ToggleSetPolicy.timeOf(target)
        if (targetTime != null && peerTime == targetTime) return false
        return targetTime != null
    }

    private fun label(node: ScreenDistiller.DistilledNode): String =
        (node.text?.takeIf { it.isNotBlank() } ?: node.desc ?: "").trim().lowercase().replace('ё', 'е')

    private fun bounds(node: ScreenDistiller.DistilledNode): Bounds? {
        val l = node.left ?: return null
        val t = node.top ?: return null
        val r = node.right ?: return null
        val b = node.bottom ?: return null
        if (r <= l || b <= t) return null
        return Bounds(l, t, r, b)
    }
}
