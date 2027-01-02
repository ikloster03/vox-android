package ru.vox.core.agent

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * Native offline Vox Tasks tools (SQLite). Wired from the app when Tasks default is Vox
 * or the user targets built-in tasks.
 */
object VoxTasksTools {
    const val CREATE = "vox_tasks_create"
    const val LIST = "vox_tasks_list"
    const val UPDATE = "vox_tasks_update"
    const val DELETE = "vox_tasks_delete"
    const val PROJECTS = "vox_tasks_projects"
    const val SHARE = "vox_tasks_share"

    val ALL_NAMES: Set<String> = setOf(CREATE, LIST, UPDATE, DELETE, PROJECTS, SHARE)

    fun tools(
        create: suspend (
            title: String,
            description: String?,
            project: String?,
            startTime: String?,
            endTime: String?,
            deadline: String?,
        ) -> ToolResult = { title, _, _, _, _, _ ->
            ToolResult.Ok("Создана задача: $title")
        },
        list: suspend (
            project: String?,
            includeCompleted: Boolean,
            query: String?,
            dueFilter: String?,
        ) -> ToolResult = { _, _, _, _ ->
            ToolResult.Ok("Задач нет.")
        },
        update: suspend (
            taskIdOrTitle: String,
            title: String?,
            description: String?,
            project: String?,
            startTime: String?,
            endTime: String?,
            deadline: String?,
            isCompleted: Boolean?,
        ) -> ToolResult = { id, _, _, _, _, _, _, _ ->
            ToolResult.Ok("Обновлена задача: $id")
        },
        delete: suspend (taskIdOrTitle: String) -> ToolResult = { id ->
            ToolResult.Ok("Удалена задача: $id")
        },
        projects: suspend (
            action: String,
            name: String?,
            newName: String?,
        ) -> ToolResult = { action, name, _ ->
            ToolResult.Ok("projects $action ${name.orEmpty()}")
        },
        share: suspend (
            taskIdsOrProject: String,
            channel: String?,
        ) -> ToolResult = { target, _ ->
            ToolResult.Ok("Шеринг задач: $target (лист отправки открыт, доставка не подтверждена)")
        },
        deleteBoundProject: (suspend (Long, String) -> ToolResult)? = null,
    ): List<AgentTool> = listOf(
        createTool(create),
        listTool(list),
        updateTool(update),
        deleteTool(delete),
        projectsTool(projects, deleteBoundProject),
        shareTool(share),
    )

