package ru.vox.feature.a11y

import android.graphics.Rect
import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Compresses an [AccessibilityNodeInfo] tree into a compact numbered JSON list
 * of visible interactive / text nodes suitable for small LLMs.
 *
 * Optional screen bounds support geometric UI fallbacks (e.g. Telegram Send).
 */
class ScreenDistiller(
    private val maxNodes: Int = 80,
    private val maxTextLength: Int = 120,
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
    )

    fun distill(root: AccessibilityNodeInfo?): String = encode(distillNodes(root))

    fun encode(nodes: List<DistilledNode>): String = json.encodeToString(nodes)

    fun distillNodes(root: AccessibilityNodeInfo?): List<DistilledNode> {
        if (root == null) return emptyList()
        val result = mutableListOf<DistilledNode>()
        walk(root, result)
        return result
    }

    /**
     * Pure helper for unit tests — distill from already-extracted node snapshots.
     */
    fun distillFromSnapshots(snapshots: List<NodeSnapshot>): List<DistilledNode> {
        return snapshots
            .asSequence()
            .filter { it.isRelevant() }
            .take(maxNodes)
            .mapIndexed { index, snap ->
                toDistilled(index + 1, snap)
            }
            .toList()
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
}
