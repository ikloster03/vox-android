package ru.vox.core.agent

import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

internal object PlanTools {
    fun updateProgress(updateProgress: suspend (String) -> ToolResult): AgentTool = AgentTool(
        name = BuiltinTools.UPDATE_PROGRESS,
        description =
        "Зафиксировать цель, критерий завершения и краткий прогресс многошаговой задачи. " +
            "Вызывай в начале UI/device задачи и обновляй после важных шагов. " +
            "goal — конечная цель; completion_criteria — как проверить успех " +
            "(например «будильник 16:30 в списке и включён», «письмо в Отправленных»); " +
            "done_step — что только что сделано; remaining " +
            "— что осталось; current_step — текущий шаг.",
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
    )

    fun listPlanTasks(listPlanTasks: suspend () -> ToolResult): AgentTool = AgentTool(
        name = BuiltinTools.LIST_PLAN_TASKS,
        description = "Показать будущие и запаузенные задачи из «Плана» " +
            "(включая последний выполненный шаг). SAFE.",
        sensitivity = ToolSensitivity.SAFE,
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") { }
        },
        execute = { _, _ -> listPlanTasks() },
    )

    fun addPlanTask(addPlanTask: suspend (String, String, String?) -> ToolResult): AgentTool =
        AgentTool(
            name = BuiltinTools.ADD_PLAN_TASK,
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
        )

    fun editPlanTask(
        editPlanTask: suspend (String, String?, String?, String?) -> ToolResult,
    ): AgentTool = AgentTool(
        name = BuiltinTools.EDIT_PLAN_TASK,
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
    )

    fun deletePlanTask(
        deletePlanTask: suspend (String, String?, String?) -> ToolResult,
    ): AgentTool = AgentTool(
        name = BuiltinTools.DELETE_PLAN_TASK,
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
    )

    fun pauseCurrentTask(pauseCurrentTask: suspend () -> ToolResult): AgentTool = AgentTool(
        name = BuiltinTools.PAUSE_CURRENT_TASK,
        description =
        "Поставить текущее выполнение ассистента на паузу и сохранить в «План». " +
            "Для «пауза», «поставь на паузу», «останови пока». SAFE.",
        sensitivity = ToolSensitivity.SAFE,
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") { }
        },
        execute = { _, _ -> pauseCurrentTask() },
    )

    fun getLastAction(getLastAction: suspend () -> ToolResult): AgentTool = AgentTool(
        name = BuiltinTools.GET_LAST_ACTION,
        description =
        "Сообщить последний выполненный шаг и статус текущей/запаузенной задачи. " +
            "Для «что делалось последнее?», «на чём остановились?». SAFE.",
        sensitivity = ToolSensitivity.SAFE,
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") { }
        },
        execute = { _, _ -> getLastAction() },
    )

    fun resumePlanTask(resumePlanTask: suspend (String?) -> ToolResult): AgentTool = AgentTool(
        name = BuiltinTools.RESUME_PLAN_TASK,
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
    )
}
