package ru.vox.core.agent

/**
 * Builds short human Russian phrases for step TTS.
 * Strips technical noise (`pkg=`, node ids, coordinates, raw JSON).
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
            .takeUnless { it.isBlank() || it.all { ch -> ch.isDigit() } }
            .orEmpty()
        return if (name.isBlank()) "Нажимаю кнопку" else "Нажимаю $name"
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
        val args = parseArgs(argsJson)
        return when (toolName) {
            BuiltinTools.OPEN_APP -> {
                val display = firstArg(args, "display", "label", "name", "app")
                val pkg = firstArg(args, "package", "packageName")
                val name = when {
                    display.isNotBlank() && !looksLikePackageName(display) -> display
                    pkg.isNotBlank() && !looksLikePackageName(pkg) -> pkg
                    display.isNotBlank() -> humanizePackageFallback(display)
                    pkg.isNotBlank() -> humanizePackageFallback(pkg)
                    else -> "приложение"
                }
                openApp(name)
            }
            BuiltinTools.UI_ACTION -> {
                val action = args["action"].orEmpty().lowercase()
                val label = firstArg(args, "label", "desc", "description", "text")
                when (action) {
                    "click", "tap", "tap_node" -> clickElement(label.takeIf { it.isNotBlank() })
                    "set_text", "input_text", "type" ->
                        enterText(args["text"]?.takeIf { it.isNotBlank() })
                    "scroll" -> scroll()
                    "navigate_back", "back" -> goBack()
                    else -> forSpeech(ToolCallFormatter.describeForUser(toolName, argsJson))
                }
            }
            else -> forSpeech(ToolCallFormatter.describeForUser(toolName, argsJson))
        }
    }

    private fun humanizePackageFallback(value: String): String {
        val cleaned = cleanLabel(value)
        return cleaned.ifBlank { "приложение" }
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
