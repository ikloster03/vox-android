package ru.vox.core.agent

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

internal object UtilityTools {
    fun getCurrentTime(getCurrentTime: suspend () -> ToolResult): AgentTool = AgentTool(
        name = BuiltinTools.GET_CURRENT_TIME,
        description = "Узнать текущие локальные дату и время",
        sensitivity = ToolSensitivity.SAFE,
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") { }
        },
        execute = { _, _ -> getCurrentTime() },
    )

    fun setAlarm(setAlarm: suspend (Int, Int, String?) -> ToolResult): AgentTool = AgentTool(
        name = BuiltinTools.SET_ALARM,
        description = "Поставить будильник через системный Intent AlarmClock (SAFE). " +
            "Для «поставь будильник на 16:30» / «set alarm for 4:30 PM» — " +
            "сразу вызови set_alarm. hour = час 0–23, minute = минуты 0–59, " +
            "message — опциональная подпись. Надёжнее, чем open_app + клики по экрану. " +
            "Если на экране уже есть однократный будильник " +
            "на это время, он будет включён без дубликата. " +
            "Для включения/выключения существующего будильника используй ui_action set_toggle. " +
            "Результат может быть status=UI_CONFIRMATION_REQUIRED " +
            "— тогда будильник ещё НЕ сохранён: " +
            "нажми ✓/Сохранить/ОК и проверь список через read_screen.",
        sensitivity = ToolSensitivity.SAFE,
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("hour") {
                    put("type", "integer")
                    put("description", "Час будильника (0–23)")
                }
                putJsonObject("minute") {
                    put("type", "integer")
                    put("description", "Минуты (0–59)")
                }
                putJsonObject("message") {
                    put("type", "string")
                    put("description", "Опциональная подпись будильника")
                }
            }
            put(
                "required",
                kotlinx.serialization.json.JsonArray(
                    listOf(
                        kotlinx.serialization.json.JsonPrimitive("hour"),
                        kotlinx.serialization.json.JsonPrimitive("minute"),
                    ),
                ),
            )
        },
        execute = { args, _ ->
            val hour = Args.int(args, "hour")
                ?: return@AgentTool ToolResult.Err("Нужен hour (0–23)")
            val minute = Args.int(args, "minute")
                ?: Args.int(args, "minutes")
                ?: return@AgentTool ToolResult.Err("Нужен minute (0–59)")
            val message = Args.string(args, "message")
                ?: Args.string(args, "label")
            if (hour !in 0..23) {
                return@AgentTool ToolResult.Err("hour должен быть 0–23")
            }
            if (minute !in 0..59) {
                return@AgentTool ToolResult.Err("minute должен быть 0–59")
            }
            setAlarm(hour, minute, message)
        },
    )

    fun setTimer(setTimer: suspend (Int, String?) -> ToolResult): AgentTool = AgentTool(
        name = BuiltinTools.SET_TIMER,
        description = "Поставить таймер обратного отсчёта через AlarmClock (SAFE). " +
            "Для «поставь таймер на 5 минут» — сразу set_timer. " +
            "length_seconds — длительность в секундах; message опционален. " +
            "При status=UI_CONFIRMATION_REQUIRED таймер ещё НЕ запущен — " +
            "нажми Старт/✓ и проверь экран через read_screen.",
        sensitivity = ToolSensitivity.SAFE,
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("length_seconds") {
                    put("type", "integer")
                    put("description", "Длительность таймера в секундах (>0)")
                }
                putJsonObject("message") {
                    put("type", "string")
                    put("description", "Опциональная подпись таймера")
                }
            }
            put(
                "required",
                kotlinx.serialization.json.JsonArray(
                    listOf(kotlinx.serialization.json.JsonPrimitive("length_seconds")),
                ),
            )
        },
        execute = { args, _ ->
            val length = Args.int(args, "length_seconds")
                ?: Args.int(args, "seconds")
                ?: Args.int(args, "length")
                ?: return@AgentTool ToolResult.Err("Нужен length_seconds")
            val message = Args.string(args, "message")
                ?: Args.string(args, "label")
            if (length <= 0) {
                return@AgentTool ToolResult.Err("length_seconds должен быть > 0")
            }
            setTimer(length, message)
        },
    )

    fun getWeather(getWeather: suspend (String?) -> ToolResult): AgentTool = AgentTool(
        name = BuiltinTools.GET_WEATHER,
        description = "Узнать текущую погоду голосом (SAFE, без подтверждения). " +
            "Для «какая погода?», «погода в Москве», «погода в Питере» — " +
            "сразу вызови get_weather, НЕ открывай приложение Погода и НЕ читай экран. " +
            "Опциональный city — если пользователь назвал город; иначе определи место сам.",
        sensitivity = ToolSensitivity.SAFE,
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("city") {
                    put("type", "string")
                    put(
                        "description",
                        "Город, если назван (например «Москва», «Питер»). Иначе опусти.",
                    )
                }
            }
        },
        execute = { args, _ ->
            val city = Args.string(args, "city")
                ?: Args.string(args, "place")
                ?: Args.string(args, "location")
            getWeather(city)
        },
    )

    fun rememberFact(rememberFact: suspend (String) -> ToolResult): AgentTool = AgentTool(
        name = BuiltinTools.REMEMBER_FACT,
        description = "Сохранить долгосрочный факт о пользователе (например «моя жена Надя»)",
        sensitivity = ToolSensitivity.SAFE,
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("text") {
                    put("type", "string")
                    put("description", "Факт для запоминания")
                }
            }
            put(
                "required",
                kotlinx.serialization.json.JsonArray(
                    listOf(kotlinx.serialization.json.JsonPrimitive("text")),
                ),
            )
        },
        execute = { args, _ ->
            val text =
                Args.string(args, "text") ?: return@AgentTool ToolResult.Err("Нужен text")
            rememberFact(text)
        },
    )

    fun forgetFact(forgetFact: suspend (String) -> ToolResult): AgentTool = AgentTool(
        name = BuiltinTools.FORGET_FACT,
        description = "Удалить сохранённый факт о пользователе по id или тексту. " +
            "ДЕСТРУКТИВНО: требует голосового подтверждения «подтверждаю» перед выполнением. " +
            "Сразу вызывай tool — НЕ спрашивай подтверждение обычным текстом с tools=[].",
        sensitivity = ToolSensitivity.SENSITIVE,
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("query") {
                    put("type", "string")
                    put("description", "Id или фрагмент текста факта")
                }
            }
            put(
                "required",
                kotlinx.serialization.json.JsonArray(
                    listOf(kotlinx.serialization.json.JsonPrimitive("query")),
                ),
            )
        },
        execute = { args, _ ->
            val query = Args.string(args, "query")
                ?: Args.string(args, "text")
                ?: return@AgentTool ToolResult.Err("Нужен query")
            forgetFact(query)
        },
    )

    fun createNote(createNote: suspend (String?, String) -> ToolResult): AgentTool = AgentTool(
        name = BuiltinTools.CREATE_NOTE,
        description = "Создать заметку в приложении заметок. " +
            "body — ВСЕГДА полный диктуемый/продиктованный текст (тело заметки). " +
            "title — короткий заголовок: передай явный заголовок пользователя " +
            "(«назови …», «с заголовком …»), иначе " +
            "сам придумай короткий заголовок по смыслу body. " +
            "Никогда не клади весь текст в title.",
        sensitivity = ToolSensitivity.SAFE,
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("title") {
                    put("type", "string")
                    put("description", "Короткий заголовок заметки")
                }
                putJsonObject("body") {
                    put("type", "string")
                    put("description", "Полный текст заметки (тело)")
                }
            }
            put(
                "required",
                kotlinx.serialization.json.JsonArray(
                    listOf(kotlinx.serialization.json.JsonPrimitive("body")),
                ),
            )
        },
        execute = { args, _ ->
            val body = Args.string(args, "body")
                ?: Args.string(args, "text")
                ?: return@AgentTool ToolResult.Err("Нужен body")
            val title = Args.string(args, "title")
            createNote(title, body)
        },
    )
}
