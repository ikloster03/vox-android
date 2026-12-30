package ru.vox.feature.a11y

/**
 * Pure helpers: detect whether the distilled Telegram tree is already the target
 * chat with **unique** recipient evidence (header / result-row), never a
 * transcript bubble alone.
 */
object TelegramChatContext {

    enum class RecipientStatus {
        /** Exactly one header or result-row matches the intended chat. */
        UNIQUE,
        /** Two or more distinct chats/rows match. */
        AMBIGUOUS,
        /** Name appears only in a transcript/bubble, not as header/row. */
        BUBBLE_ONLY,
        /** Open chat header is a different unique identity. */
        MISMATCH,
        /** Click/rematch bounds no longer bind to the resolved chat. */
        STALE_CLICK,
        /** No usable identity (hidden header, foreign app, empty tree). */
        MISSING,
    }

    enum class EvidenceRole {
        HEADER,
        RESULT_ROW,
        TRANSCRIPT,
    }

    data class RecipientEvidence(
        val status: RecipientStatus,
        val matchedNode: ScreenDistiller.DistilledNode? = null,
        val matchCount: Int = 0,
        val role: EvidenceRole? = null,
        /** Privacy-safe: ids / classes / sizes — never names or message text. */
        val diagnostics: String = "",
    ) {
        /** Type/Send only with a unique open-chat header — never a list row alone. */
        val allowsTypeOrSend: Boolean
            get() = status == RecipientStatus.UNIQUE && role == EvidenceRole.HEADER
    }

    data class ChatRowResolution(
        val status: RecipientStatus,
        val node: ScreenDistiller.DistilledNode? = null,
        val matchCount: Int = 0,
        val diagnostics: String = "",
    )

    /**
     * True when a unique non-editable **header** matches [chatQueries] and a
     * message composer (not search) is visible. Bubble-only matches do not count.
     */
    fun isAlreadyInTargetChat(
        nodes: List<ScreenDistiller.DistilledNode>,
        chatQueries: List<String>,
    ): Boolean {
        if (chatQueries.isEmpty() || nodes.isEmpty()) return false
        if (findMessageComposer(nodes) == null) return false
        return evaluateRecipient(nodes, chatQueries).allowsTypeOrSend
    }

    fun shouldAttemptSend(
        nodes: List<ScreenDistiller.DistilledNode>,
        chatQueries: List<String>,
    ): Boolean = evaluateRecipient(nodes, chatQueries).allowsTypeOrSend

    /**
     * Unique header evidence for the open chat, or null when missing/ambiguous/
     * bubble-only. Prefer this over scanning all short labels.
     */
    fun findMatchingChatTitle(
        nodes: List<ScreenDistiller.DistilledNode>,
        chatQueries: List<String>,
    ): ScreenDistiller.DistilledNode? {
        val evidence = evaluateRecipient(nodes, chatQueries)
        if (evidence.status != RecipientStatus.UNIQUE) return null
        if (evidence.role != EvidenceRole.HEADER && evidence.role != EvidenceRole.RESULT_ROW) {
            return null
        }
        return evidence.matchedNode
    }

    fun evaluateRecipient(
        nodes: List<ScreenDistiller.DistilledNode>,
        chatQueries: List<String>,
    ): RecipientEvidence {
        val lowered = chatQueries.map { normalize(it) }.filter { it.isNotEmpty() }
        if (lowered.isEmpty() || nodes.isEmpty()) {
            return RecipientEvidence(
                status = RecipientStatus.MISSING,
                diagnostics = privacySafeDiagnostics(nodes, emptyList(), "empty_query_or_nodes"),
            )
        }
        if (looksLikeForeignApp(nodes)) {
            return RecipientEvidence(
                status = RecipientStatus.MISSING,
                diagnostics = privacySafeDiagnostics(nodes, emptyList(), "foreign_app"),
            )
        }

        val composer = findMessageComposer(nodes)
        if (composer != null) {
            return evaluateOpenChat(nodes, lowered, composer)
        }
        return evaluateListOrSearch(nodes, lowered)
    }

