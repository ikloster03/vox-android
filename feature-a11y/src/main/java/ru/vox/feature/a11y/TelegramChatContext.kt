package ru.vox.feature.a11y

/**
 * Pure helpers: detect whether the distilled Telegram tree is already the target chat.
 */
object TelegramChatContext {

    /**
     * True when a non-editable title/header matches [chatQueries] and a message
     * composer (not search) is visible.
     */
    fun isAlreadyInTargetChat(
        nodes: List<ScreenDistiller.DistilledNode>,
        chatQueries: List<String>,
    ): Boolean {
        if (chatQueries.isEmpty() || nodes.isEmpty()) return false
        if (findMessageComposer(nodes) == null) return false
        return findMatchingChatTitle(nodes, chatQueries) != null
    }

    fun findMatchingChatTitle(
        nodes: List<ScreenDistiller.DistilledNode>,
        chatQueries: List<String>,
    ): ScreenDistiller.DistilledNode? {
        val lowered = chatQueries.map { normalize(it) }.filter { it.isNotEmpty() }
        if (lowered.isEmpty()) return null
        return nodes.firstOrNull { node ->
            if (node.editable) return@firstOrNull false
            val hay = normalize(listOfNotNull(node.text, node.desc).joinToString(" "))
            if (hay.isBlank()) return@firstOrNull false
            // Prefer short header-like labels over long message bubbles.
            if (hay.length > 80) return@firstOrNull false
            lowered.any { q -> titleMatches(hay, q) }
        }
    }

    fun findMessageComposer(
        nodes: List<ScreenDistiller.DistilledNode>,
    ): ScreenDistiller.DistilledNode? {
        val editable = nodes.filter { it.editable }
        val preferred = editable.firstOrNull { node ->
            val hay = listOfNotNull(node.text, node.desc, node.viewId).joinToString(" ")
            TelegramSendPlanner.looksLikeMessageField(hay)
        }
        if (preferred != null) return preferred
        return editable.lastOrNull { node ->
            val hay = listOfNotNull(node.text, node.desc, node.viewId).joinToString(" ")
            !TelegramSendPlanner.looksLikeSearchField(hay)
        }
    }

    /**
     * Screen looks navigable for Telegram automation: target chat already open,
     * chat row visible, or search affordance present.
     */
    fun isNavigableForChatOpen(
        nodes: List<ScreenDistiller.DistilledNode>,
        chatQueries: List<String>,
    ): Boolean {
        if (isAlreadyInTargetChat(nodes, chatQueries)) return true
        if (findSearchAffordance(nodes) != null) return true
        if (findChatRow(nodes, chatQueries) != null) return true
        // Main chat list usually has many rows; sparse modal trees are not navigable.
        val labeled = nodes.count { !it.text.isNullOrBlank() || !it.desc.isNullOrBlank() }
        return labeled >= MIN_LABELED_NODES_FOR_LIST
    }

    fun findSearchAffordance(
        nodes: List<ScreenDistiller.DistilledNode>,
    ): ScreenDistiller.DistilledNode? {
        nodes.firstOrNull { node ->
            if (!node.editable) return@firstOrNull false
            val hay = listOfNotNull(node.text, node.desc, node.viewId).joinToString(" ")
            TelegramSendPlanner.looksLikeSearchField(hay)
        }?.let { return it }

        return nodes.firstOrNull { node ->
            val hay = listOfNotNull(node.text, node.desc, node.viewId).joinToString(" ").lowercase()
            hay.contains("поиск") || hay.contains("search")
        }
    }

    fun findChatRow(
        nodes: List<ScreenDistiller.DistilledNode>,
        chatQueries: List<String>,
        excludeNodeId: Int? = null,
    ): ScreenDistiller.DistilledNode? {
        val lowered = chatQueries.map { normalize(it) }.filter { it.isNotEmpty() }
        if (lowered.isEmpty()) return null
        val matches = nodes.filter { candidate ->
            if (excludeNodeId != null && candidate.id == excludeNodeId) return@filter false
            if (candidate.editable) return@filter false
            val hay = normalize(listOfNotNull(candidate.text, candidate.desc).joinToString(" "))
            if (hay.isBlank()) return@filter false
            lowered.any { q -> titleMatches(hay, q) || hay.contains(q) }
        }
        if (matches.isEmpty()) return null
        return matches.firstOrNull { it.clickable } ?: matches.first()
    }

    private fun titleMatches(hay: String, query: String): Boolean {
        if (hay == query) return true
        if (hay.startsWith("$query,") || hay.startsWith("$query ")) return true
        // Exact-ish header: avoid matching long message bodies that merely contain the name.
        if (hay.contains(query) && hay.length <= query.length + 24) return true
        return false
    }

    private fun normalize(value: String): String =
        value.trim().lowercase().replace('ё', 'е')

    const val MIN_LABELED_NODES_FOR_LIST = 6
}
