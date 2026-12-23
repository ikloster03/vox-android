package ru.vox.core.agent

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * Native Android System API tools (contacts, calls, SMS, calendar, media).
 * Wired from `:app` with real ContentProvider / manager implementations.
 */
object SystemApiTools {
    const val SEARCH_CONTACTS = "search_contacts"
    const val CREATE_CONTACT = "create_contact"
    const val CALL_PHONE = "call_phone"
    const val GET_CALL_LOG = "get_call_log"
    const val READ_SMS = "read_sms"
    const val SEND_SMS = "send_sms"
    const val LIST_CALENDAR_EVENTS = "list_calendar_events"
    const val CREATE_CALENDAR_EVENT = "create_calendar_event"
    const val DELETE_CALENDAR_EVENT = "delete_calendar_event"
    const val MEDIA_CONTROL = "media_control"
    const val SET_VOLUME = "set_volume"

    fun tools(
        searchContacts: suspend (String) -> ToolResult = { q ->
            ToolResult.Ok("Контакты по запросу «$q»: (нет данных в этом окружении)")
        },
        createContact: suspend (String, String, String?) -> ToolResult = { name, phone, email ->
            val emailPart = email?.takeIf { it.isNotBlank() }?.let { ", email=$it" }.orEmpty()
            ToolResult.Ok("Контакт создан: $name, $phone$emailPart")
        },
        callPhone: suspend (String) -> ToolResult = { phone ->
            ToolResult.Ok("Звонок: $phone")
        },
        getCallLog: suspend (Int?) -> ToolResult = { limit ->
            ToolResult.Ok("Журнал звонков (limit=${limit ?: 20}): пусто")
        },
        readSms: suspend (Int?, String?) -> ToolResult = { limit, sender ->
            ToolResult.Ok("SMS (limit=${limit ?: 20}, sender=${sender ?: "any"}): пусто")
        },
        sendSms: suspend (String, String) -> ToolResult = { phone, text ->
            ToolResult.Ok("SMS отправлено на $phone: $text")
        },
        listCalendarEvents: suspend (String?, String?, Int?) -> ToolResult =
            { from, to, limit ->
                ToolResult.Ok(
                    "События календаря (from=${from ?: "-"}, to=${to ?: "-"}, " +
                        "limit=${limit ?: 20}): пусто",
                )
            },
        createCalendarEvent: suspend (
            String,
            String,
            String?,
            String?,
            String?,
        ) -> ToolResult = { title, start, end, description, location ->
            ToolResult.Ok(
                "Событие создано: $title @ $start" +
                    (end?.let { "–$it" }.orEmpty()) +
                    (location?.let { " ($it)" }.orEmpty()) +
                    (description?.let { "; $it" }.orEmpty()),
            )
        },
        deleteCalendarEvent: suspend (String) -> ToolResult = { id ->
            ToolResult.Ok("Событие удалено: $id")
        },
        mediaControl: suspend (String) -> ToolResult = { action ->
            ToolResult.Ok("Медиа: $action")
        },
        setVolume: suspend (String, Int) -> ToolResult = { stream, level ->
            ToolResult.Ok("Громкость $stream → $level%")
        },
    ): List<AgentTool> = listOf(
        AgentTool(
            name = SEARCH_CONTACTS,
            description = "Поиск контактов по имени или номеру БЕЗ UI (System API Контакты). " +
                "Возвращает имя, телефоны, email. Предпочтительнее open_app + кликов.",
            sensitivity = ToolSensitivity.SAFE,
            parameters = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("query") {
                        put("type", "string")
                        put("description", "Имя или фрагмент номера")
                    }
                }
                put("required", JsonArray(listOf(JsonPrimitive("query"))))
            },
            execute = { args, _ ->
                val query = Args.string(args, "query")
                    ?: Args.string(args, "name")
                    ?: return@AgentTool ToolResult.Err("Нужен query")
                searchContacts(query)
            },
        ),
        AgentTool(
            name = CREATE_CONTACT,
            description = "Создать контакт БЕЗ UI (нужны WRITE_CONTACTS). " +
                "name и phone обязательны; email опционален.",
            sensitivity = ToolSensitivity.SAFE,
            parameters = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("name") {
                        put("type", "string")
                    }
                    putJsonObject("phone") {
                        put("type", "string")
                    }
                    putJsonObject("email") {
                        put("type", "string")
                    }
                }
                put(
                    "required",
                    JsonArray(
                        listOf(
                            JsonPrimitive("name"),
                            JsonPrimitive("phone"),
                        ),
                    ),
                )
            },
            execute = { args, _ ->
                val name = Args.string(args, "name")
                    ?: return@AgentTool ToolResult.Err("Нужен name")
                val phone = Args.string(args, "phone")
                    ?: Args.string(args, "number")
                    ?: return@AgentTool ToolResult.Err("Нужен phone")
                val email = Args.string(args, "email")
                createContact(name, phone, email)
            },
        ),
        AgentTool(
            name = CALL_PHONE,
            description = "Немедленно набрать номер через ACTION_CALL (System API Звонки). " +
                "Для звонка по имени контакта предпочтительнее call_contact. SAFE.",
            sensitivity = ToolSensitivity.SAFE,
            parameters = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("phone_number") {
                        put("type", "string")
                        put("description", "Номер телефона")
                    }
                }
                put("required", JsonArray(listOf(JsonPrimitive("phone_number"))))
            },
            execute = { args, _ ->
                val phone = Args.string(args, "phone_number")
                    ?: Args.string(args, "number")
                    ?: Args.string(args, "phone")
                    ?: return@AgentTool ToolResult.Err("Нужен phone_number")
                callPhone(phone)
            },
        ),
        AgentTool(
            name = GET_CALL_LOG,
            description = "Прочитать журнал звонков БЕЗ UI (READ_CALL_LOG). " +
                "limit — сколько последних записей (по умолчанию 20).",
            sensitivity = ToolSensitivity.SAFE,
            parameters = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("limit") {
                        put("type", "integer")
                    }
                }
            },
            execute = { args, _ ->
                getCallLog(Args.int(args, "limit"))
            },
        ),
        AgentTool(
            name = READ_SMS,
            description = "Прочитать последние SMS БЕЗ UI (READ_SMS). " +
                "Опционально filter по sender и limit.",
            sensitivity = ToolSensitivity.SAFE,
            parameters = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("limit") {
                        put("type", "integer")
                    }
                    putJsonObject("sender") {
                        put("type", "string")
                        put("description", "Номер или имя отправителя")
                    }
                }
            },
            execute = { args, _ ->
                readSms(
                    Args.int(args, "limit"),
                    Args.string(args, "sender") ?: Args.string(args, "from"),
                )
            },
        ),
        AgentTool(
            name = SEND_SMS,
            description = "Отправить SMS напрямую через SmsManager (SEND_SMS), SAFE. " +
                "Вызывай когда пользователь ЯВНО просит SMS/СМС, " +
                "ИЛИ когда канал не назван, но дефолт SMS в Vox задан. " +
                "Если канал не назван и дефолт не задан — НЕ вызывай: спроси канал. " +
                "Предпочтительнее open_app + кликов по приложению SMS.",
            sensitivity = ToolSensitivity.SAFE,
            parameters = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("phone_number") {
                        put("type", "string")
                    }
                    putJsonObject("text") {
                        put("type", "string")
                    }
                }
                put(
                    "required",
                    JsonArray(
                        listOf(
                            JsonPrimitive("phone_number"),
                            JsonPrimitive("text"),
                        ),
                    ),
                )
            },
            execute = { args, _ ->
                val phone = Args.string(args, "phone_number")
                    ?: Args.string(args, "phone")
                    ?: Args.string(args, "number")
                    ?: return@AgentTool ToolResult.Err("Нужен phone_number")
                val text = Args.string(args, "text")
                    ?: Args.string(args, "message")
                    ?: Args.string(args, "body")
                    ?: return@AgentTool ToolResult.Err("Нужен text")
                sendSms(phone, text)
            },
        ),
        AgentTool(
            name = LIST_CALENDAR_EVENTS,
            description = "Список событий календаря БЕЗ UI (READ_CALENDAR). " +
                "from_iso / to_iso — ISO-8601; limit по умолчанию 20. " +
                "Предпочтительнее open_app календаря + кликов.",
            sensitivity = ToolSensitivity.SAFE,
            parameters = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("from_iso") {
                        put("type", "string")
                    }
                    putJsonObject("to_iso") {
                        put("type", "string")
                    }
                    putJsonObject("limit") {
                        put("type", "integer")
                    }
                }
            },
            execute = { args, _ ->
                listCalendarEvents(
                    Args.string(args, "from_iso") ?: Args.string(args, "from"),
                    Args.string(args, "to_iso") ?: Args.string(args, "to"),
                    Args.int(args, "limit"),
                )
            },
        ),
        AgentTool(
            name = CREATE_CALENDAR_EVENT,
            description = "Создать событие календаря БЕЗ UI (WRITE_CALENDAR). " +
                "title и start_iso обязательны; end_iso / description / location опциональны.",
            sensitivity = ToolSensitivity.SAFE,
            parameters = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("title") {
                        put("type", "string")
                    }
                    putJsonObject("start_iso") {
                        put("type", "string")
                        put("description", "Начало в ISO-8601")
                    }
                    putJsonObject("end_iso") {
                        put("type", "string")
                    }
                    putJsonObject("description") {
                        put("type", "string")
                    }
                    putJsonObject("location") {
                        put("type", "string")
                    }
                }
                put(
                    "required",
                    JsonArray(
                        listOf(
                            JsonPrimitive("title"),
                            JsonPrimitive("start_iso"),
                        ),
                    ),
                )
            },
            execute = { args, _ ->
                val title = Args.string(args, "title")
                    ?: return@AgentTool ToolResult.Err("Нужен title")
                val start = Args.string(args, "start_iso")
                    ?: Args.string(args, "start")
                    ?: return@AgentTool ToolResult.Err("Нужен start_iso")
                createCalendarEvent(
                    title,
                    start,
                    Args.string(args, "end_iso") ?: Args.string(args, "end"),
                    Args.string(args, "description") ?: Args.string(args, "details"),
                    Args.string(args, "location"),
                )
            },
        ),
        AgentTool(
            name = DELETE_CALENDAR_EVENT,
            description = "Удалить событие календаря по event_id. " +
                "ДЕСТРУКТИВНО: требует голосового подтверждения «подтверждаю». " +
                "Сразу вызывай tool — НЕ спрашивай подтверждение текстом с tools=[].",
            sensitivity = ToolSensitivity.SENSITIVE,
            parameters = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("event_id") {
                        put("type", "string")
                    }
                }
                put("required", JsonArray(listOf(JsonPrimitive("event_id"))))
            },
            execute = { args, _ ->
                val id = Args.string(args, "event_id")
                    ?: Args.string(args, "id")
                    ?: return@AgentTool ToolResult.Err("Нужен event_id")
                deleteCalendarEvent(id)
            },
        ),
        AgentTool(
            name = MEDIA_CONTROL,
            description = "Управление медиавоспроизведением БЕЗ UI: " +
                "play_pause | next | previous | stop.",
            sensitivity = ToolSensitivity.SAFE,
            parameters = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("action") {
                        put("type", "string")
                        put(
                            "description",
                            "play_pause | next | previous | stop",
                        )
                    }
                }
                put("required", JsonArray(listOf(JsonPrimitive("action"))))
            },
            execute = { args, _ ->
                val action = Args.string(args, "action")
                    ?: return@AgentTool ToolResult.Err("Нужен action")
                mediaControl(action)
            },
        ),
        AgentTool(
            name = SET_VOLUME,
            description = "Установить громкость потока media|ring|alarm на level_percent 0–100 БЕЗ UI.",
            sensitivity = ToolSensitivity.SAFE,
            parameters = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("stream") {
                        put("type", "string")
                        put("description", "media | ring | alarm")
                    }
                    putJsonObject("level_percent") {
                        put("type", "integer")
                        put("description", "0–100")
                    }
                }
                put(
                    "required",
                    JsonArray(
                        listOf(
                            JsonPrimitive("stream"),
                            JsonPrimitive("level_percent"),
                        ),
                    ),
                )
            },
            execute = { args, _ ->
                val stream = Args.string(args, "stream")
                    ?: return@AgentTool ToolResult.Err("Нужен stream")
                val level = Args.int(args, "level_percent")
                    ?: Args.int(args, "level")
                    ?: return@AgentTool ToolResult.Err("Нужен level_percent")
                if (level !in 0..100) {
                    return@AgentTool ToolResult.Err("level_percent должен быть 0–100")
                }
                setVolume(stream, level)
            },
        ),
    )

    /** Merge builtin registry tools with System API + optional extras (e.g. MCP). */
    fun mergeRegistry(
        builtin: ToolRegistry,
        systemApi: List<AgentTool> = tools(),
        extra: List<AgentTool> = emptyList(),
    ): ToolRegistry = ToolRegistry(builtin.all() + systemApi + extra)
}
