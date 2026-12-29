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
        val time = ToggleSetPolicy.extractTime(node?.row)
            ?: ToggleSetPolicy.extractTime(node?.text)
            ?: ToggleSetPolicy.extractTime(node?.desc)
        if (time != null && desiredChecked != null) {
            return if (localeRu) {
                if (desiredChecked) "Включаю будильник $time" else "Выключаю будильник $time"
            } else {
                if (desiredChecked) "Enabling alarm $time" else "Disabling alarm $time"
            }
        }
        if (time != null) {
            return if (localeRu) "Будильник $time" else "Alarm $time"
        }
        val raw = node?.text?.takeIf { it.isNotBlank() && !isGeneric(it) }
            ?: node?.desc?.takeIf { it.isNotBlank() && !isGeneric(it) }
            ?: node?.row?.takeIf { it.isNotBlank() }
            ?: node?.text
            ?: node?.desc
        val cleaned = raw?.trim()?.replace(Regex("""\s+"""), " ")?.take(40).orEmpty()
        return cleaned
    }

    fun overlayAndSpeechLabel(
        node: ScreenDistiller.DistilledNode?,
        desiredChecked: Boolean? = null,
        localeRu: Boolean = true,
    ): String {
        val core = humanLabel(node, desiredChecked, localeRu)
        if (core.isBlank()) {
            return if (localeRu) "Нажимаю на элемент" else "Tapping a control"
        }
        // set_toggle phrases already include enable/disable intent.
        if (desiredChecked != null && ToggleSetPolicy.extractTime(core) != null) {
            return core
        }
        return if (localeRu) "Нажимаю $core" else "Tapping $core"
    }

    private fun isGeneric(label: String): Boolean =
        ScreenDistiller.isGenericControlLabel(label)
}
