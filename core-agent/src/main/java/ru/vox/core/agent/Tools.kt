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
                    "Вызови read_screen и нажми «Отправить»/Send, если пользователь просил отправить, " +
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
                description = "ТОЛЬКО для отправки ТЕКСТОВЫХ сообщений в Telegram (SAFE — без подтверждения). " +
                    "Вызывай СРАЗУ, когда пользователь ЯВНО указал Telegram " +
                    "(«в телеграме», «через телеграм», «telegram»), " +
                    "ИЛИ когда канал не назван, но в «Приложения по умолчанию в Vox» мессенджер = Telegram. " +
                    "Если канал НЕ назван и дефолт мессенджера/почты НЕ задан — НЕ вызывай этот tool: " +
                    "кратко спроси «Через что отправить: Telegram, SMS или почту?». " +
                    "Если дефолт — другое приложение (не Telegram) — open_app с его packageName, не этот tool. " +
                    "Явно названный пользователем канал/приложение важнее дефолта Vox. " +
                    "НИКОГДА не используй для звонков («позвони … через телеграм») — для этого call_telegram. " +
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
                    val chat = Args.string(args, "chat") ?: return@AgentTool ToolResult.Err("Нужен chat")
                    val text = Args.string(args, "text") ?: return@AgentTool ToolResult.Err("Нужен text")
                    sendTelegram(chat, text)
                },
            ),
            AgentTool(
                name = UI_ACTION,
                description = "Выполнить семантическое действие на элементе экрана " +
                    "(click/tap/set_text/set_toggle/ensure_checked/scroll/scroll_up/scroll_down/" +
                    "scroll_until_text/navigate_back). " +
                    "Цель: node/node_id ИЛИ selector (text/text_contains/content_desc/resource_id/" +
                    "class_name/clickable_only/index) — предпочтительнее selector, когда id может сдвинуться. " +
                    "Для Switch/SlidingButton/CompoundButton в списках (будильники) — ОБЯЗАТЕЛЬНО " +
                    "set_toggle / ensure_checked с checked=true|false (или desired=on|off): " +
                    "читает состояние до клика, кликает только если нужно, возвращает " +
                    "before/after/desired/verified. Можно row_time=HH:mm (+ row_subtitle). " +
                    "НЕ кликай Switch вслепую — это переключает туда-сюда. " +
                    "Для scroll* без цели — вертикальный scrollable-список " +
                    "(не горизонтальный pager/вкладки). " +
                    "scroll_until_text / scroll_until — скролл до текста/selector (direction down|up, " +
                    "max_scrolls 1..10, default 5). " +
                    "click/tap: можно x,y из vision без node. " +
                    "settle: normal (default) | fast | none — после действия ждёт стабилизации UI. " +
                    "Ответ уже содержит outcome (sent|not_sent|unknown), window_changed, app_changed " +
                    "и settled screen — НЕ вызывай сразу read_screen, если screen уже отвечает на вопрос. " +
                    "navigate_back (back) — системная «Назад». " +
                    "При неожиданном окне: оцени screen из ответа / read_screen, затем navigate_back / " +
                    "Закрыть, при необходимости open_app.",
                sensitivity = ToolSensitivity.SAFE,
                parameters = buildJsonObject {
                    put("type", "object")
                    putJsonObject("properties") {
                        putJsonObject("action") {
                            put("type", "string")
                            put(
                                "description",
                                "click | tap | set_text | set_toggle | ensure_checked | " +
                                    "scroll | scroll_up | scroll_down | " +
                                    "scroll_until_text | scroll_until | navigate_back (alias: back)",
                            )
                        }
                        putJsonObject("node") {
                            put("type", "integer")
                            put(
                                "description",
                                "Distilled node id. Optional for scroll* — vertical list target used. " +
                                    "Optional for click/tap when selector or x,y are provided.",
                            )
                        }
                        putJsonObject("node_id") {
                            put("type", "integer")
                            put("description", "Alias for node.")
                        }
                        putJsonObject("selector") {
                            put("type", "object")
                            put(
                                "description",
                                "Semantic node selector (preferred when node ids may shift).",
                            )
                            putJsonObject("properties") {
                                putJsonObject("text") {
                                    put("type", "string")
                                    put("description", "Exact text match (case-insensitive).")
                                }
                                putJsonObject("text_contains") {
                                    put("type", "string")
                                    put("description", "Substring text match (case-insensitive).")
                                }
                                putJsonObject("content_desc") {
                                    put("type", "string")
                                    put("description", "Exact or substring contentDescription match.")
                                }
                                putJsonObject("resource_id") {
                                    put("type", "string")
                                    put(
                                        "description",
                                        "Exact or suffix resource id (e.g. send_btn or id/send_btn).",
                                    )
                                }
                                putJsonObject("class_name") {
                                    put("type", "string")
                                    put("description", "Exact or simple class suffix (e.g. Button).")
                                }
                                putJsonObject("clickable_only") {
                                    put("type", "boolean")
                                    put("description", "If true, only clickable nodes match.")
                                }
                                putJsonObject("index") {
                                    put("type", "integer")
                                    put("description", "0-based index among matches (default 0).")
                                }
                            }
                        }
                        putJsonObject("text_contains") {
                            put("type", "string")
                            put("description", "Flat alias for selector.text_contains.")
                        }
                        putJsonObject("content_desc") {
                            put("type", "string")
                            put("description", "Flat alias for selector.content_desc.")
                        }
                        putJsonObject("resource_id") {
                            put("type", "string")
                            put("description", "Flat alias for selector.resource_id.")
                        }
                        putJsonObject("class_name") {
                            put("type", "string")
                            put("description", "Flat alias for selector.class_name.")
                        }
                        putJsonObject("clickable_only") {
                            put("type", "boolean")
                            put("description", "Flat alias for selector.clickable_only.")
                        }
                        putJsonObject("index") {
                            put("type", "integer")
                            put("description", "Flat alias for selector.index.")
                        }
                        putJsonObject("x") {
                            put("type", "integer")
                            put(
                                "description",
                                "Screen-pixel X for click/tap from vision coordinates (optional).",
                            )
                        }
                        putJsonObject("y") {
                            put("type", "integer")
                            put(
                                "description",
                                "Screen-pixel Y for click/tap from vision coordinates (optional).",
                            )
                        }
                        putJsonObject("direction") {
                            put("type", "string")
                            put(
                                "description",
                                "Scroll / scroll_until direction: down|up|forward|backward",
                            )
                        }
                        putJsonObject("max_scrolls") {
                            put("type", "integer")
                            put(
                                "description",
                                "For scroll_until_text: max scroll steps (default 5, clamped 1..10).",
                            )
                        }
                        putJsonObject("settle") {
                            put("type", "string")
                            put(
                                "description",
                                "Post-action settle: normal (default) | fast | none",
                            )
                        }
                        putJsonObject("text") {
                            put("type", "string")
                            put(
                                "description",
                                "For set_text: typed string. For scroll_until_text: target text. " +
                                    "For set_toggle: optional HH:mm row time alias.",
                            )
                        }
                        putJsonObject("checked") {
                            put("type", "boolean")
                            put(
                                "description",
                                "Desired switch state for set_toggle / ensure_checked (true=ON).",
                            )
                        }
                        putJsonObject("desired") {
                            put("type", "string")
                            put(
                                "description",
                                "Alias for checked: on|off|true|false|вкл|выкл.",
                            )
                        }
                        putJsonObject("row_time") {
                            put("type", "string")
                            put(
                                "description",
                                "HH:mm of the alarm/list row whose switch to set.",
                            )
                        }
                        putJsonObject("row_subtitle") {
                            put("type", "string")
                            put(
                                "description",
                                "Optional subtitle hint to disambiguate duplicate times.",
                            )
                        }
                    }
                    put("required", kotlinx.serialization.json.JsonArray(listOf(kotlinx.serialization.json.JsonPrimitive("action"))))
                },
                execute = { args, _ -> uiAction(args) },
            ),
            AgentTool(
                name = READ_SCREEN,
                description = "Прочитать сжатое описание текущего экрана (приложение за оверлеем Vox)",
                sensitivity = ToolSensitivity.SAFE,
                parameters = buildJsonObject {
                    put("type", "object")
                    putJsonObject("properties") { }
                },
                execute = { _, ctx -> readScreen(ctx) },
            ),
            AgentTool(
                name = ANALYZE_SCREEN_VISION,
                description = "ФОЛЛБЭК: визуальный анализ экрана по скриншоту (vision LLM). " +
                    "Сначала ВСЕГДА пробуй read_screen. Вызывай analyze_screen_vision ТОЛЬКО если: " +
                    "(1) последнее read_screen пустое/редкое (≤3 узлов / нет кликабельного текста), " +
                    "ИЛИ (2) ui_action зациклился без изменений экрана, " +
                    "ИЛИ (3) пользователь явно просит осмотреть экран визуально / по скриншоту. " +
                    "Параметр question — краткий вопрос (что найти/описать). " +
                    "Ответ — компактный текст и приблизительные координаты (x,y) для ui_action tap. " +
                    "НЕ зачитывай весь анализ вслух, если пользователь не просил прочитать экран. " +
                    "Требует включения Vision-фоллбэка в Настройках (по умолчанию выключен).",
                sensitivity = ToolSensitivity.SAFE,
                parameters = buildJsonObject {
                    put("type", "object")
                    putJsonObject("properties") {
                        putJsonObject("question") {
                            put("type", "string")
                            put(
                                "description",
                                "What to look for / describe on the screenshot " +
                                    "(e.g. “где кнопка Заказать?”, “список товаров на экране”).",
                            )
                        }
                    }
                    put(
                        "required",
                        kotlinx.serialization.json.JsonArray(
                            listOf(kotlinx.serialization.json.JsonPrimitive("question")),
                        ),
                    )
                },
                execute = { args, ctx ->
                    val question = Args.string(args, "question")
                        ?: Args.string(args, "q")
                        ?: Args.string(args, "prompt")
                        ?: return@AgentTool ToolResult.Err("Нужен question")
                    analyzeScreenVision(question, ctx)
                },
            ),
            AgentTool(
                name = CALL_CONTACT,
                description = "Позвонить контакту по СОТОВОЙ СВЯЗИ (телефонный звонок) сразу, без подтверждения. " +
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
            ),
            AgentTool(
                name = CALL_TELEGRAM,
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
            ),
            AgentTool(
                name = GET_CURRENT_TIME,
                description = "Узнать текущие локальные дату и время",
                sensitivity = ToolSensitivity.SAFE,
                parameters = buildJsonObject {
                    put("type", "object")
                    putJsonObject("properties") { }
                },
                execute = { _, _ -> getCurrentTime() },
            ),
            AgentTool(
                name = SET_ALARM,
                description = "Поставить будильник через системный Intent AlarmClock (SAFE). " +
                    "Для «поставь будильник на 16:30» / «set alarm for 4:30 PM» — " +
                    "сразу вызови set_alarm. hour = час 0–23, minute = минуты 0–59, " +
                    "message — опциональная подпись. Надёжнее, чем open_app + клики по экрану. " +
                    "Если на экране уже есть однократный будильник на это время, он будет включён без дубликата. " +
                    "Для включения/выключения существующего будильника используй ui_action set_toggle. " +
                    "Результат может быть status=UI_CONFIRMATION_REQUIRED — тогда будильник ещё НЕ сохранён: " +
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
            ),
            AgentTool(
                name = SET_TIMER,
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
            ),
            AgentTool(
                name = GET_WEATHER,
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
            ),
            AgentTool(
                name = REMEMBER_FACT,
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
                    val text = Args.string(args, "text") ?: return@AgentTool ToolResult.Err("Нужен text")
                    rememberFact(text)
                },
            ),
            AgentTool(
                name = FORGET_FACT,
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
            ),
            AgentTool(
                name = CREATE_NOTE,
                description = "Создать заметку в приложении заметок. " +
                    "body — ВСЕГДА полный диктуемый/продиктованный текст (тело заметки). " +
                    "title — короткий заголовок: передай явный заголовок пользователя " +
                    "(«назови …», «с заголовком …»), иначе сам придумай короткий заголовок по смыслу body. " +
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
            ),
            AgentTool(
                name = COMPOSE_EMAIL,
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
            ),
            AgentTool(
                name = OPEN_URL,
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
            ),
            AgentTool(
                name = WAIT_FOR,
                description = "Подождать появления текста/элемента или foreground-пакета " +
                    "(loading, диалог, запуск приложения). " +
                    "Параметры: package_name и/или text / text_contains / content_desc / resource_id; " +
                    "timeout_ms (default 5000, clamp 500..10000). " +
                    "Поллинг ~200–250мс; сразу выходит при match / timeout / pause. " +
                    "Предпочтительнее слепых кликов и циклов read_screen. " +
                    "Возвращает matched, elapsed_ms, package_name, matched_node_id?, screen.",
                sensitivity = ToolSensitivity.SAFE,
                parameters = buildJsonObject {
                    put("type", "object")
                    putJsonObject("properties") {
                        putJsonObject("package_name") {
                            put("type", "string")
                            put("description", "Wait until this package is foreground.")
                        }
                        putJsonObject("text") {
                            put("type", "string")
                            put("description", "Exact text match (case-insensitive).")
                        }
                        putJsonObject("text_contains") {
                            put("type", "string")
                            put("description", "Substring text match (case-insensitive).")
                        }
                        putJsonObject("content_desc") {
                            put("type", "string")
                            put("description", "Match contentDescription.")
                        }
                        putJsonObject("resource_id") {
                            put("type", "string")
                            put("description", "Exact or suffix resource id.")
                        }
                        putJsonObject("timeout_ms") {
                            put("type", "integer")
                            put("description", "Timeout in ms (default 5000, clamped 500..10000).")
                        }
                        putJsonObject("selector") {
                            put("type", "object")
                            put("description", "Optional nested selector object.")
                        }
                    }
                },
                execute = { args, _ -> waitFor(args) },
            ),
            AgentTool(
                name = UPDATE_PROGRESS,
                description = "Зафиксировать цель, критерий завершения и краткий прогресс многошаговой задачи. " +
                    "Вызывай в начале UI/device задачи и обновляй после важных шагов. " +
                    "goal — конечная цель; completion_criteria — как проверить успех " +
                    "(например «будильник 16:30 в списке и включён», «письмо в Отправленных»); " +
                    "done_step — что только что сделано; remaining — что осталось; current_step — текущий шаг.",
                sensitivity = ToolSensitivity.SAFE,
                parameters = buildJsonObject {
                    put("type", "object")
                    putJsonObject("properties") {
                        putJsonObject("goal") {
                            put("type", "string")
                            put("description", "Конечная цель задачи")
                        }
                        putJsonObject("completion_criteria") {
                            put("type", "string")
                            put("description", "Явный критерий завершения / проверки")
                        }
                        putJsonObject("done_step") {
                            put("type", "string")
                            put("description", "Кратко: только что выполненный шаг")
                        }
                        putJsonObject("remaining") {
                            put("type", "string")
                            put("description", "Что ещё нужно для критерия завершения")
                        }
                        putJsonObject("current_step") {
                            put("type", "string")
                            put("description", "Текущий шаг")
                        }
                    }
                },
                execute = { args, _ -> updateProgress(args) },
            ),
            AgentTool(
                name = LIST_PLAN_TASKS,
                description = "Показать будущие и запаузенные задачи из «Плана» " +
                    "(включая последний выполненный шаг). SAFE.",
                sensitivity = ToolSensitivity.SAFE,
                parameters = buildJsonObject {
                    put("type", "object")
                    putJsonObject("properties") { }
                },
                execute = { _, _ -> listPlanTasks() },
            ),
            AgentTool(
                name = ADD_PLAN_TASK,
                description = "Добавить задачу в «План» на будущее. SAFE. " +
                    "title — короткое название, details — инструкция/описание, " +
                    "scheduled_note — опциональная пометка времени/условия.",
                sensitivity = ToolSensitivity.SAFE,
                parameters = buildJsonObject {
                    put("type", "object")
                    putJsonObject("properties") {
                        putJsonObject("title") {
                            put("type", "string")
                            put("description", "Короткое название задачи")
                        }
                        putJsonObject("details") {
                            put("type", "string")
                            put("description", "Инструкция или описание задачи")
                        }
                        putJsonObject("scheduled_note") {
                            put("type", "string")
                            put("description", "Опциональная пометка времени/условия")
                        }
                    }
                    put(
                        "required",
                        kotlinx.serialization.json.JsonArray(
                            listOf(
                                kotlinx.serialization.json.JsonPrimitive("title"),
                                kotlinx.serialization.json.JsonPrimitive("details"),
                            ),
                        ),
                    )
                },
                execute = { args, _ ->
                    val title = Args.string(args, "title")
                        ?: return@AgentTool ToolResult.Err("Нужен title")
                    val details = Args.string(args, "details")
                        ?: Args.string(args, "instruction")
                        ?: return@AgentTool ToolResult.Err("Нужен details")
                    val note = Args.string(args, "scheduled_note")
                        ?: Args.string(args, "note")
                    addPlanTask(title, details, note)
                },
            ),
            AgentTool(
                name = EDIT_PLAN_TASK,
                description = "Изменить существующую задачу плана по id или названию. SAFE.",
                sensitivity = ToolSensitivity.SAFE,
                parameters = buildJsonObject {
                    put("type", "object")
                    putJsonObject("properties") {
                        putJsonObject("id_or_title") {
                            put("type", "string")
                            put("description", "Id или название задачи")
                        }
                        putJsonObject("title") {
                            put("type", "string")
                        }
                        putJsonObject("details") {
                            put("type", "string")
                        }
                        putJsonObject("scheduled_note") {
                            put("type", "string")
                        }
                    }
                    put(
                        "required",
                        kotlinx.serialization.json.JsonArray(
                            listOf(kotlinx.serialization.json.JsonPrimitive("id_or_title")),
                        ),
                    )
                },
                execute = { args, _ ->
                    val idOrTitle = Args.string(args, "id_or_title")
                        ?: Args.string(args, "id")
                        ?: return@AgentTool ToolResult.Err("Нужен id_or_title")
                    editPlanTask(
                        idOrTitle,
                        Args.string(args, "title") ?: Args.string(args, "new_title"),
                        Args.string(args, "details") ?: Args.string(args, "instruction"),
                        Args.string(args, "scheduled_note") ?: Args.string(args, "note"),
                    )
                },
            ),
            AgentTool(
                name = DELETE_PLAN_TASK,
                description = "Удалить задачу из плана по id или названию. " +
                    "ДЕСТРУКТИВНО: требует голосового подтверждения «подтверждаю». " +
                    "Сразу вызывай tool — НЕ спрашивай подтверждение обычным текстом с tools=[].",
                sensitivity = ToolSensitivity.SENSITIVE,
                parameters = buildJsonObject {
                    put("type", "object")
                    putJsonObject("properties") {
                        putJsonObject("id_or_title") {
                            put("type", "string")
                            put("description", "Id или название задачи")
                        }
                    }
                    put(
                        "required",
                        kotlinx.serialization.json.JsonArray(
                            listOf(kotlinx.serialization.json.JsonPrimitive("id_or_title")),
                        ),
                    )
                },
                execute = { args, _ ->
                    val idOrTitle = Args.string(args, "id")
                        ?: Args.string(args, "id_or_title")
                        ?: Args.string(args, "title")
                        ?: Args.string(args, "query")
                        ?: return@AgentTool ToolResult.Err("Нужен id_or_title")
                    deletePlanTask(
                        idOrTitle,
                        Args.string(args, "confirmed_title"),
                        Args.string(args, "confirmed_details"),
                    )
                },
            ),
            AgentTool(
                name = PAUSE_CURRENT_TASK,
                description = "Поставить текущее выполнение ассистента на паузу и сохранить в «План». " +
                    "Для «пауза», «поставь на паузу», «останови пока». SAFE.",
                sensitivity = ToolSensitivity.SAFE,
                parameters = buildJsonObject {
                    put("type", "object")
                    putJsonObject("properties") { }
                },
                execute = { _, _ -> pauseCurrentTask() },
            ),
            AgentTool(
                name = GET_LAST_ACTION,
                description = "Сообщить последний выполненный шаг и статус текущей/запаузенной задачи. " +
                    "Для «что делалось последнее?», «на чём остановились?». SAFE.",
                sensitivity = ToolSensitivity.SAFE,
                parameters = buildJsonObject {
                    put("type", "object")
                    putJsonObject("properties") { }
                },
                execute = { _, _ -> getLastAction() },
            ),
            AgentTool(
                name = RESUME_PLAN_TASK,
                description = "Продолжить запаузенную (или выбранную) задачу из «Плана». " +
                    "Для «продолжи», «продолжай задачу». SAFE. " +
                    "Если id/название не указаны — бери последнюю запаузенную.",
                sensitivity = ToolSensitivity.SAFE,
                parameters = buildJsonObject {
                    put("type", "object")
                    putJsonObject("properties") {
                        putJsonObject("id_or_title") {
                            put("type", "string")
                            put("description", "Опционально: id или название задачи")
                        }
                    }
                },
                execute = { args, _ ->
                    val idOrTitle = Args.string(args, "id_or_title")
                        ?: Args.string(args, "id")
                        ?: Args.string(args, "title")
                    resumePlanTask(idOrTitle)
                },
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

    fun int(argsJson: String, key: String): Int? {
        val raw = string(argsJson, key)?.trim().orEmpty()
        if (raw.isEmpty()) return null
        raw.toIntOrNull()?.let { return it }
        // Some models emit "16.0".
        return raw.toDoubleOrNull()?.toInt()
    }
}
