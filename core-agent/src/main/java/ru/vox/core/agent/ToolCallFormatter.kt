package ru.vox.core.agent

/**
 * Turns tool name + JSON args into a short Russian phrase for UI and TTS.
 * Never exposes function names, braces, quotes or raw JSON to the user.
 */
object ToolCallFormatter {

    private val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }

    fun describeForUser(toolName: String, argsJson: String): String {
        val args = parseArgs(argsJson)
        return when (toolName) {
            BuiltinTools.SEND_TELEGRAM_MESSAGE -> {
                val chat = args["chat"].orEmpty().ifBlank { "чат" }
                val text = args["text"].orEmpty()
                if (text.isBlank()) {
                    "Отправить сообщение в Telegram в чат $chat"
                } else {
                    "Отправить в Telegram в чат $chat: $text"
                }
            }
            BuiltinTools.CALL_TELEGRAM -> {
                val who = firstArg(args, "name_or_number", "name", "chat").ifBlank { "контакт" }
                "Позвонить в Telegram: $who"
            }
            BuiltinTools.CALL_CONTACT -> {
                val who = firstArg(args, "name_or_number", "name", "number").ifBlank { "контакт" }
                "Позвонить: $who"
            }
            BuiltinTools.OPEN_APP -> {
                val app = firstArg(args, "display", "label", "app", "name", "package")
                    .ifBlank { "приложение" }
                if (looksLikePackageName(app)) {
                    "Открыть приложение"
                } else {
                    "Открыть приложение $app"
                }
            }
            BuiltinTools.UI_ACTION -> describeUiAction(args, argsJson)
            BuiltinTools.READ_SCREEN -> "Прочитать экран"
            BuiltinTools.WAIT_FOR -> {
                val target = firstArg(
                    args,
                    "text",
                    "text_contains",
                    "content_desc",
                    "resource_id",
                    "package_name",
                )
                if (target.isBlank()) "Подождать экран" else "Подождать: $target"
            }
            BuiltinTools.GET_CURRENT_TIME -> "Узнать текущее время"
            BuiltinTools.SET_ALARM -> {
                val hour = firstArg(args, "hour")
                val minute = firstArg(args, "minute", "minutes")
                val message = firstArg(args, "message", "label")
                when {
                    hour.isNotBlank() && minute.isNotBlank() && message.isNotBlank() ->
                        "Поставить будильник на ${hour.padStart(2, '0')}:${minute.padStart(2, '0')} («$message»)"
                    hour.isNotBlank() && minute.isNotBlank() ->
                        "Поставить будильник на ${hour.padStart(2, '0')}:${minute.padStart(2, '0')}"
                    else -> "Поставить будильник"
                }
            }
            BuiltinTools.SET_TIMER -> {
                val seconds = firstArg(args, "length_seconds", "seconds", "length")
                val message = firstArg(args, "message", "label")
                when {
                    seconds.isNotBlank() && message.isNotBlank() ->
                        "Поставить таймер на ${seconds}с («$message»)"
                    seconds.isNotBlank() -> "Поставить таймер на ${seconds}с"
                    else -> "Поставить таймер"
                }
            }
            BuiltinTools.GET_WEATHER -> {
                val city = firstArg(args, "city", "place", "location")
                if (city.isBlank()) "Узнать погоду" else "Узнать погоду в городе $city"
            }
            BuiltinTools.REMEMBER_FACT -> {
                val text = args["text"].orEmpty().ifBlank { "факт" }
                "Запомнить: $text"
            }
            BuiltinTools.FORGET_FACT -> {
                val query = firstArg(args, "query", "text").ifBlank { "факт" }
                "Забыть факт: $query"
            }
            BuiltinTools.CREATE_NOTE -> {
                val title = args["title"].orEmpty()
                val body = args["body"].orEmpty()
                when {
                    title.isNotBlank() && body.isNotBlank() ->
                        "Создать заметку «$title»: $body"
                    body.isNotBlank() -> "Создать заметку: $body"
                    title.isNotBlank() -> "Создать заметку «$title»"
                    else -> "Создать заметку"
                }
            }
            BuiltinTools.OPEN_URL -> {
                val url = firstArg(args, "url", "link", "uri").ifBlank { "сайт" }
                "Открыть ссылку: $url"
            }
            BuiltinTools.LIST_PLAN_TASKS -> "Показать задачи в плане"
            BuiltinTools.ADD_PLAN_TASK -> {
                val title = args["title"].orEmpty().ifBlank { "задача" }
                "Добавить в план: $title"
            }
            BuiltinTools.EDIT_PLAN_TASK -> {
                val who = firstArg(args, "id_or_title", "id", "title").ifBlank { "задача" }
                "Изменить задачу в плане: $who"
            }
            BuiltinTools.DELETE_PLAN_TASK -> {
                val who = firstArg(args, "id_or_title", "id", "title", "query").ifBlank { "задача" }
                "Удалить задачу из плана: $who"
            }
            BuiltinTools.PAUSE_CURRENT_TASK -> "Поставить текущую задачу на паузу"
            BuiltinTools.GET_LAST_ACTION -> "Сообщить последний шаг"
            BuiltinTools.RESUME_PLAN_TASK -> {
                val who = firstArg(args, "id_or_title", "id", "title")
                if (who.isBlank()) "Продолжить запаузенную задачу"
                else "Продолжить задачу: $who"
            }
            VoxTasksTools.CREATE -> {
                val title = args["title"].orEmpty().ifBlank { "задача" }
                "Создать задачу Vox: $title"
            }
            VoxTasksTools.LIST -> "Показать задачи Vox"
            VoxTasksTools.UPDATE -> {
                val who = firstArg(args, "task_id_or_title", "id_or_title", "id", "title")
                    .ifBlank { "задача" }
                "Изменить задачу Vox: $who"
            }
            VoxTasksTools.DELETE -> {
                val who = firstArg(args, "task_id_or_title", "id_or_title", "id", "title", "query")
                    .ifBlank { "задача" }
                "Удалить задачу Vox: $who"
            }
            VoxTasksTools.PROJECTS -> {
                val action = args["action"].orEmpty().ifBlank { "list" }
                val name = args["name"].orEmpty()
                when (action.lowercase()) {
                    "delete" -> "Удалить проект задач: ${name.ifBlank { "проект" }}"
                    "create" -> "Создать проект задач: ${name.ifBlank { "проект" }}"
                    "rename" -> "Переименовать проект задач: ${name.ifBlank { "проект" }}"
                    else -> "Список проектов задач Vox"
                }
            }
            VoxTasksTools.SHARE -> {
                val target = firstArg(args, "task_ids_or_project", "target").ifBlank { "задачи" }
                "Поделиться задачами Vox: $target"
            }
            VoxNotesTools.CREATE -> {
                val title = args["title"].orEmpty().ifBlank { "заметка" }
                "Создать заметку Vox: $title"
            }
            VoxNotesTools.LIST -> "Показать заметки Vox"
            VoxNotesTools.OPEN -> {
                val who = firstArg(args, "note_id_or_title", "id_or_title", "id", "title")
                    .ifBlank { "заметка" }
                "Открыть заметку Vox: $who"
            }
            VoxNotesTools.READ -> {
                val mode = args["mode"].orEmpty().ifBlank { "full" }
                val who = firstArg(args, "note_id_or_title", "id_or_title", "id", "title")
                if (who.isBlank()) "Прочитать заметку Vox ($mode)"
                else "Прочитать заметку Vox: $who ($mode)"
            }
            VoxNotesTools.NAVIGATE -> {
                val target = args["target"].orEmpty().ifBlank { "next" }
                "Навигация в заметке: $target"
            }
            VoxNotesTools.SEARCH -> {
                val q = args["query"].orEmpty().ifBlank { "запрос" }
                "Поиск в заметках Vox: $q"
            }
            VoxNotesTools.EDIT -> {
                val op = args["operation"].orEmpty().ifBlank { "изменение" }
                val who = firstArg(args, "note_id_or_title", "id_or_title", "id", "title")
                if (who.isBlank()) "Изменить заметку Vox: $op"
                else "Изменить заметку Vox ($who): $op"
            }
            VoxNotesTools.DELETE -> {
                val who = firstArg(args, "note_id_or_title", "id_or_title", "id", "title", "query")
                    .ifBlank { "заметка" }
                "Удалить заметку Vox: $who"
            }
            VoxNotesTools.NOTEBOOKS -> {
                val action = args["action"].orEmpty().ifBlank { "list" }
                val name = args["name"].orEmpty()
                when (action.lowercase()) {
                    "delete" -> "Удалить блокнот заметок: ${name.ifBlank { "блокнот" }}"
                    "create" -> "Создать блокнот заметок: ${name.ifBlank { "блокнот" }}"
                    "rename" -> "Переименовать блокнот заметок: ${name.ifBlank { "блокнот" }}"
                    else -> "Список блокнотов заметок Vox"
                }
            }
            VoxNotesTools.SHARE -> {
                val who = firstArg(args, "note_id_or_title", "id_or_title", "id", "title")
                    .ifBlank { "заметка" }
                val format = args["format"].orEmpty().ifBlank { "text" }
                "Поделиться заметкой Vox: $who ($format)"
            }
            SystemApiTools.SEARCH_CONTACTS -> {
                val q = firstArg(args, "query", "name").ifBlank { "запрос" }
                "Найти контакты: $q"
            }
            SystemApiTools.CREATE_CONTACT -> {
                val name = firstArg(args, "name").ifBlank { "контакт" }
                "Создать контакт: $name"
            }
            SystemApiTools.CALL_PHONE -> {
                val phone = firstArg(args, "phone_number", "number", "phone").ifBlank { "номер" }
                "Набрать номер: $phone"
            }
            SystemApiTools.GET_CALL_LOG -> "Прочитать журнал звонков"
            SystemApiTools.READ_SMS -> {
                val sender = firstArg(args, "sender", "from")
                if (sender.isBlank()) "Прочитать SMS" else "Прочитать SMS от $sender"
            }
            SystemApiTools.SEND_SMS -> {
                val phone = firstArg(args, "phone_number", "phone", "number").ifBlank { "номер" }
                val text = firstArg(args, "text", "message", "body")
                if (text.isBlank()) "Отправить SMS на $phone" else "Отправить SMS на $phone: $text"
            }
            SystemApiTools.LIST_CALENDAR_EVENTS -> "Показать события календаря"
            SystemApiTools.CREATE_CALENDAR_EVENT -> {
                val title = firstArg(args, "title").ifBlank { "событие" }
                "Создать событие: $title"
            }
            SystemApiTools.DELETE_CALENDAR_EVENT -> {
                val id = firstArg(args, "event_id", "id").ifBlank { "событие" }
                "Удалить событие календаря: $id"
            }
            SystemApiTools.MEDIA_CONTROL -> {
                val action = firstArg(args, "action").ifBlank { "действие" }
                "Медиа: $action"
            }
            SystemApiTools.SET_VOLUME -> {
                val stream = firstArg(args, "stream").ifBlank { "media" }
                val level = firstArg(args, "level_percent", "level")
                if (level.isBlank()) "Установить громкость $stream"
                else "Установить громкость $stream на $level%"
            }
            AppFunctionsTools.LIST_APP_FUNCTIONS -> "Показать приложения с AppFunctions"
            AppFunctionsTools.EXECUTE_APP_FUNCTION -> {
                val fn = firstArg(args, "function_id", "functionId").ifBlank { "функция" }
                val pkg = firstArg(args, "package_name", "package").ifBlank { "приложение" }
                "Вызвать AppFunction $fn в $pkg"
            }
            else -> when {
                toolName.startsWith("mcp_") -> {
                    val short = toolName.removePrefix("mcp_").replace('_', ' ')
                    "MCP: $short"
                }
                else -> sanitizeFallback(toolName, args, argsJson)
            }
        }.trim().ifBlank { "Выполнить действие" }
    }

    fun confirmationPrompt(toolName: String, argsJson: String): String =
        "Подтвердите действие: ${describeForUser(toolName, argsJson)}. " +
            "Скажите «подтверждаю» или «отмена»."

    private fun describeUiAction(args: Map<String, String>, raw: String): String {
        val action = args["action"].orEmpty().lowercase()
        val text = args["text"].orEmpty()
        val label = firstArg(args, "label", "desc", "description").ifBlank { text }
        return when (action) {
            "click", "tap", "tap_node" ->
                if (label.isNotBlank() && !looksLikeNumericId(label)) {
                    "Нажать $label"
                } else {
                    "Нажать кнопку"
                }
            "set_text", "input_text", "type" ->
                if (text.isNotBlank()) "Ввести текст: $text" else "Ввести текст на экране"
            "scroll" -> "Прокрутить экран"
            "navigate_back", "back" -> "Назад"
            else -> sanitizeFallback("действие на экране", args, raw)
        }
    }

    private fun looksLikePackageName(value: String): Boolean =
        value.contains('.') && value.any { it.isLetter() } &&
            value.split('.').size >= 2 &&
            value.none { it.isWhitespace() }

    private fun looksLikeNumericId(value: String): Boolean =
        value.trim().all { it.isDigit() }

    private fun sanitizeFallback(
        toolName: String,
        args: Map<String, String>,
        raw: String,
    ): String {
        val values = args.values.map { scrub(it) }.filter { it.isNotBlank() }
        val base = scrub(toolName.replace('_', ' '))
        return if (values.isEmpty()) {
            scrub(raw).ifBlank { base }.ifBlank { "Выполнить действие" }
        } else {
            "$base: ${values.joinToString(", ")}"
        }
    }

    /** Strip JSON / code punctuation so TalkBack never reads braces aloud. */
    fun scrub(value: String): String =
        value
            .replace(Regex("""[{}\[\]"']+"""), " ")
            .replace(Regex("""\s*[()]\s*"""), " ")
            .replace(Regex("""\s+"""), " ")
            .trim()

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
                else -> scrub(value.toString())
            }.trim()
            if (content.isEmpty()) null else key to content
        }.toMap()
    }
}
