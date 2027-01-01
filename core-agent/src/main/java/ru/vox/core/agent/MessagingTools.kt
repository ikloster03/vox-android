package ru.vox.core.agent

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

internal object MessagingTools {
    fun sendTelegram(sendTelegram: suspend (String, String) -> ToolResult): AgentTool = AgentTool(
        name = BuiltinTools.SEND_TELEGRAM_MESSAGE,
        description =
        "ТОЛЬКО для отправки ТЕКСТОВЫХ сообщений в Telegram (SAFE — без подтверждения). " +
            "Вызывай СРАЗУ, когда пользователь ЯВНО указал Telegram " +
            "(«в телеграме», «через телеграм», «telegram»), " +
            "ИЛИ когда канал не назван, но в «Приложения " +
            "по умолчанию в Vox» мессенджер = Telegram. " +
            "Если канал НЕ назван и дефолт мессенджера/почты НЕ задан — НЕ вызывай этот tool: " +
            "кратко спроси «Через что отправить: Telegram, SMS или почту?». " +
            "Если дефолт — другое приложение (не Telegram) " +
            "— open_app с его packageName, не этот tool. " +
            "Явно названный пользователем канал/приложение важнее дефолта Vox. " +
            "НИКОГДА не используй для звонков («позвони " +
            "… через телеграм») — для этого call_telegram. " +
            "Параметр chat — ТОЛЬКО имя чата/контакта (например «Избранное»), " +
            "параметр text — ТОЛЬКО текст сообщения. Никогда не путай их местами. " +
            "Если инструмент сообщает, что отправка не подтверждена / Telegram только открыт — " +
            "НЕ говори пользователю «Готово» или «Сообщение отправлено».",
        sensitivity = ToolSensitivity.SAFE,
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("chat") {
                    put("type", "string")
                    put(
                        "description",
                        "Имя чата или контакта для поиска (например «Избранное»). " +
                            "НЕ текст сообщения!",
                    )
                }
                putJsonObject("text") {
                    put("type", "string")
                    put(
                        "description",
                        "Текст сообщения для поля ввода в открытом чате. " +
                            "НЕ имя чата!",
                    )
                }
            }
            put(
                "required",
                kotlinx.serialization.json.JsonArray(
                    listOf(
                        kotlinx.serialization.json.JsonPrimitive("chat"),
                        kotlinx.serialization.json.JsonPrimitive("text"),
                    ),
                ),
            )
        },
        execute = { args, _ ->
            val chat =
                Args.string(args, "chat") ?: return@AgentTool ToolResult.Err("Нужен chat")
            val text =
                Args.string(args, "text") ?: return@AgentTool ToolResult.Err("Нужен text")
            sendTelegram(chat, text)
        },
    )

    fun callContact(callContact: suspend (String) -> ToolResult): AgentTool = AgentTool(
        name = BuiltinTools.CALL_CONTACT,
        description =
        "Позвонить контакту по СОТОВОЙ СВЯЗИ (телефонный звонок) сразу, без подтверждения. " +
            "НЕ используй для «позвони через телеграм / в телеграме» — для этого call_telegram.",
        sensitivity = ToolSensitivity.SAFE,
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("name_or_number") {
                    put("type", "string")
                    put("description", "Имя контакта (например «мама») или номер телефона")
                }
            }
            put(
                "required",
                kotlinx.serialization.json.JsonArray(
                    listOf(kotlinx.serialization.json.JsonPrimitive("name_or_number")),
                ),
            )
        },
        execute = { args, _ ->
            val nameOrNumber = Args.string(args, "name_or_number")
                ?: Args.string(args, "name")
                ?: Args.string(args, "number")
                ?: return@AgentTool ToolResult.Err("Нужен name_or_number")
            callContact(nameOrNumber)
        },
    )

    fun callTelegram(callTelegram: suspend (String) -> ToolResult): AgentTool = AgentTool(
        name = BuiltinTools.CALL_TELEGRAM,
        description = "Голосовой звонок через Telegram сразу, без подтверждения. " +
            "ОБЯЗАТЕЛЬНО для фраз «позвони … через телеграм / в телеграме / в Telegram». " +
            "НИКОГДА не подменяй на send_telegram_message. " +
            "Если инструмент пишет, что звонок ещё не начат и нужно продолжить через экран — " +
            "вызови read_screen / ui_action и НЕ рапортуй «Готово» / «Звоню».",
        sensitivity = ToolSensitivity.SAFE,
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("name_or_number") {
                    put("type", "string")
                    put(
                        "description",
                        "Имя контакта (например «жене», «мама», «Надя») или номер",
                    )
                }
            }
            put(
                "required",
                kotlinx.serialization.json.JsonArray(
                    listOf(kotlinx.serialization.json.JsonPrimitive("name_or_number")),
                ),
            )
        },
        execute = { args, _ ->
            val nameOrNumber = Args.string(args, "name_or_number")
                ?: Args.string(args, "name")
                ?: Args.string(args, "chat")
                ?: return@AgentTool ToolResult.Err("Нужен name_or_number")
            callTelegram(nameOrNumber)
        },
    )

    fun composeEmail(composeEmail: suspend (String, String?, String?) -> ToolResult): AgentTool =
        AgentTool(
            name = BuiltinTools.COMPOSE_EMAIL,
            description = "Открыть черновик письма через mailto (SAFE). " +
                "Предпочтительный инструмент для «напиши/отправь письмо/email». " +
                "to — адрес получателя; subject и body опциональны. " +
                "После вызова, если пользователь просил ОТПРАВИТЬ — " +
                "read_screen и нажми «Отправить»/Send, затем проверь отправленные. " +
                "Не рапортуй «отправлено», пока отправка не подтверждена на экране.",
            sensitivity = ToolSensitivity.SAFE,
            parameters = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("to") {
                        put("type", "string")
                        put("description", "Email получателя")
                    }
                    putJsonObject("subject") {
                        put("type", "string")
                        put("description", "Тема письма (опционально)")
                    }
                    putJsonObject("body") {
                        put("type", "string")
                        put("description", "Текст письма (опционально)")
                    }
                }
                put(
                    "required",
                    kotlinx.serialization.json.JsonArray(
                        listOf(kotlinx.serialization.json.JsonPrimitive("to")),
                    ),
                )
            },
            execute = { args, _ ->
                val to = Args.string(args, "to")
                    ?: Args.string(args, "email")
                    ?: Args.string(args, "recipient")
                    ?: return@AgentTool ToolResult.Err("Нужен to")
                val subject = Args.string(args, "subject")
                    ?: Args.string(args, "tema")
                val body = Args.string(args, "body")
                    ?: Args.string(args, "text")
                composeEmail(to, subject, body)
            },
        )
}
