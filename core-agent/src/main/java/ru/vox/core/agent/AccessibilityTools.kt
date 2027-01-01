package ru.vox.core.agent

import kotlinx.serialization.json.JsonObjectBuilder
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

internal object AccessibilityTools {
    fun uiAction(uiAction: suspend (String) -> ToolResult): AgentTool = AgentTool(
        name = BuiltinTools.UI_ACTION,
        description = "Выполнить семантическое действие на элементе экрана " +
            "(click/tap/set_text/set_toggle/ensure_checked/scroll/scroll_up/scroll_down/" +
            "scroll_until_text/navigate_back). " +
            "Цель: node/node_id ИЛИ selector (text/text_contains/content_desc/resource_id/" +
            "class_name/clickable_only/index) — предпочтительнее " +
            "selector, когда id может сдвинуться. " +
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
            "и settled screen — НЕ вызывай сразу read_screen, " +
            "если screen уже отвечает на вопрос. " +
            "navigate_back (back) — системная «Назад». " +
            "При неожиданном окне: оцени screen из ответа / read_screen, затем navigate_back / " +
            "Закрыть, при необходимости open_app.",
        sensitivity = ToolSensitivity.SAFE,
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                actionTarget()
                selector()
                selectorAliases()
                gesture()
                inputAndToggle()
            }
            put(
                "required",
                kotlinx.serialization.json.JsonArray(
                    listOf(kotlinx.serialization.json.JsonPrimitive("action")),
                ),
            )
        },
        execute = { args, _ -> uiAction(args) },
    )

    private fun JsonObjectBuilder.actionTarget() {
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
    }

    private fun JsonObjectBuilder.selector() {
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
    }

    private fun JsonObjectBuilder.selectorAliases() {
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
    }

    private fun JsonObjectBuilder.gesture() {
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
    }

    private fun JsonObjectBuilder.inputAndToggle() {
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

    fun readScreen(readScreen: suspend (ToolContext) -> ToolResult): AgentTool = AgentTool(
        name = BuiltinTools.READ_SCREEN,
        description = "Прочитать сжатое описание текущего экрана (приложение за оверлеем Vox)",
        sensitivity = ToolSensitivity.SAFE,
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") { }
        },
        execute = { _, ctx -> readScreen(ctx) },
    )

    fun analyzeScreenVision(
        analyzeScreenVision: suspend (String, ToolContext) -> ToolResult,
    ): AgentTool = AgentTool(
        name = BuiltinTools.ANALYZE_SCREEN_VISION,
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
    )

    fun waitFor(waitFor: suspend (String) -> ToolResult): AgentTool = AgentTool(
        name = BuiltinTools.WAIT_FOR,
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
    )
}
