package ru.vox.feature.a11y

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlin.math.abs
import kotlin.math.max

/**
 * Compresses an [AccessibilityNodeInfo] tree into a compact numbered JSON list
 * of visible interactive / text nodes suitable for small LLMs.
 *
 * Optional screen bounds support geometric UI fallbacks (e.g. Telegram Send).
 * Ambiguous list controls (switches with shared On/Off labels) get a compact
 * `"row"` string from horizontal neighbors so the agent can target the right row.
 */
class ScreenDistiller(
    private val maxNodes: Int = 80,
    private val maxTextLength: Int = 120,
    private val maxRowLength: Int = 100,
) {
    private val json = Json {
        encodeDefaults = false
        prettyPrint = false
    }

    @Serializable
    data class DistilledNode(
        val id: Int,
        val text: String? = null,
        val desc: String? = null,
        val cls: String? = null,
        val viewId: String? = null,
        val clickable: Boolean = false,
        val editable: Boolean = false,
        val scrollable: Boolean = false,
        val checked: Boolean? = null,
        val packageName: String? = null,
        val left: Int? = null,
        val top: Int? = null,
        val right: Int? = null,
        val bottom: Int? = null,
        /** Neighboring texts on the same horizontal row (list disambiguation). */
        val row: String? = null,
    )

    fun distill(root: AccessibilityNodeInfo?): String = encode(distillNodes(root))

    fun encode(nodes: List<DistilledNode>): String = json.encodeToString(nodes)

    fun distillNodes(root: AccessibilityNodeInfo?): List<DistilledNode> {
        if (root == null) return emptyList()
        val result = mutableListOf<DistilledNode>()
        walk(root, result)
        return enrichWithRowContext(result)
    }

    /**
     * Pure helper for unit tests — distill from already-extracted node snapshots.
     */
    fun distillFromSnapshots(snapshots: List<NodeSnapshot>): List<DistilledNode> {
        val base = snapshots
            .asSequence()
            .filter { it.isRelevant() }
            .take(maxNodes)
            .mapIndexed { index, snap ->
                toDistilled(index + 1, snap)
            }
            .toList()
        return enrichWithRowContext(base)
    }

    private fun toDistilled(id: Int, snap: NodeSnapshot): DistilledNode {
        val spoken = snap.spokenText()
        val hasBounds = snap.right > snap.left && snap.bottom > snap.top
        return DistilledNode(
            id = id,
            text = spoken?.take(maxTextLength)?.ifBlank { null },
            desc = snap.contentDescription?.take(maxTextLength)?.ifBlank { null },
            cls = snap.className?.substringAfterLast('.')?.ifBlank { null },
            viewId = snap.viewIdResourceName?.substringAfterLast('/')?.ifBlank { null },
            clickable = snap.isClickable,
            editable = snap.isEditable,
            scrollable = snap.isScrollable,
            checked = snap.isCheckable.takeIf { it }?.let { snap.isChecked },
            packageName = snap.packageName,
            left = snap.left.takeIf { hasBounds },
            top = snap.top.takeIf { hasBounds },
            right = snap.right.takeIf { hasBounds },
            bottom = snap.bottom.takeIf { hasBounds },
        )
    }

    private fun walk(node: AccessibilityNodeInfo, out: MutableList<DistilledNode>) {
        if (out.size >= maxNodes) return
        val snap = NodeSnapshot.from(node)
        if (snap.isRelevant()) {
            out += toDistilled(out.size + 1, snap)
        }
        for (i in 0 until node.childCount) {
            if (out.size >= maxNodes) return
            val child = node.getChild(i) ?: continue
            try {
                walk(child, out)
            } finally {
                child.recycle()
            }
        }
    }

    internal fun enrichWithRowContext(nodes: List<DistilledNode>): List<DistilledNode> {
        if (nodes.isEmpty()) return nodes
        return nodes.map { node ->
            if (!needsRowContext(node, nodes)) {
                node
            } else {
                val row = computeRow(node, nodes)
                if (row.isNullOrBlank()) node else node.copy(row = row)
            }
        }
    }

    private fun needsRowContext(node: DistilledNode, all: List<DistilledNode>): Boolean {
        // Checkable compound buttons (Switch / CheckBox / ToggleButton, …).
        if (node.checked != null) return true
        if (!node.clickable || node.editable) return false
        val label = controlLabel(node)
        if (label.isEmpty()) return true
        if (isGenericControlLabel(label)) return true
        val sameLabelCount = all.count { peer ->
            (peer.clickable || peer.checked != null) &&
                controlLabel(peer).equals(label, ignoreCase = true)
        }
        return sameLabelCount >= 2
    }

    private fun computeRow(node: DistilledNode, all: List<DistilledNode>): String? {
        val top = node.top ?: return null
        val bottom = node.bottom ?: return null
        if (bottom <= top) return null
        val height = bottom - top
        val tol = max(12, height / 2)
        val ownParts = listOfNotNull(node.text, node.desc)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
        val parts = all.asSequence()
            .filter { it.id != node.id }
            .filter { peer -> verticallyOverlaps(top, bottom, peer, tol) }
            .mapNotNull { peer ->
                peer.text?.takeIf { it.isNotBlank() }
                    ?: peer.desc?.takeIf { it.isNotBlank() }
            }
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .filter { part -> ownParts.none { it.equals(part, ignoreCase = true) } }
            .filterNot { isGenericControlLabel(it) }
            .distinct()
            .toList()
        if (parts.isEmpty()) return null
        return parts.joinToString(", ").take(maxRowLength).trimEnd(',', ' ')
    }

    private fun verticallyOverlaps(
        top: Int,
        bottom: Int,
        peer: DistilledNode,
        tol: Int,
    ): Boolean {
        val pt = peer.top ?: return false
        val pb = peer.bottom ?: return false
        if (pb <= pt) return false
        // Same horizontal band: intervals overlap with tolerance.
        if (pt >= bottom + tol || pb <= top - tol) return false
        val nodeMid = (top + bottom) / 2
        val peerMid = (pt + pb) / 2
        return abs(nodeMid - peerMid) <= max(tol, (bottom - top))
    }

    private fun controlLabel(node: DistilledNode): String =
        (node.text ?: node.desc ?: "").trim()

    @Serializable
    data class NodeSnapshot(
        val text: String? = null,
        val contentDescription: String? = null,
        val hintText: String? = null,
        val stateDescription: String? = null,
        val paneTitle: String? = null,
        val className: String? = null,
        val viewIdResourceName: String? = null,
        val packageName: String? = null,
        val isClickable: Boolean = false,
        val isEditable: Boolean = false,
        val isScrollable: Boolean = false,
        val isCheckable: Boolean = false,
        val isChecked: Boolean = false,
        val isVisibleToUser: Boolean = true,
        val left: Int = 0,
        val top: Int = 0,
        val right: Int = 0,
        val bottom: Int = 0,
    ) {
        fun spokenText(): String? {
            val parts = listOfNotNull(
                text?.takeIf { it.isNotBlank() },
                hintText?.takeIf { it.isNotBlank() && it != text },
                stateDescription?.takeIf { it.isNotBlank() && it != text },
                paneTitle?.takeIf { it.isNotBlank() && it != text },
            )
            if (parts.isNotEmpty()) return parts.joinToString(" · ")
            return contentDescription?.takeIf { it.isNotBlank() }
        }

        fun isRelevant(): Boolean {
            if (!isVisibleToUser) return false
            if (isClickable || isEditable || isScrollable || isCheckable) return true
            return !spokenText().isNullOrBlank() || !contentDescription.isNullOrBlank()
        }

        companion object {
            fun from(node: AccessibilityNodeInfo): NodeSnapshot {
                val bounds = Rect()
                node.getBoundsInScreen(bounds)
                return NodeSnapshot(
                    text = node.text?.toString(),
                    contentDescription = node.contentDescription?.toString(),
                    hintText = node.hintText?.toString(),
                    stateDescription = if (android.os.Build.VERSION.SDK_INT >= 30) {
                        node.stateDescription?.toString()
                    } else {
                        null
                    },
                    paneTitle = if (android.os.Build.VERSION.SDK_INT >= 28) {
                        node.paneTitle?.toString()
                    } else {
                        null
                    },
                    className = node.className?.toString(),
                    viewIdResourceName = node.viewIdResourceName,
                    packageName = node.packageName?.toString(),
                    isClickable = node.isClickable,
                    isEditable = node.isEditable,
                    isScrollable = node.isScrollable,
                    isCheckable = node.isCheckable,
                    isChecked = node.isChecked,
                    isVisibleToUser = node.isVisibleToUser,
                    left = bounds.left,
                    top = bounds.top,
                    right = bounds.right,
                    bottom = bounds.bottom,
                )
            }
        }
    }

    companion object {
        private val GENERIC_CONTROL_LABELS = setOf(
            "включено", "выключено", "вкл", "выкл",
            "on", "off", "enabled", "disabled",
            "удалить", "delete", "remove",
            "редактировать", "edit",
            "ещё", "more", "меню", "menu",
            "options", "overflow",
        )

        fun isGenericControlLabel(label: String): Boolean {
            val n = label.trim().lowercase()
            if (n.isEmpty()) return true
            return n in GENERIC_CONTROL_LABELS
        }

        /**
         * Picks the largest-area visible scrollable distilled node for scroll-without-node.
         */
        fun largestScrollableNodeId(nodes: List<DistilledNode>): Int? =
            nodes
                .asSequence()
                .filter { it.scrollable }
                .maxByOrNull { visibleArea(it) }
                ?.id

        fun visibleArea(node: DistilledNode): Long {
            val left = node.left ?: return 0L
            val top = node.top ?: return 0L
            val right = node.right ?: return 0L
            val bottom = node.bottom ?: return 0L
            val w = (right - left).coerceAtLeast(0)
            val h = (bottom - top).coerceAtLeast(0)
            return w.toLong() * h
        }
    }
}
