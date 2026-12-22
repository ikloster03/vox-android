package ru.vox.assistant.device

import android.content.Context
import android.content.Intent
import ru.vox.core.debug.VoxDebugLog

/**
 * Creates a note via share / notes-app intents.
 * [body] is always the note content; [title] is a short heading.
 *
 * Never reports unqualified success when the note was only handed off for
 * ReAct follow-up (open notes + type) — those messages include a follow-up
 * marker so [ru.vox.core.agent.CallActionHeuristics.toolOutputNeedsFollowup] fires.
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
    )

    fun create(
        context: Context,
        title: String?,
        body: String,
        preferredPackageName: String? = null,
    ): Result {
        val content = body.trim()
        if (content.isBlank()) {
            return Result(false, "Пустое тело заметки — нечего сохранять.")
        }
        val heading = title?.trim()?.takeIf { it.isNotBlank() }
            ?: NoteTitleHelper.fallbackFromBody(content)

        // 1) Prefer a targeted ACTION_SEND into a known notes package.
        val share = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_SUBJECT, heading)
            putExtra(Intent.EXTRA_TITLE, heading)
            putExtra(Intent.EXTRA_TEXT, content)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }

        val preferred = preferredPackageName?.trim()?.takeIf { it.isNotEmpty() }
        val packageOrder = buildList {
            if (preferred != null) add(preferred)
            NOTES_PACKAGES.filterNot { it.equals(preferred, ignoreCase = true) }.forEach { add(it) }
        }

        for (pkg in packageOrder) {
            if (!isPackageInstalled(context, pkg)) continue
            val targeted = Intent(share).setPackage(pkg)
            if (targeted.resolveActivity(context.packageManager) != null) {
                return startShare(context, targeted, heading, content, pkg)
            }
        }

        // 2) Google Keep insert-style intent when Keep is installed.
        if (isPackageInstalled(context, "com.google.android.keep")) {
            val keepInsert = Intent(Intent.ACTION_SEND).apply {
                setPackage("com.google.android.keep")
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, heading)
                putExtra(Intent.EXTRA_TEXT, content)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (keepInsert.resolveActivity(context.packageManager) != null) {
                return startShare(context, keepInsert, heading, content, "com.google.android.keep")
            }
        }

        // 3) Open Xiaomi / other notes app and require ReAct to type the body.
        for (pkg in NOTES_PACKAGES) {
            val launch = context.packageManager.getLaunchIntentForPackage(pkg) ?: continue
            try {
                launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(launch)
                VoxDebugLog.i(TAG, "opened notes package=$pkg for ReAct follow-up")
                return Result(
                    true,
                    "Открыто приложение заметок ($pkg). Заголовок: «$heading». " +
                        "Тело заметки (вставь целиком в содержимое, не в заголовок): $content. " +
                        "Продолжи через read_screen / ui_action. " +
                        "Не говори «Готово», пока заметка реально не сохранена.",
                )
            } catch (t: Throwable) {
                VoxDebugLog.e(TAG, "open notes $pkg failed: ${t.message}")
            }
        }

        // 4) Last resort: system chooser (user must pick Notes).
        val chooser = Intent.createChooser(share, "Сохранить заметку").apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        return startShare(context, chooser, heading, content, target = "chooser")
    }

    private fun startShare(
        context: Context,
        intent: Intent,
        heading: String,
        content: String,
        target: String,
    ): Result =
        runCatching {
            context.startActivity(intent)
            VoxDebugLog.i(TAG, "create_note share → $target titleLen=${heading.length} bodyLen=${content.length}")
            when (target) {
                "chooser" -> Result(
                    true,
                    "Черновик заметки подготовлен (заголовок «$heading», тело передано). Цель: chooser. " +
                        "Если открылся выбор приложения — выбери Заметки и сохрани. " +
                        "Продолжи через read_screen / ui_action, если заметка ещё не сохранена. " +
                        "Не говори «Готово», пока заметка реально не сохранена.",
                )
                else -> Result(
                    true,
                    "Черновик заметки передан в $target (заголовок «$heading»). " +
                        "Проверь, что текст оказался в теле заметки, и сохрани её, если приложение этого требует. " +
                        "Если заметка не сохранилась автоматически — продолжай через read_screen / ui_action. " +
                        "Не говори «Готово», пока заметка реально не сохранена.",
                )
            }
        }.getOrElse {
            VoxDebugLog.e(TAG, "create note failed: ${it.message}")
            Result(false, "Не удалось создать заметку: ${it.message}")
        }

    private fun isPackageInstalled(context: Context, packageName: String): Boolean =
        runCatching {
            context.packageManager.getPackageInfo(packageName, 0)
            true
        }.getOrDefault(false)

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
