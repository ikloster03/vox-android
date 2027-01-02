package ru.vox.core.agent

import kotlinx.serialization.json.JsonObject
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
    /** Missing user input — not a yes/no confirmation and not a failure. */
    /**
     * @param question Spoken / shown to the user (no raw ids).
     * @param agentHint Optional machine hint for tool history so the model can
     *   pass a chosen id without reading it aloud.
     */
    data class NeedsClarification(
        val question: String,
        val agentHint: String? = null,
        /** Ordered ids for in-session choice. Never spoken or stored in chat. */
        val choiceIds: List<String> = emptyList(),
        /** Parallel titles for matching free-text replies (never spoken as ids). */
        val choiceTitles: List<String> = emptyList(),
        /** Parallel details snippets for free-text matching. */
        val choiceDetails: List<String> = emptyList(),
        /** Parallel spoken status labels for free-text matching. */
        val choiceStatuses: List<String> = emptyList(),
    ) : ToolResult()

    /**
     * Structured app-layer proof that a prior goal identity succeeded
     * (e.g. Telegram Send after the #84 recipient gate + post-click verify).
     * Clears the matching [TurnFailureLedger] handoff/unconfirmed entry —
     * never inferred from user-visible phrase matching alone.
     */
    data class GoalAchieved(
        val identityTool: String,
        val identityArgsJson: String,
        val summary: String,
    ) : ToolResult()
}

