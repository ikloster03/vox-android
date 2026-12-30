package ru.vox.assistant.ui.assistant

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import ru.vox.assistant.data.PlanLookupResult
import ru.vox.assistant.data.PlanTask
import ru.vox.assistant.data.PlanTaskStatus

/**
 * Spoken / agent-facing copy for Plan lookup ambiguity — no raw ids in [question].
 */
object PlanTargetSpeech {
    private val timeFmt = DateTimeFormatter.ofPattern("HH:mm")

    fun statusLabel(status: PlanTaskStatus): String = when (status) {
        PlanTaskStatus.PLANNED -> "запланирована"
        PlanTaskStatus.IN_PROGRESS -> "активна"
        PlanTaskStatus.PAUSED -> "на паузе"
        PlanTaskStatus.COMPLETED -> "выполнена"
        PlanTaskStatus.CANCELLED -> "отменена"
    }

    fun optionLine(index: Int, task: PlanTask): String {
        val n = index + 1
        val status = statusLabel(task.status)
        val detail = task.details.trim().replace(Regex("""\s+"""), " ")
            .take(48)
            .ifBlank { null }
        val time = Instant.ofEpochMilli(task.createdAt)
            .atZone(ZoneId.systemDefault())
            .toLocalTime()
            .format(timeFmt)
        return buildString {
            append("$n. «${task.title}» — $status")
            if (detail != null) append(" — $detail")
            append(" — создана в $time")
        }
    }

    fun ambiguousQuestion(query: String, candidates: List<PlanTask>): String {
        val lines = candidates.mapIndexed { i, task -> optionLine(i, task) }
        return buildString {
            append("Нашёл несколько задач по «${query.trim()}». ")
            append("Скажите номер или уточните, какую именно:\n")
            append(lines.joinToString("\n"))
        }
    }

    fun ambiguousAgentHint(candidates: List<PlanTask>): String =
        candidates.mapIndexed { i, task ->
            "${i + 1}:id=${task.id}"
        }.joinToString("; ", prefix = "plan_candidates ")

    fun deleteSummary(task: PlanTask): String =
        "Удалить задачу из плана: «${task.title}» (${statusLabel(task.status)})"

    fun notFoundMessage(query: String): String =
        "Задача не найдена: ${query.trim()}"

    fun staleMessage(): String =
        "Задача изменилась или была заменена. Выберите снова."

    fun selectAgainNotFound(): String =
        "Задача уже удалена или недоступна. Выберите снова."

    fun storeUnreadable(): String =
        "Не удалось прочитать план задач."

    fun fromLookup(
        query: String,
        result: PlanLookupResult,
    ): ToolClarify? = when (result) {
        is PlanLookupResult.Ambiguous -> ToolClarify(
            question = ambiguousQuestion(query, result.candidates),
            agentHint = ambiguousAgentHint(result.candidates),
        )
        else -> null
    }

    data class ToolClarify(val question: String, val agentHint: String)
}
