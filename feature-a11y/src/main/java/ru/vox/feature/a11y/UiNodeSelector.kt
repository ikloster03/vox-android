package ru.vox.feature.a11y

/**
 * Semantic selector for distilled a11y nodes. Prefer over ephemeral distilled ids
 * when labels / viewIds are stable across scrolls and rematches.
 *
 * At least one identifying field (text / textContains / contentDesc / resourceId /
 * className) must be set when the selector is used for resolution.
 */
data class UiNodeSelector(
    val text: String? = null,
    val textContains: String? = null,
    val contentDesc: String? = null,
    val resourceId: String? = null,
    val className: String? = null,
    val clickableOnly: Boolean? = null,
    val index: Int = 0,
) {
    fun hasIdentifyingField(): Boolean =
        !text.isNullOrBlank() ||
            !textContains.isNullOrBlank() ||
            !contentDesc.isNullOrBlank() ||
            !resourceId.isNullOrBlank() ||
            !className.isNullOrBlank()

    companion object {
        fun fromFlat(
            text: String? = null,
            textContains: String? = null,
            contentDesc: String? = null,
            resourceId: String? = null,
            className: String? = null,
            clickableOnly: Boolean? = null,
            index: Int? = null,
        ): UiNodeSelector? {
            val selector = UiNodeSelector(
                text = text?.trim()?.ifBlank { null },
                textContains = textContains?.trim()?.ifBlank { null },
                contentDesc = contentDesc?.trim()?.ifBlank { null },
                resourceId = resourceId?.trim()?.ifBlank { null },
                className = className?.trim()?.ifBlank { null },
                clickableOnly = clickableOnly,
                index = (index ?: 0).coerceAtLeast(0),
            )
            return selector.takeIf { it.hasIdentifyingField() }
        }
    }
}

object UiNodeSelectorMatcher {
    fun matches(node: ScreenDistiller.DistilledNode, selector: UiNodeSelector): Boolean {
        if (!selector.hasIdentifyingField()) return false
        if (selector.clickableOnly == true && !node.clickable) return false

        selector.text?.let { want ->
            val have = node.text?.trim().orEmpty()
            if (!have.equals(want, ignoreCase = true)) return false
        }
        selector.textContains?.let { want ->
            val have = node.text?.trim().orEmpty()
            if (!have.contains(want, ignoreCase = true)) return false
        }
        selector.contentDesc?.let { want ->
            val have = node.desc?.trim().orEmpty()
            if (have.isEmpty()) return false
            val exact = have.equals(want, ignoreCase = true)
            val contains = have.contains(want, ignoreCase = true)
            if (!exact && !contains) return false
        }
        selector.resourceId?.let { want ->
            if (!resourceIdMatches(node.viewId, want)) return false
        }
        selector.className?.let { want ->
            if (!classNameMatches(node.cls, want)) return false
        }
        return true
    }

    fun find(
        nodes: List<ScreenDistiller.DistilledNode>,
        selector: UiNodeSelector,
    ): ScreenDistiller.DistilledNode? {
        if (!selector.hasIdentifyingField()) return null
        val matches = nodes.filter { matches(it, selector) }
        val idx = selector.index.coerceAtLeast(0)
        return matches.getOrNull(idx)
    }

    fun findAll(
        nodes: List<ScreenDistiller.DistilledNode>,
        selector: UiNodeSelector,
    ): List<ScreenDistiller.DistilledNode> {
        if (!selector.hasIdentifyingField()) return emptyList()
        return nodes.filter { matches(it, selector) }
    }

    fun resourceIdMatches(liveViewId: String?, want: String): Boolean {
        val live = liveViewId?.trim().orEmpty()
        if (live.isEmpty()) return false
        val needle = want.trim()
        if (needle.isEmpty()) return false
        if (live.equals(needle, ignoreCase = true)) return true
        // Distilled viewId is often the simple name after '/'.
        val liveSimple = live.substringAfterLast('/').substringAfterLast(':')
        val wantSimple = needle.substringAfterLast('/').substringAfterLast(':')
        if (liveSimple.equals(wantSimple, ignoreCase = true)) return true
        // Suffix match: "id/send_btn" vs "com.app:id/send_btn"
        return live.endsWith(needle, ignoreCase = true) ||
            live.endsWith("/$wantSimple", ignoreCase = true) ||
            live.endsWith(":$wantSimple", ignoreCase = true)
    }

    fun classNameMatches(liveCls: String?, want: String): Boolean {
        val live = liveCls?.trim().orEmpty()
        if (live.isEmpty()) return false
        val needle = want.trim()
        if (needle.isEmpty()) return false
        if (live.equals(needle, ignoreCase = true)) return true
        val liveSimple = live.substringAfterLast('.')
        val wantSimple = needle.substringAfterLast('.')
        return liveSimple.equals(wantSimple, ignoreCase = true) ||
            live.endsWith(needle, ignoreCase = true)
    }
}
