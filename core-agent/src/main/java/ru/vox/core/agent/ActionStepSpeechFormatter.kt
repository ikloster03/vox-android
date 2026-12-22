package ru.vox.core.agent

/**
 * Builds short human Russian phrases for step TTS.
 * Strips technical noise (`pkg=`, node ids, coordinates, raw JSON).
 */
object ActionStepSpeechFormatter {

    private val TECH_NOISE = Regex(
        """(?i)(pkg\s*=|id\s*=|nodes?\s*=|bounds?\s*=|recovery\s*=|""" +
            """left\s*=|top\s*=|right\s*=|bottom\s*=|""" +
            """\[\s*\d+\s*,\s*\d+\s*,\s*\d+\s*,\s*\d+\s*\]|""" +
            """\(\s*\d+\s*,\s*\d+\s*\))""",
    )

    fun forSpeech(raw: String, maxLen: Int = 120): String {
        var text = raw.trim()
        if (text.isEmpty()) return ""
        text = TECH_NOISE.replace(text, " ")
        text = text
            .replace(Regex("""[{}\[\]"']+"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()
        if (text.length > maxLen) {
            text = text.take(maxLen).trimEnd().trimEnd(',', '.', ';', ':')
        }
        return text
    }

    fun openApp(appName: String): String {
        val name = cleanLabel(appName).ifBlank { "приложение" }
        return "Открываю $name"
    }

    fun findChat(chat: String): String {
        val name = cleanLabel(chat).ifBlank { "чат" }
        return "Ищу чат $name"
    }

    fun findContact(name: String): String {
        val who = cleanLabel(name).ifBlank { "контакт" }
        return "Ищу контакт $who"
    }

    fun typeMessage(): String = "Ввожу текст сообщения"

    fun pressSend(): String = "Нажимаю Отправить"

    fun clickElement(label: String? = null): String {
        val name = label?.let { cleanLabel(it) }.orEmpty()
        return if (name.isBlank()) "Нажимаю на элемент" else "Нажимаю $name"
    }

    fun enterText(preview: String? = null): String {
        val text = preview?.let { cleanLabel(it) }.orEmpty()
        return if (text.isBlank()) "Ввожу текст" else "Ввожу текст: $text"
    }

    fun scroll(): String = "Прокручиваю экран"

    fun goBack(): String = "Возвращаюсь на предыдущий экран"

    fun goHome(): String = "Возвращаюсь на главный экран"

    fun paused(): String = "Поставил на паузу, делайте сами. Если нужно продолжить — скажите."

    fun onPauseChip(): String = "На паузе"

    fun resumed(): String = "Продолжаю задачу"

    fun completed(): String = "Готово"

    fun failed(reason: String? = null): String {
        val clean = reason?.let { forSpeech(it, 80) }.orEmpty()
        return if (clean.isBlank()) "Не удалось выполнить шаг" else "Не удалось: $clean"
    }

    fun fromTool(toolName: String, argsJson: String = "{}"): String {
        val described = ToolCallFormatter.describeForUser(toolName, argsJson)
        return forSpeech(described)
    }

    private fun cleanLabel(value: String): String =
        forSpeech(
            value
                .substringAfterLast('.')
                .replace('_', ' ')
                .replace(Regex("""org\.telegram\.messenger(\.\w+)?"""), "Telegram")
                .replace(Regex("""(?i)telegram"""), "Telegram"),
        )
}
