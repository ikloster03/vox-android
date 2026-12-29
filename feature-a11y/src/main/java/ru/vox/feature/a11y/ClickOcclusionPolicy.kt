package ru.vox.feature.a11y

/**
 * Refuses click / set_toggle targets that sit in bottom navigation chrome or
 * whose center is covered by a FAB / higher sibling.
 */
object ClickOcclusionPolicy {

    /** Bottom strip height fraction of screen used as tab/FAB danger zone. */
    const val BOTTOM_CHROME_FRACTION = 0.12f

    private val BOTTOM_TAB_LABELS = setOf(
        "будильник",
        "alarm",
        "alarms",
        "мировые часы",
        "мировое время",
        "world clock",
        "world clocks",
        "секундомер",
        "stopwatch",
        "таймер",
        "timer",
    )

    data class Refusal(
        val reason: String,
        val message: String,
    )

    fun shouldRefuse(
        target: ScreenDistiller.DistilledNode?,
        allNodes: List<ScreenDistiller.DistilledNode>,
        screenBottom: Int? = null,
        screenTop: Int? = null,
    ): Refusal? {
        if (target == null) return null
        val left = target.left
        val top = target.top
        val right = target.right
        val bottom = target.bottom
        if (left == null || top == null || right == null || bottom == null) return null
        if (right <= left || bottom <= top) {
            return Refusal("invalid_bounds", "target bounds invalid — call read_screen again")
        }

        val inferredScreenBottom = screenBottom
            ?: allNodes.mapNotNull { it.bottom }.maxOrNull()
            ?: bottom
        val inferredScreenTop = screenTop
            ?: allNodes.mapNotNull { it.top }.minOrNull()
            ?: 0
        val screenH = (inferredScreenBottom - inferredScreenTop).coerceAtLeast(1)
        val chromeTop = inferredScreenBottom - (screenH * BOTTOM_CHROME_FRACTION).toInt()

        if (isBottomTabLabel(target) && top >= chromeTop) {
            return Refusal(
                reason = "bottom_tab",
                message = "refused — target looks like a bottom navigation tab, not a row switch",
            )
        }

        // Alarm row switches should not sit entirely inside the bottom chrome.
        if (ToggleSetPolicy.isToggleLike(target) && top >= chromeTop) {
            return Refusal(
                reason = "bottom_chrome",
                message = "refused — toggle sits in bottom chrome (FAB/tabs); scroll or re-read",
            )
        }

        val cx = (left + right) / 2
        val cy = (top + bottom) / 2
        val occluder = findOccluder(target, allNodes, cx, cy, chromeTop)
        if (occluder != null) {
            return Refusal(
                reason = "fab_occlusion",
                message = "refused — tap center occluded by ${occluderLabel(occluder)}; " +
                    "scroll the row into view or pick another node",
            )
        }
        return null
    }

    fun isBottomTabLabel(node: ScreenDistiller.DistilledNode): Boolean {
        val label = (node.text ?: node.desc ?: "").trim().lowercase().replace('ё', 'е')
        if (label.isEmpty()) return false
        if (label in BOTTOM_TAB_LABELS) return true
        return BOTTOM_TAB_LABELS.any { label == it || label.startsWith("$it ") }
    }

    fun looksLikeFab(node: ScreenDistiller.DistilledNode): Boolean {
        val label = (node.text ?: node.desc ?: "").trim().lowercase()
        if (label == "+" || label == "добавить" || label == "add" ||
            label.contains("создать будильник") || label.contains("add alarm")
        ) {
            return true
        }
        val cls = node.cls?.lowercase().orEmpty()
        if (cls.contains("floatingactionbutton") || cls.contains("fab")) return true
        val left = node.left ?: return false
        val top = node.top ?: return false
        val right = node.right ?: return false
        val bottom = node.bottom ?: return false
        val w = right - left
        val h = bottom - top
        // Circular-ish FAB near bottom-right.
        return w in 80..280 && h in 80..280 && kotlin.math.abs(w - h) <= 48
    }

    private fun findOccluder(
        target: ScreenDistiller.DistilledNode,
        allNodes: List<ScreenDistiller.DistilledNode>,
        cx: Int,
        cy: Int,
        chromeTop: Int,
    ): ScreenDistiller.DistilledNode? {
        for (peer in allNodes) {
            if (peer.id == target.id) continue
            if (!peer.clickable && !looksLikeFab(peer) && !isBottomTabLabel(peer)) continue
            val l = peer.left ?: continue
            val t = peer.top ?: continue
            val r = peer.right ?: continue
            val b = peer.bottom ?: continue
            if (r <= l || b <= t) continue
            if (cx !in l until r || cy !in t until b) continue
            // Prefer FAB / bottom-tab peers as occluders.
            if (looksLikeFab(peer) || (isBottomTabLabel(peer) && t >= chromeTop)) {
                return peer
            }
            // Later siblings with smaller area covering the center also count
            // when the target is a toggle.
            if (ToggleSetPolicy.isToggleLike(target) && looksLikeFab(peer)) {
                return peer
            }
        }
        return null
    }

    private fun occluderLabel(node: ScreenDistiller.DistilledNode): String {
        if (looksLikeFab(node)) return "FAB"
        if (isBottomTabLabel(node)) return "bottom tab «${node.text ?: node.desc}»"
        return "node ${node.id}"
    }
}
