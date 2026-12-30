package ru.vox.assistant.data.mediacleanup

import java.util.Locale
import ru.vox.feature.a11y.RecentsAction
import ru.vox.feature.a11y.RecentsHosts
import ru.vox.feature.a11y.RecentsNode
import ru.vox.feature.a11y.RecentsSnapshot

/**
 * Pure matching for Recents task cards (HyperOS `com.miui.home` and AOSP-like).
 * Never matches Clear All and never targets Vox itself.
 */
object RecentsDismissPolicy {

    const val CLOSED_VIA_RECENTS = "recents_dismiss"
    const val CLOSED_VIA_KILL = "kill_bg"
    const val CLOSED_VIA_NONE = "none"
    /**
     * No Recents card after a full scan AND process confirmed not running.
     * Absence alone (HOME + not foreground) is never enough.
     */
    const val CLOSED_VIA_NOT_IN_RECENTS = "not_in_recents"

    const val REASON_VOX_SKIPPED = "vox_package_skipped"
    const val REASON_CARD_NOT_FOUND = "recents_card_not_found"
    const val REASON_DISMISS_FAILED = "dismiss_failed"
    const val REASON_VERIFY_FAILED = "recents_verify_failed"
    const val REASON_UNAVAILABLE = "recents_unavailable"
    const val REASON_PROCESS_RUNNING = "process_still_running"
    const val REASON_NOT_IN_RECENTS = "not_in_recents"
    /** Card missing without positive process-dead + full-scan evidence. */
    const val REASON_NOT_IN_RECENTS_UNVERIFIED = "not_in_recents_unverified"

    data class Card(
        /** Node whose bounds cover the whole task card. */
        val root: RecentsNode,
        /** Node that carried the matching label. */
        val label: RecentsNode,
        val members: List<RecentsNode>,
    )

    data class Swipe(val startX: Int, val startY: Int, val endX: Int, val endY: Int)

    fun isVoxPackage(packageName: String, ownPackage: String): Boolean {
        val pkg = packageName.trim().lowercase(Locale.ROOT)
        val own = ownPackage.trim().lowercase(Locale.ROOT)
        if (pkg.isEmpty()) return true
        if (own.isNotEmpty() && pkg == own) return true
        return pkg == "ru.vox.assistant" || pkg.startsWith("ru.vox.assistant.")
    }

    fun isClearAll(node: RecentsNode): Boolean {
        val id = norm(node.viewId)
        if (CLEAR_ALL_IDS.any { id.contains(it) }) return true
        return labels(node).any { l -> CLEAR_ALL.any { l == it || l.contains(it) } }
    }

    /** True only when the snapshot is the Recents overview, not the home screen. */
    fun isOverview(snapshot: RecentsSnapshot): Boolean {
        if (snapshot.nodes.isEmpty() || snapshot.hostPackage.isNullOrBlank()) return false
        return snapshot.nodes.any { n ->
            val id = norm(n.viewId)
            OVERVIEW_IDS.any { id.contains(it) } || isClearAll(n) ||
                labels(n).any { l -> EMPTY_WORDS.any { l.contains(it) } }
        }
    }

    fun findCard(snapshot: RecentsSnapshot, packageName: String, appLabel: String?): Card? {
        val pkg = norm(packageName)
        val label = norm(appLabel)
        return findCards(snapshot) { matchesApp(it, pkg, label) }.firstOrNull()
    }

    /** Distinct cards whose nodes satisfy [match]; title nodes are preferred. */
    fun findCards(snapshot: RecentsSnapshot, match: (RecentsNode) -> Boolean): List<Card> {
        val nodes = snapshot.nodes
        val byId = nodes.associateBy { it.id }
        val candidates = nodes.filter { n ->
            !isClearAll(n) && !n.scrollable && match(n) && inOverview(n, byId)
        }.sortedByDescending { isTitleNode(it) }
        val out = linkedMapOf<Int, Card>()
        for (hit in candidates) {
            val root = cardRoot(hit, byId, snapshot)
            if (root.id in out) continue
            val members = nodes.filter { n -> n.id == root.id || isDescendant(n, root.id, byId) }
            out[root.id] = Card(root = root, label = hit, members = members)
        }
        return out.values.toList()
    }

