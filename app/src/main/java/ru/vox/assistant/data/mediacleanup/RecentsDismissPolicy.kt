package ru.vox.assistant.data.mediacleanup

import java.util.Locale
import ru.vox.feature.a11y.ScreenDistiller.DistilledNode

/**
 * Pure matching for Recents task cards (HyperOS `com.miui.home` and AOSP-like).
 * Never matches Clear All / Vox itself.
 */
object RecentsDismissPolicy {

    const val CLOSED_VIA_RECENTS = "recents_dismiss"
    const val CLOSED_VIA_KILL = "kill_bg"
    const val CLOSED_VIA_NONE = "none"

    const val REASON_VOX_SKIPPED = "vox_package_skipped"
    const val REASON_CARD_NOT_FOUND = "recents_card_not_found"
    const val REASON_DISMISS_FAILED = "dismiss_failed"
    const val REASON_VERIFY_FAILED = "recents_verify_failed"

    private val CLEAR_ALL = listOf(
        "очистить все", "очистить всё", "закрыть все", "закрыть всё",
        "clear all", "close all", "clear recent", "remove all",
    )
    private val DISMISS_WORDS = listOf(
        "закрыть", "удалить", "убрать", "dismiss", "close", "clear", "remove", "×", "✕",
    )
    private val DISMISS_IDS = listOf(
        "dismiss", "close", "clear", "remove", "task_close", "recent_close", "btn_close",
    )

    fun isVoxPackage(packageName: String, ownPackage: String): Boolean {
        val pkg = packageName.trim().lowercase(Locale.ROOT)
        val own = ownPackage.trim().lowercase(Locale.ROOT)
        if (pkg.isEmpty()) return true
        if (own.isNotEmpty() && pkg == own) return true
        return pkg == "ru.vox.assistant" || pkg.startsWith("ru.vox.assistant.")
    }

    fun isClearAll(node: DistilledNode): Boolean {
        val hay = hay(node)
        val id = viewId(node)
        if (CLEAR_ALL.any { hay == it || hay.contains(it) }) return true
        return id.contains("clear_all") || id.contains("clearall") || id.endsWith("_clear_all")
    }

    fun isDismissControl(node: DistilledNode): Boolean {
        if (isClearAll(node)) return false
        val hay = hay(node)
        val id = viewId(node)
        if (DISMISS_WORDS.any { hay == it || hay.startsWith("$it ") }) return true
        return DISMISS_IDS.any { id.contains(it) }
    }

    /**
     * Nodes that look like the task card for [packageName] / [appLabel].
     * Prefers packageName match; falls back to exact/contains app label.
     */
    fun cardNodes(
        nodes: List<DistilledNode>,
        packageName: String,
        appLabel: String? = null,
    ): List<DistilledNode> {
        val pkg = packageName.trim().lowercase(Locale.ROOT)
        val label = appLabel?.trim()?.lowercase(Locale.ROOT).orEmpty()
        val byPkg = nodes.filter { n ->
            !isClearAll(n) &&
                n.packageName?.equals(pkg, ignoreCase = true) == true
        }
        if (byPkg.isNotEmpty()) return byPkg
        if (label.isEmpty()) {
            // Card may live under launcher package with text = app label or pkg.
            return nodes.filter { n ->
                !isClearAll(n) && labels(n).any { it == pkg || it.contains(pkg) }
            }
        }
        return nodes.filter { n ->
            !isClearAll(n) && labels(n).any { l ->
                l == label || l.startsWith("$label ") || l.contains(label)
            }
        }
    }

    fun findDismissControl(
        nodes: List<DistilledNode>,
        card: DistilledNode,
    ): DistilledNode? {
        val nearby = nodes.filter { n ->
            n.id != card.id && isDismissControl(n) && sameCardBand(card, n)
        }
        return nearby.firstOrNull { it.clickable } ?: nearby.firstOrNull()
            ?: nodes.firstOrNull { isDismissControl(it) && !isClearAll(it) }
    }

    /** Swipe direction hint: vertical dismiss is common on HyperOS Recents. */
    fun swipeUpBounds(card: DistilledNode): IntArray? {
        val l = card.left ?: return null
        val t = card.top ?: return null
        val r = card.right ?: return null
        val b = card.bottom ?: return null
        if (r <= l || b <= t) return null
        return intArrayOf(l, t, r, b)
    }

    fun cardStillPresent(
        nodes: List<DistilledNode>,
        packageName: String,
        appLabel: String? = null,
    ): Boolean = cardNodes(nodes, packageName, appLabel).isNotEmpty()

    private fun sameCardBand(a: DistilledNode, b: DistilledNode): Boolean {
        val at = a.top ?: return true
        val ab = a.bottom ?: return true
        val bt = b.top ?: return true
        val bb = b.bottom ?: return true
        // Overlap or adjacent within the card's vertical span.
        return at < bb + 80 && bt < ab + 80
    }

    private fun labels(node: DistilledNode): List<String> =
        listOfNotNull(node.text, node.desc)
            .map { it.trim().lowercase(Locale.ROOT).replace('ё', 'е') }
            .filter { it.isNotEmpty() }

    private fun hay(node: DistilledNode): String = labels(node).joinToString(" ")

    private fun viewId(node: DistilledNode): String =
        node.viewId.orEmpty().trim().lowercase(Locale.ROOT)
}
