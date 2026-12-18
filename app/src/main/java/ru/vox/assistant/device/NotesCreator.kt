package ru.vox.assistant.device

import android.content.Context
import android.content.Intent
import ru.vox.core.debug.VoxDebugLog

/**
 * Creates a note via share / notes-app intents.
 * [body] is always the note content; [title] is a short heading.
 */
object NotesCreator {

    data class Result(
        val ok: Boolean,
        val message: String,
    )

    private val NOTES_PACKAGES = listOf(
        "com.miui.notes",
        "com.miui.notes.pad",
        "com.google.android.keep",
        "com.samsung.android.app.notes",
        "com.simplemobiletools.notes.pro",
        "org.mozilla.firefox",
    )

    fun create(context: Context, title: String?, body: String): Result {
        val content = body.trim()
        if (content.isBlank()) {
            return Result(false, "Пустое тело заметки — нечего сохранять.")
        }
        val heading = title?.trim()?.takeIf { it.isNotBlank() }
            ?: NoteTitleHelper.fallbackFromBody(content)

        val share = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, heading)
            putExtra(Intent.EXTRA_TITLE, heading)
            putExtra(Intent.EXTRA_TEXT, content)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        // Prefer a known notes package when installed.
        for (pkg in NOTES_PACKAGES) {
            val launch = context.packageManager.getLaunchIntentForPackage(pkg) ?: continue
            val targeted = Intent(share).setPackage(pkg)
            val canShare = targeted.resolveActivity(context.packageManager) != null
            if (canShare) {
                return start(context, targeted, heading, content, pkg)
            }
            // Fall back to opening the notes app and asking ReAct to continue.
            try {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launch)
                return Result(
                    true,
                    "Открыто приложение заметок. Заголовок: «$heading». " +
                        "Тело заметки (вставь целиком в содержимое, не в заголовок): $content. " +
                        "Продолжи через read_screen / ui_action. " +
                        "Не говори «Готово», пока заметка реально не сохранена.",
                )
            } catch (t: Throwable) {
                VoxDebugLog.e(TAG, "open notes $pkg failed: ${t.message}")
            }
        }

        val chooser = Intent.createChooser(share, "Сохранить заметку").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return start(context, chooser, heading, content, target = "chooser")
    }

    private fun start(
        context: Context,
        intent: Intent,
        heading: String,
        content: String,
        target: String,
    ): Result =
        runCatching {
            context.startActivity(intent)
            Result(
                true,
                "Черновик заметки подготовлен (заголовок «$heading», тело передано). Цель: $target. " +
                    "Если открылся выбор приложения — выбери Заметки и сохрани. " +
                    "Текст заметки должен быть в теле, не в заголовке.",
            )
        }.getOrElse {
            VoxDebugLog.e(TAG, "create note failed: ${it.message}")
            Result(false, "Не удалось создать заметку: ${it.message}")
        }

    private const val TAG = "NotesCreator"
}

/** Short title from note body when the user did not name the note. */
object NoteTitleHelper {
    fun fallbackFromBody(body: String): String {
        val cleaned = body.trim().replace(Regex("""\s+"""), " ")
        if (cleaned.isEmpty()) return "Заметка"
        val firstLine = cleaned.lineSequence().firstOrNull()?.trim().orEmpty()
        val base = firstLine.ifBlank { cleaned }
        val cut = if (base.length <= 48) base else base.take(45).trimEnd() + "…"
        return cut.trimEnd('.', ',', ';', ':', '!', '?').ifBlank { "Заметка" }
    }
}
