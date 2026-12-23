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
            checkable = node.checked?.let { true },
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
            checked = selector.checkable?.let { false },
            packageName = selector.packageName,
            left = bounds?.get(0),
            top = bounds?.get(1),
            right = bounds?.get(2),
            bottom = bounds?.get(3),
        )
    }

    /**
     * Builds a stable rowContext for list/toggle clicks (literal tokens and/or `{time}`).
     */
    fun rowContextFor(
        node: ScreenDistiller.DistilledNode,
        userQuery: String,
        slots: List<ru.vox.assistant.data.ActionRecipeSlot>,
    ): String? {
        val raw = node.row?.trim()?.takeIf { it.isNotEmpty() }
        val needs = node.checked != null ||
            ScreenDistiller.isToggleClass(node.cls) ||
            (!raw.isNullOrBlank()) ||
            ScreenDistiller.isGenericControlLabel(
                (node.text ?: node.desc).orEmpty(),
            )
        if (!needs) return null
        val source = raw ?: return null
        var result = source
        for (slot in slots) {
            val example = slot.example?.trim().orEmpty()
            if (example.isEmpty()) continue
            if (result.contains(example, ignoreCase = true)) {
                result = result.replace(example, "{${slot.name}}", ignoreCase = true)
            }
        }
        // Prefer clock times from the user query when present in the row.
        val timeInQuery = TIME_IN_TEXT.find(userQuery)?.value
        if (timeInQuery != null && source.contains(timeInQuery, ignoreCase = true)) {
            if (!result.contains("{time}")) {
                result = result.replace(timeInQuery, "{time}", ignoreCase = true)
            }
        }
        return result.take(80).ifBlank { source.take(80) }
    }

    private val TIME_IN_TEXT = Regex("""\b([01]?\d|2[0-3]):([0-5]\d)\b""")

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