    private fun createTool(
        create: suspend (
            title: String,
            description: String?,
            project: String?,
            startTime: String?,
            endTime: String?,
            deadline: String?,
        ) -> ToolResult,
    ) = AgentTool(
        name = CREATE,
        description = "Создать задачу во встроенном офлайн-списке Vox (SQLite). SAFE. " +
            "Когда «Задачи» по умолчанию = Vox — вызывай СРАЗУ вместо open_app. " +
            "project — имя группы (создаст, если нет). " +
            "start_time / end_time / deadline — ISO-8601 или «завтра», «сегодня в 18:00».",
        sensitivity = ToolSensitivity.SAFE,
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("title") {
                    put("type", "string")
                    put("description", "Название задачи")
                }
                putJsonObject("description") { put("type", "string") }
                putJsonObject("project") {
                    put("type", "string")
                    put("description", "Имя проекта/группы")
                }
                putJsonObject("start_time") { put("type", "string") }
                putJsonObject("end_time") { put("type", "string") }
                putJsonObject("deadline") { put("type", "string") }
            }
            put("required", JsonArray(listOf(JsonPrimitive("title"))))
        },
        execute = { args, _ ->
            val title = Args.string(args, "title")
                ?: return@AgentTool ToolResult.Err("Нужен title")
            create(
                title,
                Args.string(args, "description"),
                Args.string(args, "project"),
                Args.string(args, "start_time") ?: Args.string(args, "start"),
                Args.string(args, "end_time") ?: Args.string(args, "end"),
                Args.string(args, "deadline") ?: Args.string(args, "due"),
            )
        },
    )

    private fun listTool(
        list: suspend (
            project: String?,
            includeCompleted: Boolean,
            query: String?,
            dueFilter: String?,
        ) -> ToolResult,
    ) = AgentTool(
        name = LIST,
        description = "Список задач/проектов Vox (офлайн). SAFE. " +
            "due_filter: any|has_deadline|overdue|due_today|due_this_week|no_deadline.",
        sensitivity = ToolSensitivity.SAFE,
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("project") { put("type", "string") }
                putJsonObject("include_completed") { put("type", "boolean") }
                putJsonObject("query") { put("type", "string") }
                putJsonObject("due_filter") { put("type", "string") }
            }
        },
        execute = { args, _ ->
            val include = Args.string(args, "include_completed")
                ?.equals("true", ignoreCase = true) == true
            list(
                Args.string(args, "project"),
                include,
                Args.string(args, "query"),
                Args.string(args, "due_filter"),
            )
        },
    )

    private fun updateTool(
        update: suspend (
            taskIdOrTitle: String,
            title: String?,
            description: String?,
            project: String?,
            startTime: String?,
            endTime: String?,
            deadline: String?,
            isCompleted: Boolean?,
        ) -> ToolResult,
    ) = AgentTool(
        name = UPDATE,
        description = "Изменить задачу Vox по id или названию. SAFE. " +
            "is_completed true/false — отметить выполненной / вернуть в активные.",
        sensitivity = ToolSensitivity.SAFE,
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("task_id_or_title") { put("type", "string") }
                putJsonObject("title") { put("type", "string") }
                putJsonObject("description") { put("type", "string") }
                putJsonObject("project") { put("type", "string") }
                putJsonObject("start_time") { put("type", "string") }
                putJsonObject("end_time") { put("type", "string") }
                putJsonObject("deadline") { put("type", "string") }
                putJsonObject("is_completed") { put("type", "boolean") }
            }
            put("required", JsonArray(listOf(JsonPrimitive("task_id_or_title"))))
        },
        execute = { args, _ ->
            val idOrTitle = Args.string(args, "task_id_or_title")
                ?: Args.string(args, "id_or_title")
                ?: Args.string(args, "id")
                ?: Args.string(args, "title")
                ?: return@AgentTool ToolResult.Err("Нужен task_id_or_title")
            val completedRaw = Args.string(args, "is_completed")
            val completed = when {
                completedRaw == null -> null
                completedRaw.equals("true", true) || completedRaw == "1" -> true
                completedRaw.equals("false", true) || completedRaw == "0" -> false
                else -> null
            }
            update(
                idOrTitle,
                Args.string(args, "title") ?: Args.string(args, "new_title"),
                Args.string(args, "description"),
                Args.string(args, "project"),
                Args.string(args, "start_time"),
                Args.string(args, "end_time"),
                Args.string(args, "deadline"),
                completed,
            )
        },
    )

    private fun deleteTool(delete: suspend (taskIdOrTitle: String) -> ToolResult) = AgentTool(
        name = DELETE,
        description = "Удалить задачу Vox по id или названию. " +
            "ДЕСТРУКТИВНО: требует голосового подтверждения «подтверждаю». " +
            "Сразу вызывай tool — НЕ спрашивай подтверждение обычным текстом с tools=[].",
        sensitivity = ToolSensitivity.SENSITIVE,
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("task_id_or_title") { put("type", "string") }
            }
            put("required", JsonArray(listOf(JsonPrimitive("task_id_or_title"))))
        },
        execute = { args, _ ->
            val idOrTitle = Args.string(args, "task_id_or_title")
                ?: Args.string(args, "id_or_title")
                ?: Args.string(args, "id")
                ?: Args.string(args, "title")
                ?: Args.string(args, "query")
                ?: return@AgentTool ToolResult.Err("Нужен task_id_or_title")
            delete(idOrTitle)
        },
    )

    private fun projectsTool(
        projects: suspend (
            action: String,
            name: String?,
            newName: String?,
        ) -> ToolResult,
        deleteBoundProject: (suspend (Long, String) -> ToolResult)?,
    ) = AgentTool(
        name = PROJECTS,
        description = "Управление проектами/группами задач Vox. " +
            "action: list|create|rename|delete. " +
            "delete — ДЕСТРУКТИВНО, требует подтверждения «подтверждаю».",
        sensitivity = ToolSensitivity.SAFE,
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("action") {
                    put("type", "string")
                    put("description", "list|create|rename|delete")
                }
                putJsonObject("name") { put("type", "string") }
                putJsonObject("new_name") { put("type", "string") }
            }
            put("required", JsonArray(listOf(JsonPrimitive("action"))))
        },
        execute = { args, _ ->
            val action = Args.string(args, "action")
                ?: return@AgentTool ToolResult.Err("Нужен action")
            if (action.trim().equals("delete", ignoreCase = true) &&
                deleteBoundProject != null
            ) {
                val id = Args.string(args, "id")?.toLongOrNull()
                    ?: return@AgentTool ToolResult.Err("Не указан id")
                val name =
                    Args.string(args, "name")
                        ?: return@AgentTool ToolResult.Err("Не указано имя")
                return@AgentTool deleteBoundProject(id, name)
            }
            projects(
                action,
                Args.string(args, "name"),
                Args.string(args, "new_name"),
            )
        },
    )

    private fun shareTool(
        share: suspend (
            taskIdsOrProject: String,
            channel: String?,
        ) -> ToolResult,
    ) = AgentTool(
        name = SHARE,
        description = "Подготовить текст задач Vox и открыть отправку " +
            "(мессенджер / почта / ACTION_SEND). SAFE. " +
            "task_ids_or_project — id через запятую, название задачи или имя проекта. " +
            "НЕ говори «отправлено», пока реальная отправка не подтверждена.",
        sensitivity = ToolSensitivity.SAFE,
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("task_ids_or_project") { put("type", "string") }
                putJsonObject("channel") {
                    put("type", "string")
                    put("description", "messenger|mail|system (опционально)")
                }
            }
            put("required", JsonArray(listOf(JsonPrimitive("task_ids_or_project"))))
        },
        execute = { args, _ ->
            val target = Args.string(args, "task_ids_or_project")
                ?: Args.string(args, "target")
                ?: return@AgentTool ToolResult.Err("Нужен task_ids_or_project")
            share(target, Args.string(args, "channel"))
        },
    )

    /** True when [vox_tasks_projects] args request a destructive delete. */
    fun isProjectsDelete(arguments: String): Boolean {
        val action = Args.string(arguments, "action")?.trim()?.lowercase().orEmpty()
        return action == "delete"
    }
}
