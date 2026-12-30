package ru.vox.feature.a11y

/**
 * Pure policy for locating Telegram's Send control after the composer has text.
 *
 * Priority: label / `viewId` (`отправить`, `send`, …) → geometric fallback to the
 * rightmost eligible control of a non-empty message [EditText] on the same row.
 * Attach / media / mic / voice / emoji controls are never treated as Send.
 */
object TelegramSendButtonFinder {

    const val POLL_INTERVAL_MS = 180L
    /** Telegram animates mic→plane; allow up to ~2s for Send to appear. */
    const val POLL_TIMEOUT_MS = 2000L

    /** Vertical slack when matching the composer row (px). */
    const val ROW_VERTICAL_TOLERANCE_PX = 96

    /** Allow slight overlap with EditText right edge (px). */
    const val LEFT_OVERLAP_TOLERANCE_PX = 32

    enum class MatchMethod {
        DESC,
        VIEW_ID,
        BOUNDS,
    }

    data class Match(
        val nodeId: Int,
        val method: MatchMethod,
        val left: Int = 0,
        val top: Int = 0,
        val right: Int = 0,
        val bottom: Int = 0,
    ) {
        val hasBounds: Boolean
            get() = SemanticClickHelper.isValidTapBounds(left, top, right, bottom)
    }

    /**
     * Minimal on-screen node view for unit tests (no Android framework types).
     */
    data class NodeView(
        val id: Int,
        val text: String? = null,
        val desc: String? = null,
        val cls: String? = null,
        val viewId: String? = null,
        val clickable: Boolean = false,
        val editable: Boolean = false,
        val left: Int = 0,
        val top: Int = 0,
        val right: Int = 0,
        val bottom: Int = 0,
    ) {
        val centerY: Int get() = (top + bottom) / 2
        val width: Int get() = (right - left).coerceAtLeast(0)
        val height: Int get() = (bottom - top).coerceAtLeast(0)
        val hasBounds: Boolean get() = width > 0 && height > 0

        fun labelHaystack(): String =
            listOfNotNull(text, desc, viewId).joinToString(" ")
    }

    fun fromDistilled(nodes: List<ScreenDistiller.DistilledNode>): List<NodeView> =
        nodes.map { node ->
            NodeView(
                id = node.id,
                text = node.text,
                desc = node.desc,
                cls = node.cls,
                viewId = node.viewId,
                clickable = node.clickable,
                editable = node.editable,
                left = node.left ?: 0,
                top = node.top ?: 0,
                right = node.right ?: 0,
                bottom = node.bottom ?: 0,
            )
        }

    fun looksLikeSendLabel(hay: String): Boolean {
        val h = hay.lowercase().trim()
        if (h.isBlank()) return false
        if (looksLikeNonSendControl(h)) return false
        if (h.contains("отправить")) return true
        // English a11y labels / resource ids: "Send", "Send message", chat_send, btn_send…
        if (h == "send" || h.startsWith("send ") || h.startsWith("send_") || h.startsWith("sendmessage")) {
            return true
        }
        if (h.contains("send message") || h.contains("send_message") || h.contains("chat_send") ||
            h.contains("btn_send") || h.endsWith("_send") || h.endsWith("/send")
        ) {
            return true
        }
        // Whole-word "send" (avoid matching unrelated substrings when possible).
        return Regex("""(^|[^a-z0-9_])send([^a-z0-9_]|$)""").containsMatchIn(h)
    }

    /**
     * Attach / media / mic / voice / emoji / sticker — never click these as Send.
     */
    fun looksLikeNonSendControl(hay: String): Boolean {
        val h = hay.lowercase().trim()
        if (h.isBlank()) return false
        val needles = listOf(
            "прикреп",
            "attach",
            "media",
            "медиа",
            "файл",
            "file",
            "галере",
            "gallery",
            "камер",
            "camera",
            "голос",
            "voice",
            "записать",
            "record",
            "микрофон",
            "microphone",
            "mic",
            "эмодз",
            "emoji",
            "стикер",
            "sticker",
            "gif",
        )
        return needles.any { h.contains(it) }
    }

