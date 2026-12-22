package ru.vox.feature.a11y

/**
 * Formats a structured screen-context failure for the ReAct agent
 * (not a bare error string).
 */
object ScreenFailureContext {

    const val MAX_KEY_NODES = 12

    fun format(
        reason: String,
        packageName: String?,
        nodes: List<ScreenDistiller.DistilledNode>,
        recoverySteps: List<String>,
        extraHint: String? = null,
    ): String {
        val pkg = packageName?.takeIf { it.isNotBlank() } ?: "?"
        val keyNodes = summarizeNodes(nodes)
        val recovery = if (recoverySteps.isEmpty()) {
            "(нет)"
        } else {
            recoverySteps.joinToString("; ")
        }
        val hint = extraHint?.takeIf { it.isNotBlank() }?.let { " $it" }.orEmpty()
        return buildString {
            append(reason.trim())
            if (!endsWith('.') && !endsWith('!') && !endsWith('?')) append('.')
            append(" Контекст экрана: pkg=").append(pkg)
            append("; узлы=[").append(keyNodes).append(']')
            append("; recovery=[").append(recovery).append(']')
            append('.')
            append(hint)
            if (!contains(DO_NOT_CLAIM_SENT)) {
                append(' ')
                append(DO_NOT_CLAIM_SENT)
            }
        }.trim()
    }

    const val DO_NOT_CLAIM_SENT =
        "Не удалось отправить автоматически. Не сообщай пользователю, что сообщение отправлено."

    fun summarizeNodes(
        nodes: List<ScreenDistiller.DistilledNode>,
        maxNodes: Int = MAX_KEY_NODES,
    ): String {
        if (nodes.isEmpty()) return "пусто"
        val labels = nodes.asSequence()
            .mapNotNull { node ->
                val label = listOfNotNull(node.text, node.desc)
                    .firstOrNull { !it.isNullOrBlank() }
                    ?.trim()
                    ?.take(40)
                when {
                    !label.isNullOrBlank() -> {
                        val role = when {
                            node.editable -> "edit"
                            node.clickable -> "btn"
                            else -> "text"
                        }
                        "$role:«$label»"
                    }
                    node.clickable || node.editable -> {
                        val cls = node.cls ?: node.viewId ?: "node"
                        "${if (node.editable) "edit" else "btn"}:$cls"
                    }
                    else -> null
                }
            }
            .distinct()
            .take(maxNodes)
            .toList()
        return if (labels.isEmpty()) {
            "nodes≈${nodes.size}"
        } else {
            labels.joinToString(", ")
        }
    }
}
