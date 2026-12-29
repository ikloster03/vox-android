package ru.vox.core.agent

/**
 * Builds short human phrases for step TTS.
 * Strips technical noise (`pkg=`, node ids, coordinates, raw JSON).
 * Default [AgentLocale.RU] keeps historical Russian wording.
 */
object ActionStepSpeechFormatter {

    private val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }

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

    fun openApp(appName: String, locale: AgentLocale = AgentLocale.RU): String {
        val name = cleanLabel(appName).ifBlank { fallbackApp(locale) }
        return when (locale) {
            AgentLocale.RU -> "Открываю $name"
            AgentLocale.EN -> "Opening $name"
        }
    }

    fun findChat(chat: String, locale: AgentLocale = AgentLocale.RU): String {
        val name = cleanLabel(chat).ifBlank { fallbackChat(locale) }
        return when (locale) {
            AgentLocale.RU -> "Ищу чат $name"
            AgentLocale.EN -> "Looking for chat $name"
        }
    }

    fun findContact(name: String, locale: AgentLocale = AgentLocale.RU): String {
        val who = cleanLabel(name).ifBlank { fallbackContact(locale) }
        return when (locale) {
            AgentLocale.RU -> "Ищу контакт $who"
            AgentLocale.EN -> "Looking for contact $who"
        }
    }

    fun typeMessage(locale: AgentLocale = AgentLocale.RU): String = when (locale) {
        AgentLocale.RU -> "Ввожу текст сообщения"
        AgentLocale.EN -> "Typing the message"
    }

    fun pressSend(locale: AgentLocale = AgentLocale.RU): String = when (locale) {
        AgentLocale.RU -> "Нажимаю Отправить"
        AgentLocale.EN -> "Tapping Send"
    }

    fun clickElement(label: String? = null, locale: AgentLocale = AgentLocale.RU): String {
        val name = label?.let { cleanLabel(it) }.orEmpty()
            .takeUnless { it.isBlank() || it.all { ch -> ch.isDigit() } }
            .orEmpty()
        return when (locale) {
            AgentLocale.RU -> if (name.isBlank()) "Нажимаю кнопку" else "Нажимаю $name"
            AgentLocale.EN -> if (name.isBlank()) "Tapping a control" else "Tapping $name"
        }
    }

    fun enterText(preview: String? = null, locale: AgentLocale = AgentLocale.RU): String {
        val text = preview?.let { cleanLabel(it) }.orEmpty()
        return when (locale) {
            AgentLocale.RU -> if (text.isBlank()) "Ввожу текст" else "Ввожу текст: $text"
            AgentLocale.EN -> if (text.isBlank()) "Entering text" else "Entering text: $text"
        }
    }

    fun scroll(locale: AgentLocale = AgentLocale.RU): String = when (locale) {
        AgentLocale.RU -> "Прокручиваю экран"
        AgentLocale.EN -> "Scrolling the screen"
    }

    fun goBack(locale: AgentLocale = AgentLocale.RU): String = when (locale) {
        AgentLocale.RU -> "Возвращаюсь на предыдущий экран"
        AgentLocale.EN -> "Going back"
    }

    fun goHome(locale: AgentLocale = AgentLocale.RU): String = when (locale) {
        AgentLocale.RU -> "Возвращаюсь на главный экран"
        AgentLocale.EN -> "Going home"
    }

    fun paused(locale: AgentLocale = AgentLocale.RU): String = when (locale) {
        AgentLocale.RU -> "Поставил на паузу, делайте сами. Если нужно продолжить — скажите."
        AgentLocale.EN -> "Paused so you can take over. If you want to continue, just say so."
    }

    fun onPauseChip(locale: AgentLocale = AgentLocale.RU): String = when (locale) {
        AgentLocale.RU -> "На паузе"
        AgentLocale.EN -> "Paused"
    }

    fun resumed(locale: AgentLocale = AgentLocale.RU): String = when (locale) {
        AgentLocale.RU -> "Продолжаю задачу"
        AgentLocale.EN -> "Continuing the task"
    }

    fun completed(locale: AgentLocale = AgentLocale.RU): String = when (locale) {
        AgentLocale.RU -> "Готово"
        AgentLocale.EN -> "Done"
    }

    fun cancelled(locale: AgentLocale = AgentLocale.RU): String = when (locale) {
        AgentLocale.RU -> "Остановлено"
        AgentLocale.EN -> "Stopped"
    }

    fun failed(reason: String? = null, locale: AgentLocale = AgentLocale.RU): String {
        val clean = reason?.let { forSpeech(it, 80) }.orEmpty()
        return when (locale) {
            AgentLocale.RU ->
                if (clean.isBlank()) "Не удалось выполнить шаг" else "Не удалось: $clean"
            AgentLocale.EN ->
                if (clean.isBlank()) "Couldn't complete the step" else "Couldn't: $clean"
        }
    }

    fun fromTool(
        toolName: String,
        argsJson: String = "{}",
        locale: AgentLocale = AgentLocale.RU,
    ): String {
        val args = parseArgs(argsJson)
        return when (toolName) {
            BuiltinTools.OPEN_APP -> {
                val display = firstArg(args, "display", "label", "name", "app")
                val pkg = firstArg(args, "package", "packageName")
                val name = when {
                    display.isNotBlank() && !looksLikePackageName(display) -> display
                    pkg.isNotBlank() && !looksLikePackageName(pkg) -> pkg
                    display.isNotBlank() -> humanizePackageFallback(display, locale)
                    pkg.isNotBlank() -> humanizePackageFallback(pkg, locale)
                    else -> fallbackApp(locale)
                }
                openApp(name, locale)
            }
            BuiltinTools.UI_ACTION -> {
                val action = args["action"].orEmpty().lowercase()
                val label = firstArg(args, "label", "desc", "description", "text")
                when (action) {
                    "click", "tap", "tap_node" ->
                        clickElement(label.takeIf { it.isNotBlank() }, locale)
                    "set_text", "input_text", "type" ->
                        enterText(args["text"]?.takeIf { it.isNotBlank() }, locale)
                    "scroll" -> scroll(locale)
                    "navigate_back", "back" -> goBack(locale)
                    else -> forSpeech(ToolCallFormatter.describeForUser(toolName, argsJson))
                }
            }
            else -> forSpeech(ToolCallFormatter.describeForUser(toolName, argsJson))
        }
    }

    private fun fallbackApp(locale: AgentLocale): String = when (locale) {
        AgentLocale.RU -> "приложение"
        AgentLocale.EN -> "app"
    }

    private fun fallbackChat(locale: AgentLocale): String = when (locale) {
        AgentLocale.RU -> "чат"
        AgentLocale.EN -> "chat"
    }

    private fun fallbackContact(locale: AgentLocale): String = when (locale) {
        AgentLocale.RU -> "контакт"
        AgentLocale.EN -> "contact"
    }

    private fun humanizePackageFallback(value: String, locale: AgentLocale): String {
        val cleaned = cleanLabel(value)
        return cleaned.ifBlank { fallbackApp(locale) }
    }

    private fun looksLikePackageName(value: String): Boolean =
        value.contains('.') && value.none { it.isWhitespace() } &&
            value.split('.').size >= 2

    private fun firstArg(args: Map<String, String>, vararg keys: String): String {
        for (key in keys) {
            val value = args[key]
            if (!value.isNullOrBlank()) return value.trim()
        }
        return ""
    }

    private fun parseArgs(argsJson: String): Map<String, String> {
        val element = runCatching {
            json.parseToJsonElement(argsJson)
        }.getOrNull() as? kotlinx.serialization.json.JsonObject ?: return emptyMap()
        return element.entries.mapNotNull { (key, value) ->
            val content = when (value) {
                is kotlinx.serialization.json.JsonPrimitive -> value.content
                else -> forSpeech(value.toString())
            }.trim()
            if (content.isEmpty()) null else key to content
        }.toMap()
    }

    private fun cleanLabel(value: String): String =
        forSpeech(
            value
                .replace(Regex("""org\.telegram\.messenger(\.\w+)?"""), "Telegram")
                .let { text ->
                    if (looksLikePackageName(text)) text.substringAfterLast('.') else text
                }
                .replace('_', ' ')
                .replace(Regex("""(?i)telegram"""), "Telegram"),
        )
}
