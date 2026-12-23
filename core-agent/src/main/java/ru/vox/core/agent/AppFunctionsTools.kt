package ru.vox.core.agent

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

object AppFunctionsTools {
    const val LIST_APP_FUNCTIONS = "list_app_functions"
    const val EXECUTE_APP_FUNCTION = "execute_app_function"

    fun tools(
        listAppFunctions: suspend () -> ToolResult = {
            ToolResult.Ok("AppFunctions: (нет данных в этом окружении)")
        },
        executeAppFunction: suspend (String, String, String?) -> ToolResult =
            { pkg, functionId, params ->
                ToolResult.Ok("AppFunction $functionId ($pkg) params=${params ?: "{}"}")
            },
    ): List<AgentTool> = listOf(
        AgentTool(
            name = LIST_APP_FUNCTIONS,
            description = "Список приложений на устройстве с AppFunctions (Android 16+) " +
                "и их function_id, если платформа их отдаёт. БЕЗ UI.",
            sensitivity = ToolSensitivity.SAFE,
            parameters = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {}
            },
            execute = { _, _ -> listAppFunctions() },
        ),
        AgentTool(
            name = EXECUTE_APP_FUNCTION,
            description = "Вызвать AppFunction приложения по package_name и function_id. " +
                "parameters_json — JSON-объект параметров. При ошибке доступа используй MCP или UI.",
            sensitivity = ToolSensitivity.SAFE,
            parameters = buildJsonObject {
                put("type", "object")
                putJsonObject("properties") {
                    putJsonObject("package_name") {
                        put("type", "string")
                        put("description", "Пакет приложения-исполнителя")
                    }
                    putJsonObject("function_id") {
                        put("type", "string")
                        put("description", "Идентификатор AppFunction")
                    }
                    putJsonObject("parameters_json") {
                        put("type", "string")
                        put("description", "JSON-объект параметров, например {\"title\":\"Hi\"}")
                    }
                }
                put(
                    "required",
                    JsonArray(
                        listOf(
                            JsonPrimitive("package_name"),
                            JsonPrimitive("function_id"),
                        ),
                    ),
                )
            },
            execute = { args, _ ->
                val pkg = Args.string(args, "package_name")
                    ?: Args.string(args, "package")
                    ?: return@AgentTool ToolResult.Err("Нужен package_name")
                val functionId = Args.string(args, "function_id")
                    ?: Args.string(args, "functionId")
                    ?: return@AgentTool ToolResult.Err("Нужен function_id")
                val params = Args.string(args, "parameters_json")
                    ?: Args.string(args, "parameters")
                executeAppFunction(pkg, functionId, params)
            },
        ),
    )
}