    /** Scrollable Recents container, if any. */
    fun scrollContainer(snapshot: RecentsSnapshot): RecentsNode? =
        snapshot.nodes.filter { n ->
            n.scrollable && HOME_IDS.none { norm(n.viewId).contains(it) }
        }.maxByOrNull { n ->
            (if (OVERVIEW_IDS.any { norm(n.viewId).contains(it) }) 1L shl 40 else 0L) + n.area
        }

    fun fingerprint(snapshot: RecentsSnapshot): String =
        snapshot.nodes.joinToString("|") { "${it.text}/${it.desc}@${it.left},${it.top}" }

    /** Privacy-safe count of distinct Recents cards (no titles). */
    fun cardCount(snapshot: RecentsSnapshot): Int =
        findCards(snapshot) { isTitleNode(it) || CARD_IDS.any { id -> norm(it.viewId).contains(id) } }.size

    /** Accessibility dismiss action on the card or one of its members. */
    fun dismissAction(card: Card): Pair<RecentsNode, RecentsAction>? {
        val ordered = listOf(card.root) + card.members.filter { it.id != card.root.id }
        for (n in ordered) {
            val action = n.actions.firstOrNull { it.isDismiss }
                ?: n.actions.firstOrNull { isDismissActionLabel(it.label) }
            if (action != null) return n to action
        }
        return null
    }

    /** Close button that belongs to this card only. */
    fun closeButton(card: Card): RecentsNode? =
        card.members.firstOrNull { n ->
            n.id != card.root.id && n.clickable && !isClearAll(n) && isCloseButton(n)
        }

    /**
     * Swipe that throws [card] off screen. HyperOS's two-column grid dismisses
     * sideways; single-column / horizontal layouts dismiss upwards.
     */
    fun swipes(card: Card, snapshot: RecentsSnapshot): List<Swipe> {
        val r = card.root
        val w = snapshot.screenW
        val h = snapshot.screenH
        if (r.width < 8 || r.height < 8 || w < 8 || h < 8) return emptyList()
        val cx = r.centerX.coerceIn(1, w - 2)
        val cy = r.centerY.coerceIn(1, h - 2)
        val up = Swipe(cx, cy, cx, 1)
        val edge = if (cx <= w / 2) 1 else w - 2
        val side = Swipe(cx, cy, edge, cy)
        val grid = snapshot.hostPackage.equals(RecentsHosts.HYPEROS, ignoreCase = true) &&
            r.width * 10 < w * 7
        return if (grid) listOf(side, up) else listOf(up, side)
    }

    private fun matchesApp(node: RecentsNode, pkg: String, label: String): Boolean =
        labels(node).any { l ->
            val head = head(l)
            (pkg.isNotEmpty() && (head == pkg || l == pkg)) ||
                (label.isNotEmpty() && (head == label || l == label))
        }

    fun head(label: String): String {
        val cut = label.indexOfFirst { it == ',' || it == '·' || it == '\n' || it == '|' }
        return (if (cut >= 0) label.substring(0, cut) else label).trim()
    }

    private fun isTitleNode(node: RecentsNode): Boolean {
        val id = norm(node.viewId)
        return id.contains("title") || id.contains("label") || id.contains("name")
    }

    private fun inOverview(node: RecentsNode, byId: Map<Int, RecentsNode>): Boolean {
        var cur: RecentsNode? = node
        var depth = 0
        while (cur != null && depth < 40) {
            val id = norm(cur.viewId)
            if (HOME_IDS.any { id.contains(it) }) return false
            if (OVERVIEW_IDS.any { id.contains(it) }) return true
            cur = cur.parentId?.let(byId::get)
            depth++
        }
        // Unknown OEM layouts: accept only when no overview container is identified at all.
        return byId.values.none { n -> OVERVIEW_IDS.any { norm(n.viewId).contains(it) } }
    }