    /**
     * Unique exact chat/search row for navigation. Ambiguous or partial-only
     * matches return null node (fail closed — never guess).
     */
    fun resolveUniqueChatRow(
        nodes: List<ScreenDistiller.DistilledNode>,
        chatQueries: List<String>,
        excludeNodeId: Int? = null,
    ): ChatRowResolution? {
        val lowered = chatQueries.map { normalize(it) }.filter { it.isNotEmpty() }
        if (lowered.isEmpty()) return null
        val exact = nodes.filter { candidate ->
            if (excludeNodeId != null && candidate.id == excludeNodeId) return@filter false
            if (candidate.editable) return@filter false
            val hay = labelOf(candidate) ?: return@filter false
            lowered.any { q -> exactTitleMatch(hay, q) }
        }
        // Two separate rows with the same display name (e.g. two «Мама») are
        // ambiguous — do not collapse by label.
        val distinctRows = exact.distinctBy { rowKey(it) }
        val diagnostics = privacySafeDiagnostics(nodes, exact, "chat_row")
        return when {
            distinctRows.isEmpty() -> ChatRowResolution(
                status = RecipientStatus.MISSING,
                matchCount = 0,
                diagnostics = diagnostics,
            )
            distinctRows.size > 1 -> ChatRowResolution(
                status = RecipientStatus.AMBIGUOUS,
                matchCount = distinctRows.size,
                diagnostics = diagnostics,
            )
            else -> {
                val chosen = distinctRows.first()
                val clickable = exact.firstOrNull {
                    it.clickable && rowKey(it) == rowKey(chosen)
                } ?: chosen
                ChatRowResolution(
                    status = RecipientStatus.UNIQUE,
                    node = clickable,
                    matchCount = 1,
                    diagnostics = diagnostics,
                )
            }
        }
    }

