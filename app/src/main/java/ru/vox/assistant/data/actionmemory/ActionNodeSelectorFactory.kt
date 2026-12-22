package ru.vox.assistant.data.actionmemory

import ru.vox.assistant.data.ActionNodeSelector
import ru.vox.feature.a11y.ScreenDistiller

/**
 * Builds stable [ActionNodeSelector] values from a matched distilled node.
 * Never stores ephemeral distilled ids.
 */
object ActionNodeSelectorFactory {
    private const val MAX_STATIC_TEXT = 40

    fun fromDistilled(
        node: ScreenDistiller.DistilledNode,
        action: String,
        typedText: String? = null,
    ): ActionNodeSelector {
        val typed = typedText?.trim().orEmpty()
        val staticText = when {
            action.equals("set_text", ignoreCase = true) -> null
            else -> sanitizeStaticText(node.text, typed)
        }
        return ActionNodeSelector(
            packageName = node.packageName?.trim()?.ifBlank { null },
            viewId = node.viewId?.trim()?.ifBlank { null },
            cls = node.cls?.trim()?.ifBlank { null },
            desc = node.desc?.trim()?.ifBlank { null },
            staticText = staticText,
            clickable = node.clickable,
            editable = node.editable,
            scrollable = node.scrollable,
            bounds = boundsString(node.left, node.top, node.right, node.bottom),
        )
    }

    fun toDistilledTarget(selector: ActionNodeSelector): ScreenDistiller.DistilledNode {
        val bounds = parseBounds(selector.bounds)
        return ScreenDistiller.DistilledNode(
            id = -1,
            text = selector.staticText,
            desc = selector.desc,
            cls = selector.cls,
            viewId = selector.viewId,
            clickable = selector.clickable ?: false,
            editable = selector.editable ?: false,
            scrollable = selector.scrollable ?: false,
            packageName = selector.packageName,
            left = bounds?.get(0),
            top = bounds?.get(1),
            right = bounds?.get(2),
            bottom = bounds?.get(3),
        )
    }

    fun boundsString(left: Int?, top: Int?, right: Int?, bottom: Int?): String? {
        if (left == null || top == null || right == null || bottom == null) return null
        if (right <= left || bottom <= top) return null
        return "$left,$top,$right,$bottom"
    }

    fun parseBounds(raw: String?): IntArray? {
        val parts = raw?.split(',')?.map { it.trim() } ?: return null
        if (parts.size != 4) return null
        val nums = parts.map { it.toIntOrNull() ?: return null }
        return intArrayOf(nums[0], nums[1], nums[2], nums[3])
    }

    /**
     * Keep short control labels; drop typed user content and long dynamic message bodies.
     */
    fun sanitizeStaticText(text: String?, typedText: String): String? {
        val value = text?.trim()?.ifBlank { null } ?: return null
        if (typedText.isNotEmpty() && value.equals(typedText, ignoreCase = true)) return null
        if (value.length > MAX_STATIC_TEXT) return null
        // Likely chat/message body rather than a button label.
        if (value.count { it == ' ' || it == '\n' } >= 6) return null
        return value
    }
}
