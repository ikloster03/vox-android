package ru.vox.core.agent

import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import ru.vox.core.llm.ToolDefinition
import ru.vox.core.llm.ToolFunctionSpec

enum class ToolSensitivity {
    SAFE,
    SENSITIVE,
}

data class AgentTool(
    val name: String,
    val description: String,
    val sensitivity: ToolSensitivity,
    val parameters: JsonObject,
    val execute: suspend (argsJson: String, context: ToolContext) -> ToolResult,
)

data class ToolContext(
    val screenJson: String? = null,
    val extras: Map<String, String> = emptyMap(),
)

sealed class ToolResult {
    data class Ok(val output: String) : ToolResult()
    data class Err(val message: String) : ToolResult()
    data class NeedsConfirmation(val summary: String) : ToolResult()
}

object BuiltinTools {
    const val OPEN_APP = "open_app"
    const val SEND_TELEGRAM_MESSAGE = "send_telegram_message"
    const val UI_ACTION = "ui_action"
    const val READ_SCREEN = "read_screen"

    fun defaultRegistry(
        openApp: suspend (String) -> ToolResult = { pkg ->
            ToolResult.Ok("Запрос на открытие приложения: $pkg")
        },
        sendTelegram: suspend (String, String) -> ToolResult = { chat, text ->
            ToolResult.Ok("Черновик сообщения в Telegram ($chat): $text")
        },
        uiAction: suspend (String) -> ToolResult = { args ->
            ToolResult.Ok("UI action: $args")
        },
        readScreen: suspend (ToolContext) -> ToolResult = { ctx ->
            ToolResult.Ok(ctx.screenJson ?: "[]")
        },
    ): ToolRegistry {
        val tools = listOf(
            AgentTool(
                name = OPEN_APP,
                description = "Открыть приложение по package name или понятному имени",
                sensitivity = ToolSensitivity.SAFE,
                parameters = buildJsonObject {
                    put("type", "object")
                    putJsonObject("properties") {
                        putJsonObject("package") {
                            put("type", "string")
                            put("description", "Android package name или имя приложения")
                        }
                    }
                    put("required", kotlinx.serialization.json.JsonArray(listOf(kotlinx.serialization.json.JsonPrimitive("package"))))
                },
                execute = { args, _ ->
                    val pkg = Args.string(args, "package") ?: args.trim('"')
                    openApp(pkg)
                },
            ),
            AgentTool(
                name = SEND_TELEGRAM_MESSAGE,
                description = "Отправить сообщение в Telegram указанному контакту или чату",
                sensitivity = ToolSensitivity.SENSITIVE,
                parameters = buildJsonObject {
                    put("type", "object")
                    putJsonObject("properties") {
                        putJsonObject("chat") {
                            put("type", "string")
                            put("description", "Имя чата или контакта")
                        }
                        putJsonObject("text") {
                            put("type", "string")
                            put("description", "Текст сообщения")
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
                    val chat = Args.string(args, "chat") ?: return@AgentTool ToolResult.Err("Нужен chat")
                    val text = Args.string(args, "text") ?: return@AgentTool ToolResult.Err("Нужен text")
                    sendTelegram(chat, text)
                },
            ),
            AgentTool(
                name = UI_ACTION,
                description = "Выполнить семантическое действие на элементе экрана (click/set_text/scroll)",
                sensitivity = ToolSensitivity.SAFE,
                parameters = buildJsonObject {
                    put("type", "object")
                    putJsonObject("properties") {
                        putJsonObject("action") {
                            put("type", "string")
                        }
                        putJsonObject("node") {
                            put("type", "integer")
                        }
                        putJsonObject("text") {
                            put("type", "string")
                        }
                    }
                    put("required", kotlinx.serialization.json.JsonArray(listOf(kotlinx.serialization.json.JsonPrimitive("action"))))
                },
                execute = { args, _ -> uiAction(args) },
            ),
            AgentTool(
                name = READ_SCREEN,
                description = "Прочитать сжатое описание текущего экрана",
                sensitivity = ToolSensitivity.SAFE,
                parameters = buildJsonObject {
                    put("type", "object")
                    putJsonObject("properties") { }
                },
                execute = { _, ctx -> readScreen(ctx) },
            ),
        )
        return ToolRegistry(tools)
    }

    fun toLlmDefinitions(registry: ToolRegistry): List<ToolDefinition> =
        registry.all().map { tool ->
            ToolDefinition(
                function = ToolFunctionSpec(
                    name = tool.name,
                    description = tool.description,
                    parameters = tool.parameters,
                ),
            )
        }
}

class ToolRegistry(tools: List<AgentTool>) {
    private val byName = tools.associateBy { it.name }

    fun get(name: String): AgentTool? = byName[name]

    fun all(): List<AgentTool> = byName.values.toList()
}

internal object Args {
    private val json = kotlinx.serialization.json.Json { ignoreUnknownKeys = true }

    fun string(argsJson: String, key: String): String? {
        val element = runCatching {
            json.parseToJsonElement(argsJson)
        }.getOrNull() as? JsonObject ?: return null
        return element[key]?.let {
            when (it) {
                is kotlinx.serialization.json.JsonPrimitive -> it.content
                else -> it.toString()
            }
        }
    }
}
