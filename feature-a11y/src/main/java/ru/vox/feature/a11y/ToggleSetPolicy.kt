package ru.vox.feature.a11y

/**
 * Pure idempotent toggle / ensure_checked policy: click only when the live
 * checked state differs from [desired], then verify after settle.
 */
object ToggleSetPolicy {

    data class Decision(
        val shouldClick: Boolean,
        val before: Boolean?,
        val desired: Boolean,
        val reason: String,
    )

    data class Result(
        val before: Boolean?,
        val after: Boolean?,
        val desired: Boolean,
        val clicked: Boolean,
        val verified: Boolean,
        val message: String,
    )

    /**
     * Resolve checked from distilled node: prefer explicit [ScreenDistiller.DistilledNode.checked],
     * else infer from On/Off labels in text/desc/row.
     */
    fun resolveChecked(node: ScreenDistiller.DistilledNode?): Boolean? {
        if (node == null) return null
        node.checked?.let { return it }
        return inferCheckedFromLabels(
            listOfNotNull(node.text, node.desc, node.row),
        )
    }

    fun inferCheckedFromLabels(labels: List<String?>): Boolean? {
        for (raw in labels) {
            val h = normalize(raw) ?: continue
            when {
                h == "включено" || h == "вкл" || h == "on" || h == "enabled" ||
                    h.contains("включен") || h == "checked" -> return true
                h == "выключено" || h == "отключено" || h == "выкл" || h == "off" ||
                    h == "disabled" || h.contains("выключен") || h.contains("отключен") ||
                    h == "unchecked" -> return false
            }
        }
        return null
    }

    fun decide(before: Boolean?, desired: Boolean): Decision {
        if (before == null) {
            return Decision(
                shouldClick = true,
                before = null,
                desired = desired,
                reason = "checked_unknown",
            )
        }
        if (before == desired) {
            return Decision(
                shouldClick = false,
                before = before,
                desired = desired,
                reason = "already_desired",
            )
        }
        return Decision(
            shouldClick = true,
            before = before,
            desired = desired,
            reason = "needs_flip",
        )
    }

    fun verify(
        before: Boolean?,
        after: Boolean?,
        desired: Boolean,
        clicked: Boolean,
    ): Result {
        val verified = after != null && after == desired
        val message = when {
            verified && !clicked ->
                if (desired) "Уже включено" else "Уже выключено"
            verified && clicked ->
                if (desired) "Включено" else "Выключено"
            after == null ->
                "Не удалось проверить состояние переключателя"
            else ->
                "Состояние не совпало: нужно ${if (desired) "вкл" else "выкл"}, " +
                    "сейчас ${if (after) "вкл" else "выкл"}"
        }
        return Result(
            before = before,
            after = after,
            desired = desired,
            clicked = clicked,
            verified = verified,
            message = message,
        )
    }

    fun isToggleAction(action: String?): Boolean {
        val a = action?.trim()?.lowercase().orEmpty()
        return a == "set_toggle" || a == "ensure_checked" || a == "ensure_toggle"
    }

    fun isToggleLike(node: ScreenDistiller.DistilledNode?): Boolean {
        if (node == null) return false
        if (node.checked != null) return true
        return ScreenDistiller.isToggleClass(node.cls)
    }

    fun rowIdentity(node: ScreenDistiller.DistilledNode?): String? {
        if (node == null) return null
        extractTime(node.row)?.let { return "time:$it" }
        extractTime(node.text)?.let { return "time:$it" }
        val bounds = listOfNotNull(node.left, node.top, node.right, node.bottom)
        if (bounds.size == 4) {
            return "bounds:${bounds.joinToString(",")}"
        }
        return node.id.takeIf { it > 0 }?.let { "id:$it" }
    }

    fun extractTime(raw: String?): String? {
        val text = raw?.trim().orEmpty()
        if (text.isEmpty()) return null
        val m = TIME_RE.find(text) ?: return null
        val h = m.groupValues[1].toInt()
        val min = m.groupValues[2].toInt()
        if (h !in 0..23 || min !in 0..59) return null
        return "%02d:%02d".format(h, min)
    }

    fun findToggleForTime(
        nodes: List<ScreenDistiller.DistilledNode>,
        timeHhMm: String,
        subtitleHint: String? = null,
    ): ScreenDistiller.DistilledNode? {
        val needle = normalizeTime(timeHhMm) ?: return null
        val subtitle = subtitleHint?.trim()?.takeIf { it.isNotEmpty() }?.lowercase()
        val toggles = nodes.filter { isToggleLike(it) }
        val matching = toggles.filter { node ->
            val row = node.row.orEmpty()
            val hay = listOf(row, node.text, node.desc).joinToString(" ")
            extractTime(hay) == needle
        }
        if (matching.isEmpty()) return null
        if (subtitle == null) {
            return matching.firstOrNull { it.checked != null } ?: matching.first()
        }
        return matching.firstOrNull { node ->
            node.row?.lowercase()?.contains(subtitle) == true
        } ?: matching.firstOrNull { it.checked != null } ?: matching.first()
    }

    fun normalizeTime(raw: String): String? = extractTime(raw)

    private fun normalize(raw: String?): String? {
        val t = raw?.trim()?.lowercase()?.replace('ё', 'е').orEmpty()
        return t.ifBlank { null }
    }

    private val TIME_RE = Regex("""\b([01]?\d|2[0-3]):([0-5]\d)\b""")
}