    /**
     * After a row click or navigation, confirm the open window still binds to
     * the resolved chat (not recycled bounds / different header).
     */
    fun rematchResolvedChat(
        nodes: List<ScreenDistiller.DistilledNode>,
        expectedQueries: List<String>,
        previous: ScreenDistiller.DistilledNode,
    ): RecipientEvidence {
        val open = evaluateRecipient(nodes, expectedQueries)
        if (open.allowsTypeOrSend) return open

        val sameBoundsDifferentLabel = nodes.any { live ->
            boundsEqual(live, previous) &&
                normalize(labelOf(live).orEmpty()) != normalize(labelOf(previous).orEmpty())
        }
        if (sameBoundsDifferentLabel) {
            return RecipientEvidence(
                status = RecipientStatus.STALE_CLICK,
                matchCount = 0,
                diagnostics = privacySafeDiagnostics(nodes, listOf(previous), "stale_click_bounds"),
            )
        }
        return open.copy(
            diagnostics = privacySafeDiagnostics(
                nodes,
                listOfNotNull(open.matchedNode, previous),
                "rematch_${open.status.name.lowercase()}",
            ),
        )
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
     * unique chat row visible, or search affordance present.
     */
    fun isNavigableForChatOpen(
        nodes: List<ScreenDistiller.DistilledNode>,
        chatQueries: List<String>,
    ): Boolean {
        if (isAlreadyInTargetChat(nodes, chatQueries)) return true
        if (findSearchAffordance(nodes) != null) return true
        val row = resolveUniqueChatRow(nodes, chatQueries)
        if (row?.status == RecipientStatus.UNIQUE) return true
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

    /**
     * Legacy helper: unique exact clickable row, or null when ambiguous/missing.
     * Prefer [resolveUniqueChatRow] for status.
     */
    fun findChatRow(
        nodes: List<ScreenDistiller.DistilledNode>,
        chatQueries: List<String>,
        excludeNodeId: Int? = null,
    ): ScreenDistiller.DistilledNode? {
        val resolved = resolveUniqueChatRow(nodes, chatQueries, excludeNodeId) ?: return null
        return resolved.node.takeIf { resolved.status == RecipientStatus.UNIQUE }
    }

    fun privacySafeDiagnostics(
        nodes: List<ScreenDistiller.DistilledNode>,
        focus: List<ScreenDistiller.DistilledNode>,
        reason: String,
    ): String {
        val focusPart = focus.joinToString(",") { n ->
            buildString {
                append("id=").append(n.id)
                n.cls?.let { append(" cls=").append(it.substringAfterLast('.')) }
                n.viewId?.let { append(" vid=").append(it) }
                val w = widthOf(n)
                val h = heightOf(n)
                if (w != null && h != null) append(" size=").append(w).append('x').append(h)
                n.top?.let { append(" top=").append(it) }
            }
        }.ifBlank { "-" }
        return "reason=$reason nodes=${nodes.size} focus=[$focusPart]"
    }

    // region internals

    private fun evaluateOpenChat(
        nodes: List<ScreenDistiller.DistilledNode>,
        lowered: List<String>,
        composer: ScreenDistiller.DistilledNode,
    ): RecipientEvidence {
        val headers = headerCandidates(nodes, composer)
        val exactHeaders = headers.filter { node ->
            val hay = labelOf(node) ?: return@filter false
            lowered.any { q -> exactTitleMatch(hay, q) }
        }
        val distinctHeaders = exactHeaders.distinctBy { normalize(labelOf(it).orEmpty()) }
        when {
            distinctHeaders.size == 1 -> {
                val node = distinctHeaders.first()
                return RecipientEvidence(
                    status = RecipientStatus.UNIQUE,
                    matchedNode = node,
                    matchCount = 1,
                    role = EvidenceRole.HEADER,
                    diagnostics = privacySafeDiagnostics(nodes, listOf(node), "unique_header"),
                )
            }
            distinctHeaders.size > 1 -> {
                return RecipientEvidence(
                    status = RecipientStatus.AMBIGUOUS,
                    matchCount = distinctHeaders.size,
                    role = EvidenceRole.HEADER,
                    diagnostics = privacySafeDiagnostics(nodes, distinctHeaders, "ambiguous_header"),
                )
            }
        }

        val otherHeaders = headers.filter { node ->
            val hay = labelOf(node) ?: return@filter false
            !isChromeLabel(hay) && hay.length <= HEADER_MAX_LEN
        }
        val transcriptHits = transcriptMatches(nodes, composer, headers, lowered)
        if (transcriptHits.isNotEmpty()) {
            // Name only in a bubble while another (or no) header owns the composer.
            return RecipientEvidence(
                status = RecipientStatus.BUBBLE_ONLY,
                matchCount = transcriptHits.size,
                role = EvidenceRole.TRANSCRIPT,
                diagnostics = privacySafeDiagnostics(nodes, transcriptHits.take(3), "bubble_only"),
            )
        }

        if (otherHeaders.isNotEmpty()) {
            // Visible header exists but does not match the intended chat.
            return RecipientEvidence(
                status = RecipientStatus.MISMATCH,
                matchedNode = otherHeaders.first(),
                matchCount = 0,
                role = EvidenceRole.HEADER,
                diagnostics = privacySafeDiagnostics(nodes, otherHeaders.take(2), "header_mismatch"),
            )
        }

        return RecipientEvidence(
            status = RecipientStatus.MISSING,
            diagnostics = privacySafeDiagnostics(nodes, emptyList(), "header_missing"),
        )
    }

    private fun evaluateListOrSearch(
        nodes: List<ScreenDistiller.DistilledNode>,
        lowered: List<String>,
    ): RecipientEvidence {
        // Queries are already normalized; resolveUniqueChatRow normalizes again safely.
        val row = resolveUniqueChatRow(nodes, lowered)
        return when (row?.status) {
            RecipientStatus.UNIQUE -> RecipientEvidence(
                status = RecipientStatus.UNIQUE,
                matchedNode = row.node,
                matchCount = 1,
                role = EvidenceRole.RESULT_ROW,
                diagnostics = row.diagnostics,
            )
            RecipientStatus.AMBIGUOUS -> RecipientEvidence(
                status = RecipientStatus.AMBIGUOUS,
                matchCount = row.matchCount,
                role = EvidenceRole.RESULT_ROW,
                diagnostics = row.diagnostics,
            )
            else -> {
                // Partial / contains-only hits (e.g. «Мама Нади» for «Мама») — do not guess.
                val loose = nodes.filter { candidate ->
                    if (candidate.editable) return@filter false
                    val hay = labelOf(candidate) ?: return@filter false
                    lowered.any { q -> hay.contains(q) && !exactTitleMatch(hay, q) }
                }
                if (loose.isNotEmpty()) {
                    RecipientEvidence(
                        status = RecipientStatus.MISSING,
                        matchCount = loose.size,
                        role = EvidenceRole.RESULT_ROW,
                        diagnostics = privacySafeDiagnostics(nodes, loose.take(3), "partial_name_only"),
                    )
                } else {
                    RecipientEvidence(
                        status = RecipientStatus.MISSING,
                        diagnostics = privacySafeDiagnostics(nodes, emptyList(), "no_row"),
                    )
                }
            }
        }
    }

    /**
     * Header-like nodes: top band when bounds exist; otherwise early tree nodes
     * before the composer, excluding chrome.
     */
    private fun headerCandidates(
        nodes: List<ScreenDistiller.DistilledNode>,
        composer: ScreenDistiller.DistilledNode,
    ): List<ScreenDistiller.DistilledNode> {
        // Top coordinate alone is enough for the action-bar band (bottom often
        // missing in sparse fixtures / OEM trees).
        val withTops = nodes.filter { it.top != null && !it.editable }
        if (withTops.isNotEmpty()) {
            val minTop = withTops.minOf { it.top!! }
            // Prefer a tight absolute band under the topmost node so mid-list
            // bubbles are not treated as titles (layout unknown → fail closed).
            val bandBottom = minTop + HEADER_BAND_PX
            val composerTop = composer.top
            val inBand = withTops.filter { node ->
                val top = node.top!!
                if (composerTop != null && top >= composerTop) return@filter false
                if (top > bandBottom && !looksLikeTitleViewId(node.viewId)) return@filter false
                val hay = labelOf(node) ?: return@filter false
                if (isChromeLabel(hay)) return@filter false
                if (hay.length > HEADER_MAX_LEN) return@filter false
                true
            }
            if (inBand.isNotEmpty()) return inBand
            // Fallback: only the topmost title-like label — never later bubbles.
            return withTops
                .filter { node ->
                    val top = node.top!!
                    if (composerTop != null && top >= composerTop) return@filter false
                    val hay = labelOf(node) ?: return@filter false
                    !isChromeLabel(hay) && hay.length <= HEADER_MAX_LEN
                }
                .sortedBy { it.top!! }
                .take(1)
        }

        // No coordinates: first short non-chrome label before the composer only.
        val composerIndex = nodes.indexOfFirst { it.id == composer.id }.takeIf { it >= 0 } ?: nodes.size
        return nodes.take(composerIndex).filter { node ->
            if (node.editable) return@filter false
            val hay = labelOf(node) ?: return@filter false
            if (isChromeLabel(hay)) return@filter false
            if (hay.length > HEADER_MAX_LEN) return@filter false
            true
        }.take(1)
    }

    private fun transcriptMatches(
        nodes: List<ScreenDistiller.DistilledNode>,
        composer: ScreenDistiller.DistilledNode,
        headers: List<ScreenDistiller.DistilledNode>,
        lowered: List<String>,
    ): List<ScreenDistiller.DistilledNode> {
        val headerIds = headers.map { it.id }.toSet()
        return nodes.filter { node ->
            if (node.editable) return@filter false
            if (node.id in headerIds) return@filter false
            if (node.id == composer.id) return@filter false
            val hay = labelOf(node) ?: return@filter false
            if (isChromeLabel(hay)) return@filter false
            // Exact short bubble equal to the query (the failure mode we fix).
            lowered.any { q -> hay == q || (hay.contains(q) && hay.length <= q.length + 24) }
        }
    }

    private fun looksLikeForeignApp(nodes: List<ScreenDistiller.DistilledNode>): Boolean {
        val pkgs = nodes.mapNotNull { it.packageName?.trim()?.takeIf { p -> p.isNotEmpty() } }
            .distinct()
        if (pkgs.isEmpty()) return false
        return pkgs.none { pkg ->
            TelegramAdapter.TELEGRAM_PACKAGES.any { known ->
                pkg.equals(known, ignoreCase = true) || pkg.startsWith("$known.")
            }
        }
    }

    private fun exactTitleMatch(hay: String, query: String): Boolean {
        if (hay == query) return true
        // «Мама, в сети» / «Мама, was recently»
        if (hay.startsWith("$query,")) return true
        // Status suffix after the exact display name (not «Мама Нади»).
        val rest = hay.removePrefix(query).trim()
        if (rest.isEmpty()) return true
        if (!hay.startsWith(query)) return false
        // Require a separator boundary so «мама» does not match «маман».
        val boundary = hay.getOrNull(query.length)
        if (boundary != null && boundary.isLetterOrDigit()) return false
        return STATUS_SUFFIXES.any { suffix ->
            rest == suffix || rest.startsWith("$suffix ") || rest.startsWith(suffix)
        }
    }

    private fun labelOf(node: ScreenDistiller.DistilledNode): String? {
        val raw = listOfNotNull(node.text, node.desc).joinToString(" ").trim()
        if (raw.isEmpty()) return null
        return normalize(raw)
    }

    private fun normalize(value: String): String =
        value.trim().lowercase().replace('ё', 'е')

    private fun isChromeLabel(hay: String): Boolean =
        CHROME_LABELS.any { hay == it || hay.startsWith("$it ") }

    private fun looksLikeTitleViewId(viewId: String?): Boolean {
        val v = viewId?.lowercase() ?: return false
        return v.contains("title") || v.contains("action_bar") || v.contains("subtitle")
    }

    /** Stable-ish identity for list rows: bounds or id, not display name alone. */
    private fun rowKey(node: ScreenDistiller.DistilledNode): String {
        val bounds = listOfNotNull(node.left, node.top, node.right, node.bottom)
            .takeIf { it.size == 4 }
            ?.joinToString("x")
        if (bounds != null) return "b:$bounds"
        node.row?.trim()?.takeIf { it.isNotEmpty() }?.let { return "r:$it" }
        return "id:${node.id}"
    }

    private fun boundsEqual(
        a: ScreenDistiller.DistilledNode,
        b: ScreenDistiller.DistilledNode,
    ): Boolean {
        if (a.left == null || a.top == null || a.right == null || a.bottom == null) return false
        if (b.left == null || b.top == null || b.right == null || b.bottom == null) return false
        return a.left == b.left && a.top == b.top && a.right == b.right && a.bottom == b.bottom
    }

    private fun widthOf(n: ScreenDistiller.DistilledNode): Int? {
        val l = n.left ?: return null
        val r = n.right ?: return null
        return (r - l).takeIf { it >= 0 }
    }

    private fun heightOf(n: ScreenDistiller.DistilledNode): Int? {
        val t = n.top ?: return null
        val b = n.bottom ?: return null
        return (b - t).takeIf { it >= 0 }
    }

    // endregion

    const val MIN_LABELED_NODES_FOR_LIST = 6
    private const val HEADER_MAX_LEN = 80
    /** Pixels below the topmost node treated as action-bar / title band. */
    private const val HEADER_BAND_PX = 160

    private val STATUS_SUFFIXES = listOf(
        "в сети",
        "online",
        "был",
        "была",
        "был(а)",
        "was recently",
        "last seen",
        "печатает",
        "typing",
        "записывает",
        "recording",
    )

    private val CHROME_LABELS = listOf(
        "назад",
        "back",
        "поиск",
        "search",
        "меню",
        "menu",
        "ещё",
        "more",
        "mute",
        "без звука",
        "вызвать",
        "call",
        "видео",
        "video",
    )
}