    fun find(nodes: List<NodeView>): Match? {
        val eligible = nodes.filterNot { looksLikeNonSendControl(it.labelHaystack()) }

        // Prefer a Send label on the composer row when a composer exists.
        val edit = messageComposer(nodes)
        val rowEligible = if (edit != null) {
            val row = composerRowCandidates(eligible, edit, excludeNonSend = false)
            if (row.isNotEmpty()) row else eligible
        } else {
            eligible
        }

        val byLabel = rowEligible.firstOrNull { node ->
            looksLikeSendLabel(listOfNotNull(node.text, node.desc).joinToString(" "))
        } ?: eligible.firstOrNull { node ->
            looksLikeSendLabel(listOfNotNull(node.text, node.desc).joinToString(" "))
        }
        if (byLabel != null) {
            return matchOf(byLabel, MatchMethod.DESC)
        }

        val byViewId = rowEligible.firstOrNull { node ->
            looksLikeSendLabel(node.viewId.orEmpty())
        } ?: eligible.firstOrNull { node ->
            looksLikeSendLabel(node.viewId.orEmpty())
        }
        if (byViewId != null) {
            return matchOf(byViewId, MatchMethod.VIEW_ID)
        }

        return findByBounds(nodes)
    }

    fun findByBounds(nodes: List<NodeView>): Match? {
        val edit = messageComposer(nodes) ?: return null
        val candidates = composerRowCandidates(nodes, edit, excludeNonSend = true)
        // Rightmost eligible control — Send sits at the trailing edge of the bar;
        // Attach/paperclip (when still on the row) is excluded above.
        val best = candidates
            .sortedWith(
                compareByDescending<NodeView> { it.left }
                    .thenByDescending { it.clickable }
                    .thenByDescending { isLikelyIconClass(it.cls) },
            )
            .firstOrNull()
        return best?.let { matchOf(it, MatchMethod.BOUNDS) }
    }

    private fun matchOf(node: NodeView, method: MatchMethod): Match =
        Match(
            nodeId = node.id,
            method = method,
            left = node.left,
            top = node.top,
            right = node.right,
            bottom = node.bottom,
        )

    fun messageComposer(nodes: List<NodeView>): NodeView? {
        val editable = nodes.filter { it.editable && it.hasBounds }
        val withText = editable.filter { !it.text.isNullOrBlank() }
        // Bottom-most non-empty field is usually the message composer.
        return (withText.ifEmpty { editable }).maxByOrNull { it.bottom }
    }

    fun composerRowCandidates(
        nodes: List<NodeView>,
        edit: NodeView,
        excludeNonSend: Boolean = true,
    ): List<NodeView> {
        val rowTop = edit.top - ROW_VERTICAL_TOLERANCE_PX
        val rowBottom = edit.bottom + ROW_VERTICAL_TOLERANCE_PX
        return nodes.filter { candidate ->
            if (candidate.id == edit.id) return@filter false
            if (candidate.editable) return@filter false
            if (!candidate.hasBounds) return@filter false
            if (excludeNonSend && looksLikeNonSendControl(candidate.labelHaystack())) {
                return@filter false
            }
            val cy = candidate.centerY
            if (cy < rowTop || cy > rowBottom) return@filter false
            if (candidate.left < edit.right - LEFT_OVERLAP_TOLERANCE_PX) return@filter false
            candidate.clickable || isLikelyIconClass(candidate.cls)
        }
    }

    fun isLikelyIconClass(cls: String?): Boolean {
        if (cls.isNullOrBlank()) return false
        val simple = cls.substringAfterLast('.')
        return simple.equals("ImageView", ignoreCase = true) ||
            simple.equals("ImageButton", ignoreCase = true) ||
            simple.equals("FrameLayout", ignoreCase = true) ||
            simple.equals("View", ignoreCase = true) ||
            simple.equals("AppCompatImageView", ignoreCase = true) ||
            simple.equals("AppCompatImageButton", ignoreCase = true)
    }

    /** Short dump for diagnostics when Send was not found. */
    fun rowDiagnostics(nodes: List<NodeView>, limit: Int = 5): String {
        val edit = messageComposer(nodes)
        val row = if (edit != null) {
            composerRowCandidates(nodes, edit, excludeNonSend = false).ifEmpty {
                nodes.filter {
                    it.hasBounds &&
                        it.centerY in (edit.top - ROW_VERTICAL_TOLERANCE_PX)..(edit.bottom + ROW_VERTICAL_TOLERANCE_PX)
                }
            }
        } else {
            nodes.filter { it.clickable || it.editable }
        }
        return row.take(limit).joinToString("; ") { node ->
            "id=${node.id} cls=${node.cls ?: "?"} desc=${node.desc ?: "—"} " +
                "clickable=${node.clickable} bounds=[${node.left},${node.top},${node.right},${node.bottom}]"
        }.ifBlank { "(no row candidates)" }
    }
}