    private fun cardRoot(hit: RecentsNode, byId: Map<Int, RecentsNode>, snapshot: RecentsSnapshot): RecentsNode {
        var best = hit
        var cur: RecentsNode? = hit
        var depth = 0
        while (cur != null && depth < 12) {
            val id = norm(cur.viewId)
            if (cur.id != hit.id && (cur.scrollable || CONTAINER_IDS.any { id == it || id.endsWith(it) })) break
            if (cur.id != hit.id && isFullScreen(cur, snapshot)) break
            if (CARD_IDS.any { id == it }) return cur
            if (cur.id != hit.id && holdsOtherCard(cur, hit, byId)) break
            if (cur.area >= best.area) best = cur
            cur = cur.parentId?.let(byId::get)
            depth++
        }
        return best
    }

    private fun holdsOtherCard(node: RecentsNode, hit: RecentsNode, byId: Map<Int, RecentsNode>): Boolean {
        val mine = labels(hit).map(::head).toSet()
        val hitId = norm(hit.viewId)
        return byId.values.any { n ->
            if (n.id == hit.id || !isDescendant(n, node.id, byId)) return@any false
            val id = norm(n.viewId)
            val sibling = id in CARD_IDS || isTitleNode(n) || (hitId.isNotEmpty() && id == hitId)
            sibling && labels(n).map(::head).let { it.isNotEmpty() && it.none(mine::contains) }
        }
    }

    private fun isFullScreen(node: RecentsNode, snapshot: RecentsSnapshot): Boolean =
        snapshot.screenW > 0 && snapshot.screenH > 0 &&
            node.width * 10 >= snapshot.screenW * 9 && node.height * 10 >= snapshot.screenH * 7

    private fun isDescendant(node: RecentsNode, ancestor: Int, byId: Map<Int, RecentsNode>): Boolean {
        var cur = node.parentId?.let(byId::get)
        var depth = 0
        while (cur != null && depth < 40) {
            if (cur.id == ancestor) return true
            cur = cur.parentId?.let(byId::get)
            depth++
        }
        return false
    }

    private fun isDismissActionLabel(raw: String?): Boolean {
        val l = norm(raw)
        if (l.isEmpty() || CLEAR_ALL.any { l.contains(it) }) return false
        return DISMISS_WORDS.any { l == it || l.startsWith("$it ") }
    }

    private fun isCloseButton(node: RecentsNode): Boolean {
        val id = norm(node.viewId)
        if (CLOSE_IDS.any { id.contains(it) }) return true
        return labels(node).any { l -> DISMISS_WORDS.any { l == it || l.startsWith("$it ") } }
    }

    fun labels(node: RecentsNode): List<String> =
        listOf(norm(node.text), norm(node.desc)).filter { it.isNotEmpty() }.distinct()

    fun norm(raw: String?): String =
        raw.orEmpty().trim().lowercase(Locale.ROOT).replace('ё', 'е')

    private val CLEAR_ALL = listOf(
        "очистить все", "закрыть все", "удалить все", "очистить недавние", "очистить память",
        "clear all", "close all", "clear recent", "remove all", "clear memory", "очистить",
    )
    private val CLEAR_ALL_IDS = listOf("clear_all", "clearall", "clearanim", "clear_anim", "close_all", "memory_clear")
    private val DISMISS_WORDS = listOf(
        "закрыть", "удалить", "убрать", "смахнуть", "dismiss", "close", "remove", "×", "✕",
    )
    private val CLOSE_IDS = listOf("dismiss", "close", "remove", "task_clear")
    private val OVERVIEW_IDS = listOf(
        "recents", "recent_", "overview", "task_view", "taskview", "task_header", "snapshot",
    )
    private val CONTAINER_IDS = listOf(
        "recents_view", "recents_container", "recents_list", "overview_panel", "recents_root",
        "overview_actions_view", "recents_content",
    )
    private val CARD_IDS = setOf("task_view", "task_view_wrapper", "taskview", "task", "recent_task", "task_item")
    private val HOME_IDS = listOf("workspace", "hotseat", "apps_view", "cell_layout")
    private val EMPTY_WORDS = listOf(
        "нет недавних", "нет недавних приложений", "no recent items", "no recent apps",
        "нет открытых приложений",
    )
}