object BuiltinTools {
    const val OPEN_APP = "open_app"
    const val SEND_TELEGRAM_MESSAGE = "send_telegram_message"
    const val UI_ACTION = "ui_action"
    const val READ_SCREEN = "read_screen"
    const val CALL_CONTACT = "call_contact"
    const val CALL_TELEGRAM = "call_telegram"
    const val GET_CURRENT_TIME = "get_current_time"
    const val SET_ALARM = "set_alarm"
    const val SET_TIMER = "set_timer"
    const val GET_WEATHER = "get_weather"
    const val REMEMBER_FACT = "remember_fact"
    const val FORGET_FACT = "forget_fact"
    const val CREATE_NOTE = "create_note"
    const val COMPOSE_EMAIL = "compose_email"
    const val OPEN_URL = "open_url"
    const val WAIT_FOR = "wait_for"
    const val UPDATE_PROGRESS = "update_progress"
    const val ANALYZE_SCREEN_VISION = "analyze_screen_vision"
    const val LIST_PLAN_TASKS = "list_plan_tasks"
    const val ADD_PLAN_TASK = "add_plan_task"
    const val EDIT_PLAN_TASK = "edit_plan_task"
    const val DELETE_PLAN_TASK = "delete_plan_task"
    const val PAUSE_CURRENT_TASK = "pause_current_task"
    const val GET_LAST_ACTION = "get_last_action"
    const val RESUME_PLAN_TASK = "resume_plan_task"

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
        callContact: suspend (String) -> ToolResult = { nameOrNumber ->
            ToolResult.Ok("Звонок: $nameOrNumber")
        },
        callTelegram: suspend (String) -> ToolResult = { nameOrNumber ->
            ToolResult.Ok("Telegram-звонок: $nameOrNumber")
        },
        getCurrentTime: suspend () -> ToolResult = {
            ToolResult.Ok(CurrentTimeFormatter.formatForTool())
        },
        setAlarm: suspend (Int, Int, String?) -> ToolResult = { hour, minute, message ->
            val time = "%02d:%02d".format(hour, minute)
            val label = message?.takeIf { it.isNotBlank() }?.let { " («$it»)" }.orEmpty()
            ToolResult.Ok("Будильник на $time$label запрошен")
        },
        setTimer: suspend (Int, String?) -> ToolResult = { lengthSeconds, message ->
            val label = message?.takeIf { it.isNotBlank() }?.let { " («$it»)" }.orEmpty()
            ToolResult.Ok("Таймер на ${lengthSeconds}с$label запрошен")
        },
        getWeather: suspend (String?) -> ToolResult = { city ->
            val where = city?.takeIf { it.isNotBlank() } ?: "текущем месте"
            ToolResult.Ok("Погода в $where: данные недоступны в этом окружении.")
        },
        rememberFact: suspend (String) -> ToolResult = { text ->
            ToolResult.Ok("Запомнил: $text")
        },
        forgetFact: suspend (String) -> ToolResult = { query ->
            ToolResult.Ok("Забыл: $query")
        },
        createNote: suspend (String?, String) -> ToolResult = { title, body ->
            val heading = title?.takeIf { it.isNotBlank() } ?: "Заметка"
            ToolResult.Ok("Черновик заметки «$heading»: $body")
        },
        composeEmail: suspend (String, String?, String?) -> ToolResult = { to, subject, body ->
            val subj = subject?.takeIf { it.isNotBlank() }?.let { ", тема «$it»" }.orEmpty()
            ToolResult.Ok(
                "Черновик письма открыт (кому: $to$subj). " +
                    "Вызови read_screen и нажми «Отправить»/Send, " +
                    "если пользователь просил отправить, " +
                    "затем проверь, что письмо ушло (Sent / Отправленные / compose закрыт).",
            )
        },
        openUrl: suspend (String) -> ToolResult = { url ->
            ToolResult.Ok("Открыл URL: $url")
        },
        waitFor: suspend (String) -> ToolResult = { args ->
            ToolResult.Ok("wait_for: $args")
        },
        updateProgress: suspend (String) -> ToolResult = { args ->
            ToolResult.Ok("progress updated: $args")
        },
        analyzeScreenVision: suspend (String, ToolContext) -> ToolResult = { question, _ ->
            ToolResult.Ok(
                "Vision analysis (stub): question=${question.take(80)}. " +
                    "No screenshot in this environment.",
            )
        },
        listPlanTasks: suspend () -> ToolResult = {
            ToolResult.Ok("В плане нет будущих или запаузенных задач.")
        },
        addPlanTask: suspend (String, String, String?) -> ToolResult = { title, details, note ->
            val notePart = note?.takeIf { it.isNotBlank() }?.let { " (заметка: $it)" }.orEmpty()
            ToolResult.Ok("Добавил задачу в план: $title — $details$notePart")
        },
        editPlanTask: suspend (String, String?, String?, String?) -> ToolResult =
            { idOrTitle, title, details, note ->
                ToolResult.Ok("Обновил задачу $idOrTitle")
            },
        deletePlanTask: suspend (String, String?, String?) -> ToolResult =
            { idOrTitle, _, _ ->
                ToolResult.Ok("Удалил задачу: $idOrTitle")
            },
        pauseCurrentTask: suspend () -> ToolResult = {
            ToolResult.Ok("Поставил текущую задачу на паузу.")
        },
        getLastAction: suspend () -> ToolResult = {
            ToolResult.Ok("Последний шаг неизвестен. Статус: нет активной задачи.")
        },
        resumePlanTask: suspend (String?) -> ToolResult = { idOrTitle ->
            val who = idOrTitle?.takeIf { it.isNotBlank() } ?: "последнюю запаузенную"
            ToolResult.Ok("Продолжаю задачу: $who")
        },
    ): ToolRegistry {
        val tools = listOf(
            NavigationTools.openApp(openApp),
            MessagingTools.sendTelegram(sendTelegram),
            AccessibilityTools.uiAction(uiAction),
            AccessibilityTools.readScreen(readScreen),
            AccessibilityTools.analyzeScreenVision(analyzeScreenVision),
            MessagingTools.callContact(callContact),
            MessagingTools.callTelegram(callTelegram),
            UtilityTools.getCurrentTime(getCurrentTime),
            UtilityTools.setAlarm(setAlarm),
            UtilityTools.setTimer(setTimer),
            UtilityTools.getWeather(getWeather),
            UtilityTools.rememberFact(rememberFact),
            UtilityTools.forgetFact(forgetFact),
            UtilityTools.createNote(createNote),
            MessagingTools.composeEmail(composeEmail),
            NavigationTools.openUrl(openUrl),
            AccessibilityTools.waitFor(waitFor),
            PlanTools.updateProgress(updateProgress),
            PlanTools.listPlanTasks(listPlanTasks),
            PlanTools.addPlanTask(addPlanTask),
            PlanTools.editPlanTask(editPlanTask),
            PlanTools.deletePlanTask(deletePlanTask),
            PlanTools.pauseCurrentTask(pauseCurrentTask),
            PlanTools.getLastAction(getLastAction),
            PlanTools.resumePlanTask(resumePlanTask),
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
    private val byName = buildMap {
        for (tool in tools) {
            require(put(tool.name, tool) == null) { "Duplicate tool name: ${tool.name}" }
        }
    }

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

    fun int(argsJson: String, key: String): Int? {
        val raw = string(argsJson, key)?.trim().orEmpty()
        if (raw.isEmpty()) return null
        raw.toIntOrNull()?.let { return it }
        // Some models emit "16.0".
        return raw.toDoubleOrNull()?.toInt()
    }
}
