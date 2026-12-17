package ru.vox.feature.a11y

import android.view.accessibility.AccessibilityNodeInfo
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

/**
 * Compresses an [AccessibilityNodeInfo] tree into a compact numbered JSON list
 * of visible interactive / text nodes suitable for small LLMs.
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
    )

    fun distill(root: AccessibilityNodeInfo?): String {
        val nodes = distillNodes(root)
        return json.encodeToString(nodes)
    }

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
                DistilledNode(
                    id = index + 1,
                    text = snap.text?.take(maxTextLength)?.ifBlank { null },
                    desc = snap.contentDescription?.take(maxTextLength)?.ifBlank { null },
                    cls = snap.className?.substringAfterLast('.')?.ifBlank { null },
                    viewId = snap.viewIdResourceName?.substringAfterLast('/')?.ifBlank { null },
                    clickable = snap.isClickable,
                    editable = snap.isEditable,
                    scrollable = snap.isScrollable,
                    checked = snap.isCheckable.takeIf { it }?.let { snap.isChecked },
                    packageName = snap.packageName,
                )
            }
            .toList()
    }

    private fun walk(node: AccessibilityNodeInfo, out: MutableList<DistilledNode>) {
        if (out.size >= maxNodes) return
        val snap = NodeSnapshot.from(node)
        if (snap.isRelevant()) {
            out += DistilledNode(
                id = out.size + 1,
                text = snap.text?.take(maxTextLength)?.ifBlank { null },
                desc = snap.contentDescription?.take(maxTextLength)?.ifBlank { null },
                cls = snap.className?.substringAfterLast('.')?.ifBlank { null },
                viewId = snap.viewIdResourceName?.substringAfterLast('/')?.ifBlank { null },
                clickable = snap.isClickable,
                editable = snap.isEditable,
                scrollable = snap.isScrollable,
                checked = snap.isCheckable.takeIf { it }?.let { snap.isChecked },
                packageName = snap.packageName,
            )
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
        val className: String? = null,
        val viewIdResourceName: String? = null,
        val packageName: String? = null,
        val isClickable: Boolean = false,
        val isEditable: Boolean = false,
        val isScrollable: Boolean = false,
        val isCheckable: Boolean = false,
        val isChecked: Boolean = false,
        val isVisibleToUser: Boolean = true,
    ) {
        fun isRelevant(): Boolean {
            if (!isVisibleToUser) return false
            if (isClickable || isEditable || isScrollable || isCheckable) return true
            val hasText = !text.isNullOrBlank() || !contentDescription.isNullOrBlank()
            return hasText
        }

        companion object {
            fun from(node: AccessibilityNodeInfo): NodeSnapshot = NodeSnapshot(
                text = node.text?.toString(),
                contentDescription = node.contentDescription?.toString(),
                className = node.className?.toString(),
                viewIdResourceName = node.viewIdResourceName,
                packageName = node.packageName?.toString(),
                isClickable = node.isClickable,
                isEditable = node.isEditable,
                isScrollable = node.isScrollable,
                isCheckable = node.isCheckable,
                isChecked = node.isChecked,
                isVisibleToUser = node.isVisibleToUser,
            )
        }
    }
}
