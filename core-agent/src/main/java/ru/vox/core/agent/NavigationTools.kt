package ru.vox.core.agent

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

internal object NavigationTools {
    fun openApp(openApp: suspend (String) -> ToolResult): AgentTool = AgentTool(
        name = BuiltinTools.OPEN_APP,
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
            put(
                "required",
                kotlinx.serialization.json.JsonArray(
                    listOf(kotlinx.serialization.json.JsonPrimitive("package")),
                ),
            )
        },
        execute = { args, _ ->
            val pkg = Args.string(args, "package") ?: args.trim('"')
            openApp(pkg)
        },
    )

    fun openUrl(openUrl: suspend (String) -> ToolResult): AgentTool = AgentTool(
        name = BuiltinTools.OPEN_URL,
        description = "Открыть URL (http/https) в браузере (SAFE). " +
            "Для «открой сайт…», «найди в интернете…», «открой ссылку…» — сразу open_url. " +
            "Если в «Приложения по умолчанию в Vox» задан браузер — URL откроется в нём " +
            "без переспроса; явное имя браузера («в Chrome», «в Firefox») важнее дефолта. " +
            "«Открой браузер» без URL — open_app с packageName дефолтного браузера. " +
            "url — полный адрес или домен (например https://google.com или google.com).",
        sensitivity = ToolSensitivity.SAFE,
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("url") {
                    put("type", "string")
                    put(
                        "description",
                        "URL или домен для открытия (http/https)",
                    )
                }
            }
            put(
                "required",
                kotlinx.serialization.json.JsonArray(
                    listOf(kotlinx.serialization.json.JsonPrimitive("url")),
                ),
            )
        },
        execute = { args, _ ->
            val url = Args.string(args, "url")
                ?: Args.string(args, "link")
                ?: Args.string(args, "uri")
                ?: return@AgentTool ToolResult.Err("Нужен url")
            openUrl(url)
        },
    )
}
