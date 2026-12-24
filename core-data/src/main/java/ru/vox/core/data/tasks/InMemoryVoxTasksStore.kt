package ru.vox.core.data.tasks

import java.util.concurrent.atomic.AtomicLong
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Pure JVM store for unit tests (mirrors SQLite semantics). */
class InMemoryVoxTasksStore(
    private val clock: () -> Long = { System.currentTimeMillis() },
) : VoxTasksStore {
    private val lock = ReentrantLock()
    private val projectSeq = AtomicLong(1)
    private val taskSeq = AtomicLong(1)
    private val projectMap = linkedMapOf<Long, TaskProject>()
    private val taskMap = linkedMapOf<Long, VoxTask>()

    private val _projects = MutableStateFlow<List<TaskProject>>(emptyList())
    private val _tasks = MutableStateFlow<List<VoxTask>>(emptyList())
    override val projects: StateFlow<List<TaskProject>> = _projects.asStateFlow()
    override val tasks: StateFlow<List<VoxTask>> = _tasks.asStateFlow()

    override fun listProjects(): List<TaskProject> = lock.withLock {
        projectMap.values.sortedWith(compareBy({ it.sortOrder }, { it.id }))
    }

    override fun getProject(id: Long): TaskProject? = lock.withLock { projectMap[id] }

    override fun findProjectByName(name: String): TaskProject? = lock.withLock {
        val key = name.trim()
        if (key.isEmpty()) return null
        projectMap.values.firstOrNull { it.name.equals(key, ignoreCase = true) }
    }

    override fun createProject(name: String): TaskProject = lock.withLock {
        val trimmed = name.trim()
        require(trimmed.isNotEmpty()) { "Project name must be non-empty" }
        projectMap.values.firstOrNull { it.name.equals(trimmed, ignoreCase = true) }?.let {
            return it
        }
        val now = clock()
        val project = TaskProject(
            id = projectSeq.getAndIncrement(),
            name = trimmed,
            createdAtMs = now,
            sortOrder = projectMap.size,
        )
        projectMap[project.id] = project
        publishLocked()
        project
    }

    override fun renameProject(id: Long, newName: String): TaskProject? = lock.withLock {
        val trimmed = newName.trim()
        if (trimmed.isEmpty()) return null
        val existing = projectMap[id] ?: return null
        if (projectMap.values.any { it.id != id && it.name.equals(trimmed, ignoreCase = true) }) {
            return null
        }
        val updated = existing.copy(name = trimmed)
        projectMap[id] = updated
        taskMap.replaceAll { _, task ->
            if (task.projectId == id) task.copy(projectName = trimmed) else task
        }
        publishLocked()
        updated
    }

    override fun deleteProject(id: Long): Boolean = lock.withLock {
        if (projectMap.remove(id) == null) return false
        taskMap.replaceAll { _, task ->
            if (task.projectId == id) {
                task.copy(projectId = null, projectName = null, updatedAtMs = clock())
            } else {
                task
            }
        }
        publishLocked()
        true
    }

    override fun getOrCreateProject(name: String): TaskProject {
        findProjectByName(name)?.let { return it }
        return createProject(name)
    }

    override fun listTasks(filter: TaskListFilter): List<VoxTask> = lock.withLock {
        taskMap.values
            .asSequence()
            .filter { matches(it, filter) }
            .sortedWith(
                compareBy<VoxTask> { it.isCompleted }
                    .thenBy { it.deadlineMs ?: Long.MAX_VALUE }
                    .thenByDescending { it.updatedAtMs },
            )
            .toList()
    }

    override fun getTask(id: Long): VoxTask? = lock.withLock { taskMap[id] }

    override fun findTaskByTitle(title: String, preferActive: Boolean): VoxTask? = lock.withLock {
        val key = title.trim()
        if (key.isEmpty()) return null
        val matches = taskMap.values.filter { it.title.equals(key, ignoreCase = true) }
        if (matches.isEmpty()) {
            return taskMap.values.firstOrNull {
                it.title.contains(key, ignoreCase = true)
            }
        }
        if (preferActive) {
            matches.firstOrNull { !it.isCompleted } ?: matches.first()
        } else {
            matches.first()
        }
    }

    override fun createTask(
        title: String,
        description: String?,
        projectId: Long?,
        startTimeMs: Long?,
        endTimeMs: Long?,
        deadlineMs: Long?,
    ): VoxTask = lock.withLock {
        val trimmed = title.trim()
        require(trimmed.isNotEmpty()) { "Task title must be non-empty" }
        val project = projectId?.let { projectMap[it] }
        val now = clock()
        val task = VoxTask(
            id = taskSeq.getAndIncrement(),
            title = trimmed,
            description = description?.trim()?.takeIf { it.isNotEmpty() },
            projectId = project?.id,
            projectName = project?.name,
            isCompleted = false,
            startTimeMs = startTimeMs,
            endTimeMs = endTimeMs,
            deadlineMs = deadlineMs,
            createdAtMs = now,
            updatedAtMs = now,
            completedAtMs = null,
        )
        taskMap[task.id] = task
        publishLocked()
        task
    }

    override fun updateTask(id: Long, patch: TaskPatch): VoxTask? = lock.withLock {
        val current = taskMap[id] ?: return null
        val now = clock()
        var next = current.copy(updatedAtMs = now)
        patch.title?.trim()?.takeIf { it.isNotEmpty() }?.let { next = next.copy(title = it) }
        patch.description?.let { opt ->
            next = next.copy(description = opt.value?.trim()?.takeIf { it.isNotEmpty() })
        }
        patch.project?.let { opt ->
            if (opt.projectId == null) {
                next = next.copy(projectId = null, projectName = null)
            } else {
                val project = projectMap[opt.projectId]
                next = next.copy(projectId = project?.id, projectName = project?.name)
            }
        }
        patch.startTimeMs?.let { next = next.copy(startTimeMs = it.value) }
        patch.endTimeMs?.let { next = next.copy(endTimeMs = it.value) }
        patch.deadlineMs?.let { next = next.copy(deadlineMs = it.value) }
        patch.isCompleted?.let { completed ->
            next = if (completed) {
                next.copy(
                    isCompleted = true,
                    completedAtMs = next.completedAtMs ?: now,
                )
            } else {
                next.copy(isCompleted = false, completedAtMs = null)
            }
        }
        taskMap[id] = next
        publishLocked()
        next
    }

    override fun setCompleted(id: Long, completed: Boolean): VoxTask? =
        updateTask(id, TaskPatch(isCompleted = completed))

    override fun deleteTask(id: Long): Boolean = lock.withLock {
        val removed = taskMap.remove(id) != null
        if (removed) publishLocked()
        removed
    }

    private fun matches(task: VoxTask, filter: TaskListFilter): Boolean {
        if (filter.completedOnly && !task.isCompleted) return false
        if (!filter.includeCompleted && !filter.completedOnly && task.isCompleted) return false
        if (filter.unassignedOnly && task.projectId != null) return false
        if (filter.projectId != null && task.projectId != filter.projectId) return false
        val q = filter.query?.trim().orEmpty()
        if (q.isNotEmpty()) {
            val hay = listOfNotNull(task.title, task.description, task.projectName)
                .joinToString(" ")
            if (!hay.contains(q, ignoreCase = true)) return false
        }
        return matchesDue(task, filter.dueFilter, filter.nowMs)
    }

    private fun matchesDue(task: VoxTask, due: TaskDueFilter, nowMs: Long): Boolean {
        val deadline = task.deadlineMs
        return when (due) {
            TaskDueFilter.ANY -> true
            TaskDueFilter.HAS_DEADLINE -> deadline != null
            TaskDueFilter.NO_DEADLINE -> deadline == null
            TaskDueFilter.OVERDUE -> deadline != null && deadline < nowMs && !task.isCompleted
            TaskDueFilter.DUE_TODAY -> deadline != null && isSameDay(deadline, nowMs)
            TaskDueFilter.DUE_THIS_WEEK -> {
                if (deadline == null) false
                else {
                    val weekEnd = nowMs + 7L * 24 * 60 * 60 * 1000
                    deadline in nowMs..weekEnd
                }
            }
        }
    }

    private fun isSameDay(aMs: Long, bMs: Long): Boolean {
        val day = 24L * 60 * 60 * 1000
        // Rough UTC day equality is enough for filter tests; SQLite path uses same helper.
        return aMs / day == bMs / day
    }

    private fun publishLocked() {
        _projects.value = projectMap.values.sortedWith(compareBy({ it.sortOrder }, { it.id }))
        _tasks.value = taskMap.values.sortedByDescending { it.updatedAtMs }
    }
}
