package ru.vox.assistant.data.tasks

import android.content.Context
import android.content.Intent
import java.time.ZoneId
import ru.vox.assistant.data.defaultapps.DefaultAppCategory
import ru.vox.assistant.data.defaultapps.DefaultAppsStore
import ru.vox.assistant.data.defaultapps.VoxBuiltInApps
import ru.vox.core.agent.ToolResult
import ru.vox.core.data.tasks.OptionalLong
import ru.vox.core.data.tasks.OptionalProjectRef
import ru.vox.core.data.tasks.OptionalString
import ru.vox.core.data.tasks.TaskDateTimeParser
import ru.vox.core.data.tasks.TaskDueFilter
import ru.vox.core.data.tasks.TaskListFilter
import ru.vox.core.data.tasks.TaskPatch
import ru.vox.core.data.tasks.VoxTask
import ru.vox.core.data.tasks.VoxTasksStore

/**
 * App-side executor for [ru.vox.core.agent.VoxTasksTools].
 */
class VoxTasksAgentBridge(
    private val store: VoxTasksStore,
    private val zoneId: () -> ZoneId = { ZoneId.systemDefault() },
) {
    suspend fun create(
        title: String,
        description: String?,
        project: String?,
        startTime: String?,
        endTime: String?,
        deadline: String?,
    ): ToolResult {
        val projectId = project?.trim()?.takeIf { it.isNotEmpty() }?.let {
            store.getOrCreateProject(it).id
        }
        val zone = zoneId()
        val task = store.createTask(
            title = title,
            description = description,
            projectId = projectId,
            startTimeMs = TaskDateTimeParser.parse(startTime, zone),
            endTimeMs = TaskDateTimeParser.parse(endTime, zone),
            deadlineMs = TaskDateTimeParser.parse(deadline, zone),
        )
        val projectPart = task.projectName?.let { " (проект «$it»)" }.orEmpty()
        return ToolResult.Ok("Создана задача #${task.id}: «${task.title}»$projectPart")
    }

    suspend fun list(
        project: String?,
        includeCompleted: Boolean,
        query: String?,
        dueFilter: String?,
    ): ToolResult {
        val projectId = resolveProjectId(project)
        if (project != null && project.isNotBlank() && projectId == null) {
            return ToolResult.Err("Проект не найден: $project")
        }
        val filter = TaskListFilter(
            projectId = projectId,
            includeCompleted = includeCompleted,
            query = query,
            dueFilter = parseDue(dueFilter),
        )
        val tasks = store.listTasks(filter)
        if (tasks.isEmpty()) {
            val projects = store.listProjects()
            val projectLine = if (projects.isEmpty()) {
                "Проектов нет."
            } else {
                "Проекты: " + projects.joinToString(", ") { it.name }
            }
            return ToolResult.Ok("Активных задач нет. $projectLine")
        }
        val lines = tasks.take(30).map { t ->
            val mark = if (t.isCompleted) "✓" else "•"
            val meta = buildList {
                t.projectName?.let { add(it) }
                t.deadlineMs?.let { add("до ${formatShort(it)}") }
            }.joinToString(", ")
            val metaPart = if (meta.isNotEmpty()) " ($meta)" else ""
            "$mark #${t.id} ${t.title}$metaPart"
        }
        val more = if (tasks.size > 30) "\n…ещё ${tasks.size - 30}" else ""
        return ToolResult.Ok(lines.joinToString("\n") + more)
    }

    suspend fun update(
        taskIdOrTitle: String,
        title: String?,
        description: String?,
        project: String?,
        startTime: String?,
        endTime: String?,
        deadline: String?,
        isCompleted: Boolean?,
    ): ToolResult {
        val task = resolveTask(taskIdOrTitle)
            ?: return ToolResult.Err("Задача не найдена: $taskIdOrTitle")
        val zone = zoneId()
        val projectPatch = when {
            project == null -> null
            project.isBlank() ||
                project.equals("none", true) ||
                project.equals("null", true) -> OptionalProjectRef(null)
            else -> OptionalProjectRef(store.getOrCreateProject(project).id)
        }
        val updated = store.updateTask(
            task.id,
            TaskPatch(
                title = title,
                description = description?.let { OptionalString(it) },
                project = projectPatch,
                startTimeMs = startTime?.let { OptionalLong(TaskDateTimeParser.parse(it, zone)) },
                endTimeMs = endTime?.let { OptionalLong(TaskDateTimeParser.parse(it, zone)) },
                deadlineMs = deadline?.let { OptionalLong(TaskDateTimeParser.parse(it, zone)) },
                isCompleted = isCompleted,
            ),
        ) ?: return ToolResult.Err("Не удалось обновить задачу")
        val done = if (updated.isCompleted) " (выполнена)" else ""
        return ToolResult.Ok("Обновлена задача #${updated.id}: «${updated.title}»$done")
    }

    suspend fun delete(taskIdOrTitle: String): ToolResult {
        val task = resolveTask(taskIdOrTitle)
            ?: return ToolResult.Err("Задача не найдена: $taskIdOrTitle")
        return if (store.deleteTask(task.id)) {
            ToolResult.Ok("Удалена задача #${task.id}: «${task.title}»")
        } else {
            ToolResult.Err("Не удалось удалить задачу")
        }
    }

    suspend fun resolveProject(name: String) =
        store.findProjectByName(name) ?: name.toLongOrNull()?.let { store.getProject(it) }

    suspend fun deleteBoundProject(id: Long, name: String): ToolResult {
        if (store.getProject(id)?.name != name) return ToolResult.Err("Проект изменён или удалён.")
        return if (store.deleteProject(id)) {
            ToolResult.Ok("Удалён проект «$name»")
        } else {
            ToolResult.Err("Не удалось удалить проект")
        }
    }

    suspend fun projects(action: String, name: String?, newName: String?): ToolResult {
        return when (action.trim().lowercase()) {
            "list" -> {
                val list = store.listProjects()
                if (list.isEmpty()) {
                    ToolResult.Ok("Проектов нет.")
                } else {
                    ToolResult.Ok(
                        list.joinToString("\n") { "#${it.id} ${it.name}" },
                    )
                }
            }
            "create" -> {
                val n = name?.trim().orEmpty()
                if (n.isEmpty()) return ToolResult.Err("Нужен name")
                val p = store.createProject(n)
                ToolResult.Ok("Создан проект #${p.id}: «${p.name}»")
            }
            "rename" -> {
                val n = name?.trim().orEmpty()
                val nn = newName?.trim().orEmpty()
                if (n.isEmpty() || nn.isEmpty()) {
                    return ToolResult.Err("Нужны name и new_name")
                }
                val existing = store.findProjectByName(n)
                    ?: n.toLongOrNull()?.let { store.getProject(it) }
                    ?: return ToolResult.Err("Проект не найден: $n")
                val renamed = store.renameProject(existing.id, nn)
                    ?: return ToolResult.Err("Не удалось переименовать (имя занято?)")
                ToolResult.Ok("Проект #${renamed.id} теперь «${renamed.name}»")
            }
            "delete" -> {
                val n = name?.trim().orEmpty()
                if (n.isEmpty()) return ToolResult.Err("Нужен name")
                val existing = store.findProjectByName(n)
                    ?: n.toLongOrNull()?.let { store.getProject(it) }
                    ?: return ToolResult.Err("Проект не найден: $n")
                if (!store.deleteProject(existing.id)) {
                    return ToolResult.Err("Не удалось удалить проект")
                }
                ToolResult.Ok("Удалён проект «${existing.name}» (задачи сохранены без проекта)")
            }
            else -> ToolResult.Err("Неизвестный action: $action (list|create|rename|delete)")
        }
    }

    suspend fun shareText(taskIdsOrProject: String): Pair<String, List<VoxTask>>? {
        val raw = taskIdsOrProject.trim()
        if (raw.isEmpty()) return null
        val byIds = raw.split(',', ' ')
            .map { it.trim() }
            .filter { it.isNotEmpty() }
            .mapNotNull { token -> token.toLongOrNull()?.let { store.getTask(it) } }
        if (byIds.isNotEmpty()) {
            val heading = if (byIds.size == 1) null else "Vox tasks"
            return store.formatTasksShareText(byIds, heading) to byIds
        }
        store.findProjectByName(raw)?.let { project ->
            val tasks = store.listTasks(
                TaskListFilter(projectId = project.id, includeCompleted = true),
            )
            return store.formatTasksShareText(tasks, "Project: ${project.name}") to tasks
        }
        store.findTaskByTitle(raw)?.let { task ->
            return store.formatTaskShareText(task) to listOf(task)
        }
        return null
    }

    private suspend fun resolveTask(idOrTitle: String): VoxTask? {
        val raw = idOrTitle.trim()
        raw.toLongOrNull()?.let { id -> store.getTask(id)?.let { return it } }
        return store.findTaskByTitle(raw)
    }

    private suspend fun resolveProjectId(project: String?): Long? {
        val raw = project?.trim().orEmpty()
        if (raw.isEmpty()) return null
        raw.toLongOrNull()?.let { id -> store.getProject(id)?.let { return it.id } }
        return store.findProjectByName(raw)?.id
    }

    private fun parseDue(raw: String?): TaskDueFilter = when (raw?.trim()?.lowercase()) {
        null, "", "any" -> TaskDueFilter.ANY
        "has_deadline", "deadline" -> TaskDueFilter.HAS_DEADLINE
        "overdue", "просроченные" -> TaskDueFilter.OVERDUE
        "due_today", "today", "сегодня" -> TaskDueFilter.DUE_TODAY
        "due_this_week", "week", "неделя" -> TaskDueFilter.DUE_THIS_WEEK
        "no_deadline" -> TaskDueFilter.NO_DEADLINE
        else -> TaskDueFilter.ANY
    }

    private fun formatShort(ms: Long): String {
        val zdt = java.time.Instant.ofEpochMilli(ms).atZone(zoneId())
        return "%02d.%02d %02d:%02d".format(
            zdt.dayOfMonth,
            zdt.monthValue,
            zdt.hour,
            zdt.minute,
        )
    }

    companion object {
        fun isUsingBuiltInTasks(defaultApps: DefaultAppsStore): Boolean {
            val selection = defaultApps.get(DefaultAppCategory.TASKS)
            return VoxBuiltInApps.isVoxPackage(selection?.packageName)
        }

        fun shareIntent(
            context: Context,
            text: String,
            channel: String?,
            defaultApps: DefaultAppsStore,
        ): ToolResult {
            val trimmed = text.trim()
            if (trimmed.isEmpty()) return ToolResult.Err("Нечего отправлять")
            val ch = channel?.trim()?.lowercase().orEmpty()
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_TEXT, trimmed)
                putExtra(Intent.EXTRA_SUBJECT, "Vox tasks")
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            when (ch) {
                "mail", "email", "почта" -> {
                    defaultApps.get(DefaultAppCategory.MAIL)?.packageName?.let {
                        intent.setPackage(it)
                    }
                }
                "messenger", "telegram", "мессенджер" -> {
                    defaultApps.get(DefaultAppCategory.MESSENGER)?.packageName?.let {
                        intent.setPackage(it)
                    }
                }
            }
            return try {
                val chooser = Intent.createChooser(intent, "Share").apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(chooser)
                ToolResult.Ok(
                    "Открыт лист отправки задач. Дождитесь подтверждения " +
                        "отправки пользователем — не считайте сообщение доставленным.",
                )
            } catch (e: Exception) {
                ToolResult.Err("Не удалось открыть отправку: ${e.message}")
            }
        }
    }
}
