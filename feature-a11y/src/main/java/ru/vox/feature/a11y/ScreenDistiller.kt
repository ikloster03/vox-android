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
 * `"row"` string from the list-item container (preferred) or a tight horizontal
 * neighbor band so the agent can target the right row.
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
        /** True when the live node is selected (tab strip / pager page). */
        val selected: Boolean? = null,
        val packageName: String? = null,
        val left: Int? = null,
        val top: Int? = null,
        val right: Int? = null,
        val bottom: Int? = null,
        /** Neighboring texts on the same list row (list disambiguation). */
        val row: String? = null,
        val collectionRows: Int? = null,
        val collectionCols: Int? = null,
        val collectionHierarchical: Boolean? = null,
        val canScrollDown: Boolean? = null,
        val canScrollUp: Boolean? = null,
        val canScrollLeft: Boolean? = null,
        val canScrollRight: Boolean? = null,
        val canScrollForward: Boolean? = null,
        val canScrollBackward: Boolean? = null,
    )

    private data class WorkingNode(
        val node: DistilledNode,
        val listItemKey: String?,
    )

    fun distill(root: AccessibilityNodeInfo?): String = encode(distillNodes(root))

    fun encode(nodes: List<DistilledNode>): String = json.encodeToString(nodes)

    fun distillNodes(root: AccessibilityNodeInfo?): List<DistilledNode> {
        if (root == null) return emptyList()
        val result = mutableListOf<WorkingNode>()
        walk(root, result, listItemKey = null, parentIsList = false)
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
                WorkingNode(
                    node = toDistilled(index + 1, snap),
                    listItemKey = snap.listItemKey,
                )
            }
            .toList()
        return enrichWithRowContext(base)
    }

    private fun resolveChecked(snap: NodeSnapshot): Boolean? {
        val toggleClass = isToggleClass(snap.className?.substringAfterLast('.'))
        if (toggleClass) {
            ToggleSetPolicy.inferCheckedFromLabels(listOf(snap.stateDescription))?.let { return it }
        }
        if (snap.isCheckable) return snap.isChecked
        if (!toggleClass) return null
        // MIUI SlidingButton may omit isCheckable; use On/Off labels / isChecked.
        ToggleSetPolicy.inferCheckedFromLabels(listOf(snap.text, snap.contentDescription))
            ?.let { return it }
        return if (snap.isChecked) true else null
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
            checked = resolveChecked(snap),
            selected = snap.isSelected.takeIf { it },
            packageName = snap.packageName,
            left = snap.left.takeIf { hasBounds },
            top = snap.top.takeIf { hasBounds },
            right = snap.right.takeIf { hasBounds },
            bottom = snap.bottom.takeIf { hasBounds },
            collectionRows = snap.collectionRows,
            collectionCols = snap.collectionCols,
            collectionHierarchical = snap.collectionHierarchical.takeIf { it },
            canScrollDown = snap.canScrollDown.takeIf { it },
            canScrollUp = snap.canScrollUp.takeIf { it },
            canScrollLeft = snap.canScrollLeft.takeIf { it },
            canScrollRight = snap.canScrollRight.takeIf { it },
            canScrollForward = snap.canScrollForward.takeIf { it },
            canScrollBackward = snap.canScrollBackward.takeIf { it },
        )
    }

    private fun walk(
        node: AccessibilityNodeInfo,
        out: MutableList<WorkingNode>,
        listItemKey: String?,
        parentIsList: Boolean,
    ) {
        if (out.size >= maxNodes) return
        val snap = NodeSnapshot.from(node)
        val cls = snap.className
        val thisIsList = isListContainerClass(cls)
        val itemKeyForSelf = when {
            parentIsList -> listItemKeyFor(node, snap)
            else -> listItemKey
        }
        if (snap.isRelevant()) {
            out += WorkingNode(
                node = toDistilled(out.size + 1, snap),
                listItemKey = itemKeyForSelf,
            )
        }
        for (i in 0 until node.childCount) {
            if (out.size >= maxNodes) return
            val child = node.getChild(i) ?: continue
            try {
                val childKey = when {
                    thisIsList -> listItemKeyFor(child, NodeSnapshot.from(child))
                    else -> itemKeyForSelf
                }
                walk(
                    node = child,
                    out = out,
                    listItemKey = childKey,
                    parentIsList = thisIsList,
                )
            } finally {
                child.recycle()
            }
        }
    }

    private fun listItemKeyFor(node: AccessibilityNodeInfo, snap: NodeSnapshot): String {
        val viewId = snap.viewIdResourceName?.takeIf { it.isNotBlank() }
        if (viewId != null) return "vid:$viewId@${snap.top}:${snap.left}"
        return "b:${snap.left},${snap.top},${snap.right},${snap.bottom}"
    }

    internal fun enrichWithRowContext(nodes: List<DistilledNode>): List<DistilledNode> {
        val working = nodes.map { WorkingNode(it, listItemKey = null) }
        return enrichWithRowContext(working)
    }

    private fun enrichWithRowContext(nodes: List<WorkingNode>): List<DistilledNode> {
        if (nodes.isEmpty()) return emptyList()
        val distilled = nodes.map { it.node }
        return nodes.map { working ->
            val node = working.node
            if (!needsRowContext(node, distilled)) {
                node
            } else {
                val row = computeRow(working, nodes)
                if (row.isNullOrBlank()) node else node.copy(row = row)
            }
        }
    }

    private fun needsRowContext(node: DistilledNode, all: List<DistilledNode>): Boolean {
        if (node.checked != null) return true
        if (isToggleClass(node.cls)) return true
        if (!node.clickable || node.editable) return false
        val label = controlLabel(node)
        if (label.isEmpty()) return true
        if (isGenericControlLabel(label)) return true
        val sameLabelCount = all.count { peer ->
            (peer.clickable || peer.checked != null || isToggleClass(peer.cls)) &&
                controlLabel(peer).equals(label, ignoreCase = true)
        }
        return sameLabelCount >= 2
    }

    private fun computeRow(working: WorkingNode, all: List<WorkingNode>): String? {
        val node = working.node
        val key = working.listItemKey
        val peers: List<DistilledNode> = if (!key.isNullOrBlank()) {
            all.asSequence()
                .filter { it.listItemKey == key && it.node.id != node.id }
                .map { it.node }
                .toList()
        } else {
            yBandPeers(node, all.map { it.node })
        }
        return formatRowParts(node, peers)
    }

    private fun yBandPeers(node: DistilledNode, all: List<DistilledNode>): List<DistilledNode> {
        val top = node.top ?: return emptyList()
        val bottom = node.bottom ?: return emptyList()
        if (bottom <= top) return emptyList()
        val height = bottom - top
        // Tight band: avoid bleeding into adjacent alarm rows.
        val tol = max(8, height / 3)
        val nodeMid = (top + bottom) / 2
        return all.asSequence()
            .filter { it.id != node.id }
            .filter { peer -> verticallyOverlaps(top, bottom, nodeMid, peer, tol) }
            .toList()
    }

    private fun formatRowParts(node: DistilledNode, peers: List<DistilledNode>): String? {
        val ownParts = listOfNotNull(node.text, node.desc)
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .toSet()
        val parts = peers.asSequence()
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
        nodeMid: Int,
        peer: DistilledNode,
        tol: Int,
    ): Boolean {
        val pt = peer.top ?: return false
        val pb = peer.bottom ?: return false
        if (pb <= pt) return false
        if (pt >= bottom + tol || pb <= top - tol) return false
        val peerMid = (pt + pb) / 2
        return abs(nodeMid - peerMid) <= max(tol, (bottom - top) / 2)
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
        val isSelected: Boolean = false,
        val isVisibleToUser: Boolean = true,
        val left: Int = 0,
        val top: Int = 0,
        val right: Int = 0,
        val bottom: Int = 0,
        val collectionRows: Int? = null,
        val collectionCols: Int? = null,
        val collectionHierarchical: Boolean = false,
        val canScrollDown: Boolean = false,
        val canScrollUp: Boolean = false,
        val canScrollLeft: Boolean = false,
        val canScrollRight: Boolean = false,
        val canScrollForward: Boolean = false,
        val canScrollBackward: Boolean = false,
        /** Test/helper: shared key for nodes in the same list item container. */
        val listItemKey: String? = null,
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
            if (isToggleClass(className?.substringAfterLast('.'))) return true
            return !spokenText().isNullOrBlank() || !contentDescription.isNullOrBlank()
        }

        companion object {
            fun from(node: AccessibilityNodeInfo): NodeSnapshot {
                val bounds = Rect()
                node.getBoundsInScreen(bounds)
                val collection = node.collectionInfo
                val actions = node.actionList.orEmpty()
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
                    isSelected = node.isSelected,
                    isVisibleToUser = node.isVisibleToUser,
                    left = bounds.left,
                    top = bounds.top,
                    right = bounds.right,
                    bottom = bounds.bottom,
                    collectionRows = collection?.rowCount,
                    collectionCols = collection?.columnCount,
                    collectionHierarchical = collection?.isHierarchical == true,
                    canScrollDown = actions.any {
                        it.id == AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_DOWN.id
                    },
                    canScrollUp = actions.any {
                        it.id == AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_UP.id
                    },
                    canScrollLeft = actions.any {
                        it.id == AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_LEFT.id
                    },
                    canScrollRight = actions.any {
                        it.id == AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_RIGHT.id
                    },
                    canScrollForward = actions.any {
                        it.id == AccessibilityNodeInfo.ACTION_SCROLL_FORWARD ||
                            it.id == AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD.id
                    },
                    canScrollBackward = actions.any {
                        it.id == AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD ||
                            it.id == AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD.id
                    },
                )
            }
        }
    }

    companion object {
        private val GENERIC_CONTROL_LABELS = setOf(
            "включено", "выключено", "вкл", "выкл",
            "on", "off", "enabled", "disabled",
            "будильник", "alarm", "alarms",
            "удалить", "delete", "remove",
            "редактировать", "edit",
            "ещё", "more", "меню", "menu",
            "options", "overflow",
        )

        private val TOGGLE_CLASS_SUFFIXES = setOf(
            "Switch",
            "CheckBox",
            "ToggleButton",
            "CompoundButton",
            "SlidingButton",
            "SwitchCompat",
        )

        private val LIST_CONTAINER_SUFFIXES = setOf(
            "RecyclerView",
            "ListView",
            "AbsListView",
            "ScrollView",
            "NestedScrollView",
        )

        fun isGenericControlLabel(label: String): Boolean {
            val n = label.trim().lowercase()
            if (n.isEmpty()) return true
            return n in GENERIC_CONTROL_LABELS
        }

        fun isToggleClass(cls: String?): Boolean {
            val simple = cls?.substringAfterLast('.')?.trim().orEmpty()
            if (simple.isEmpty()) return false
            return simple in TOGGLE_CLASS_SUFFIXES ||
                simple.endsWith("Switch") ||
                simple.endsWith("CheckBox") ||
                simple.endsWith("ToggleButton") ||
                simple.endsWith("SlidingButton")
        }

        fun isListContainerClass(className: String?): Boolean {
            val simple = className?.substringAfterLast('.')?.trim().orEmpty()
            if (simple.isEmpty()) return false
            return simple in LIST_CONTAINER_SUFFIXES
        }

        /**
         * Picks a vertical scroll target for scroll-without-node.
         * Prefers the innermost vertical list; excludes horizontal pagers/tab strips.
         */
        fun largestScrollableNodeId(
            nodes: List<DistilledNode>,
            excludedIds: Set<Int> = emptySet(),
        ): Int? =
            ScrollTargetPolicy.selectVerticalTarget(
                candidates = ScrollTargetPolicy.fromDistilled(nodes),
                excludedIds = excludedIds,
                direction = ScrollTargetPolicy.Direction.DOWN,
            )?.id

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
