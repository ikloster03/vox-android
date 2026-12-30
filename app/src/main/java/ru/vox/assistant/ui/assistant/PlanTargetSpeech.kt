package ru.vox.assistant.ui.assistant

import java.time.Instant
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import ru.vox.assistant.data.PlanLookupResult
import ru.vox.assistant.data.PlanTask
import ru.vox.assistant.data.PlanTaskStatus
import ru.vox.core.agent.AgentLocale

/**
 * Spoken / agent-facing copy for Plan lookup ambiguity — no raw ids in [question].
 */
object PlanTargetSpeech {
    const val MAX_SPOKEN_OPTIONS = 5
    private const val DETAIL_SNIPPET = 24

    fun statusLabel(status: PlanTaskStatus, locale: AgentLocale): String = when (locale) {
        AgentLocale.RU -> when (status) {
            PlanTaskStatus.PLANNED -> "запланирована"
            PlanTaskStatus.IN_PROGRESS -> "активна"
            PlanTaskStatus.PAUSED -> "на паузе"
            PlanTaskStatus.COMPLETED -> "выполнена"
            PlanTaskStatus.CANCELLED -> "отменена"
        }
        AgentLocale.EN -> when (status) {
            PlanTaskStatus.PLANNED -> "scheduled"
            PlanTaskStatus.IN_PROGRESS -> "active"
            PlanTaskStatus.PAUSED -> "paused"
            PlanTaskStatus.COMPLETED -> "completed"
            PlanTaskStatus.CANCELLED -> "cancelled"
        }
    }

    fun optionLine(
        index: Int,
        task: PlanTask,
        locale: AgentLocale,
        includeDate: Boolean,
    ): String {
        val n = index + 1
        val status = statusLabel(task.status, locale)
        val detail = task.details.trim().replace(Regex("""\s+"""), " ")
            .take(DETAIL_SNIPPET)
            .ifBlank { null }
        val zone = ZoneId.systemDefault()
        val zdt = Instant.ofEpochMilli(task.createdAt).atZone(zone)
        val time = zdt.toLocalTime().format(DateTimeFormatter.ofPattern("HH:mm"))
        val stamp = if (includeDate) {
            val date = zdt.toLocalDate().format(DateTimeFormatter.ofPattern("dd.MM.yyyy"))
            "$date $time"
        } else {
            time
        }
        val created = if (locale == AgentLocale.RU) "создана $stamp" else "created $stamp"
        return buildString {
            append("$n. «${task.title}» — $status")
            if (detail != null) append(" — $detail")
            append(" — $created")
        }
    }

    fun needsDate(candidates: List<PlanTask>): Boolean {
        val zone = ZoneId.systemDefault()
        val clocks = candidates.map {
            Instant.ofEpochMilli(it.createdAt).atZone(zone).toLocalTime()
                .format(DateTimeFormatter.ofPattern("HH:mm"))
        }
        val days = candidates.map {
            Instant.ofEpochMilli(it.createdAt).atZone(zone).toLocalDate()
        }
        return clocks.groupingBy { it }.eachCount().any { it.value > 1 } &&
            days.toSet().size > 1
    }

    fun ambiguousQuestion(
        query: String,
        candidates: List<PlanTask>,
        locale: AgentLocale,
    ): String {
        val shown = candidates.take(MAX_SPOKEN_OPTIONS)
        val extra = (candidates.size - shown.size).coerceAtLeast(0)
        val withDate = needsDate(shown)
        val lines = shown.mapIndexed { i, task -> optionLine(i, task, locale, withDate) }
        return when (locale) {
            AgentLocale.RU -> buildString {
                append("Нашёл несколько задач. Скажите номер или уточните, какую именно:\n")
                append(lines.joinToString("\n"))
                if (extra > 0) {
                    append("\nЕщё $extra. Уточните запрос, чтобы сузить список.")
                }
            }
            AgentLocale.EN -> buildString {
                append("I found several tasks. Say a number or narrow it down:\n")
                append(lines.joinToString("\n"))
                if (extra > 0) {
                    append("\n$extra more. Narrow the request to shorten the list.")
                }
            }
        }
    }

    /** Repeat the same short distinction in the voice prompt and the TalkBack dialog. */
    fun deletionLabel(task: PlanTask): String {
        val detail = task.details.trim().replace(Regex("""\s+"""), " ")
        if (detail.isEmpty() || detail.equals(task.title, ignoreCase = true)) return task.title
        return "${task.title} — ${detail.take(DETAIL_SNIPPET)}" + if (detail.length > DETAIL_SNIPPET) "…" else ""
    }

    fun deleteSummary(task: PlanTask, locale: AgentLocale): String = when (locale) {
        AgentLocale.RU ->
            "Удалить задачу из плана: «${deletionLabel(task)}» (${statusLabel(task.status, locale)})"
        AgentLocale.EN ->
            "Delete Plan task: “${deletionLabel(task)}” (${statusLabel(task.status, locale)})"
    }

    fun notFoundMessage(locale: AgentLocale): String = when (locale) {
        AgentLocale.RU -> "Задача не найдена."
        AgentLocale.EN -> "Task not found."
    }

    fun staleMessage(locale: AgentLocale): String = when (locale) {
        AgentLocale.RU -> "Задача изменилась или была заменена. Выберите снова."
        AgentLocale.EN -> "That task changed or was replaced. Choose again."
    }

    fun selectAgainNotFound(locale: AgentLocale): String = when (locale) {
        AgentLocale.RU -> "Задача уже удалена или недоступна. Выберите снова."
        AgentLocale.EN -> "That task is gone or unavailable. Choose again."
    }

    fun storeUnreadable(locale: AgentLocale): String = when (locale) {
        AgentLocale.RU -> "Не удалось прочитать план задач."
        AgentLocale.EN -> "Could not read the Plan."
    }

    fun fromLookup(
        result: PlanLookupResult,
        locale: AgentLocale,
    ): ToolClarify? = when (result) {
        is PlanLookupResult.Ambiguous -> {
            val shown = result.candidates.take(MAX_SPOKEN_OPTIONS)
            ToolClarify(
                question = ambiguousQuestion("", result.candidates, locale),
                choiceIds = shown.map { it.id },
                choiceTitles = shown.map { it.title },
                choiceDetails = shown.map { it.details },
                choiceStatuses = shown.map { statusLabel(it.status, locale) },
                shownCount = shown.size,
            )
        }
        else -> null
    }

    data class ToolClarify(
        val question: String,
        val choiceIds: List<String>,
        val choiceTitles: List<String>,
        val choiceDetails: List<String>,
        val choiceStatuses: List<String>,
        val shownCount: Int,
    )
}
