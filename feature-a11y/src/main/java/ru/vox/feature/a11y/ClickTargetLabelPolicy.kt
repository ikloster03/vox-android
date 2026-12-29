package ru.vox.feature.a11y

/**
 * One consistent human label for TTS and the action overlay when clicking /
 * setting a toggle — prefer row time over generic On/Off/Будильник.
 */
object ClickTargetLabelPolicy {

    fun humanLabel(
        node: ScreenDistiller.DistilledNode?,
        desiredChecked: Boolean? = null,
        localeRu: Boolean = true,
    ): String {
        val time = ToggleSetPolicy.timeOf(node)
        if (time != null) {
            return when {
                desiredChecked == null -> if (localeRu) "будильник $time" else "alarm $time"
                desiredChecked -> if (localeRu) "Включаю будильник $time" else "Turning on alarm $time"
                else -> if (localeRu) "Выключаю будильник $time" else "Turning off alarm $time"
            }
        }
        val raw = node?.text?.takeIf { it.isNotBlank() && !isGeneric(it) }
            ?: node?.desc?.takeIf { it.isNotBlank() && !isGeneric(it) }
            ?: node?.row?.takeIf { it.isNotBlank() }
            ?: node?.desc?.takeIf { it.isNotBlank() }
            ?: node?.text
        return raw?.trim()?.replace(Regex("""\s+"""), " ")?.take(40).orEmpty()
    }

    fun overlayAndSpeechLabel(
        node: ScreenDistiller.DistilledNode?,
        desiredChecked: Boolean? = null,
        localeRu: Boolean = true,
    ): String {
        val core = humanLabel(node, desiredChecked, localeRu)
        if (desiredChecked != null) {
            if (ToggleSetPolicy.timeOf(node) != null) return core
            val verb = when {
                localeRu && desiredChecked -> "Включаю"
                localeRu -> "Выключаю"
                desiredChecked -> "Turning on"
                else -> "Turning off"
            }
            val name = core.ifBlank { if (localeRu) "переключатель" else "switch" }
            return "$verb $name"
        }
        if (core.isBlank()) return if (localeRu) "Нажимаю на элемент" else "Tapping a control"
        return if (localeRu) "Нажимаю $core" else "Tapping $core"
    }

    private fun isGeneric(label: String): Boolean =
        ScreenDistiller.isGenericControlLabel(label) ||
            ToggleSetPolicy.inferCheckedFromLabels(listOf(label)) != null
}
