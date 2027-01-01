package ru.vox.assistant.data.notes

import android.content.Context
import android.content.Intent
import androidx.core.content.FileProvider
import java.io.File
import ru.vox.assistant.data.defaultapps.DefaultAppCategory
import ru.vox.assistant.data.defaultapps.DefaultAppsStore
import ru.vox.assistant.data.defaultapps.VoxBuiltInApps
import ru.vox.core.agent.NoteVoiceCursorState
import ru.vox.core.agent.ToolResult
import ru.vox.core.data.notes.NoteFragmentHelper
import ru.vox.core.data.notes.NoteListFilter
import ru.vox.core.data.notes.NotePatch
import ru.vox.core.data.notes.NoteTxtExporter
import ru.vox.core.data.notes.OptionalBool
import ru.vox.core.data.notes.OptionalNoteString
import ru.vox.core.data.notes.OptionalNotebookRef
import ru.vox.core.data.notes.VoxNote
import ru.vox.core.data.notes.VoxNotesStore

/**
 * App-side executor for [ru.vox.core.agent.VoxNotesTools].
 */
class VoxNotesAgentBridge(
    private val store: VoxNotesStore,
    val cursor: NoteVoiceCursorState = NoteVoiceCursorState(),
    private val cacheDirProvider: () -> File? = { null },
) {
    suspend fun create(
        title: String,
        content: String?,
        notebook: String?,
        preserveOriginalText: Boolean?,
    ): ToolResult {
        val notebookId = notebook?.trim()?.takeIf { it.isNotEmpty() }?.let {
            store.getOrCreateNotebook(it).id
        }
        val note = store.createNote(
            title = title,
            content = content,
            notebookId = notebookId,
            preserveOriginalText = preserveOriginalText == true,
        )
        cursor.open(note.id)
        val nb = note.notebookName?.let { " (блокнот «$it»)" }.orEmpty()
        val preserve = if (note.preserveOriginalText) " [оригинальная пунктуация]" else ""
        return ToolResult.Ok(
            "Создана заметка #${note.id}: «${note.title}»$nb$preserve. " +
                "Абзацев: ${NoteFragmentHelper.paragraphCount(note.content)}. Курсор в начале.",
        )
    }

    suspend fun list(notebook: String?, query: String?): ToolResult {
        val notebookId = resolveNotebookId(notebook)
        if (notebook != null && notebook.isNotBlank() && notebookId == null) {
            return ToolResult.Err("Блокнот не найден: $notebook")
        }
        val notes = store.listNotes(
            NoteListFilter(notebookId = notebookId, query = query),
        )
        val notebooks = store.listNotebooks()
        val notebookLine = if (notebooks.isEmpty()) {
            "Блокнотов нет."
        } else {
            "Блокноты: " + notebooks.joinToString(", ") { it.name }
        }
        if (notes.isEmpty()) {
            return ToolResult.Ok("Заметок нет. $notebookLine")
        }
        val lines = notes.take(30).map { n ->
            val meta = n.notebookName?.let { " ($it)" }.orEmpty()
            val preview = n.content.lineSequence().firstOrNull()?.take(60).orEmpty()
            val previewPart = if (preview.isNotEmpty()) " — $preview" else ""
            "• #${n.id} ${n.title}$meta$previewPart"
        }
        val more = if (notes.size > 30) "\n…ещё ${notes.size - 30}" else ""
        return ToolResult.Ok(lines.joinToString("\n") + more + "\n$notebookLine")
    }

    suspend fun open(noteIdOrTitle: String): ToolResult {
        val note = resolveNote(noteIdOrTitle)
            ?: return ToolResult.Err("Заметка не найдена: $noteIdOrTitle")
        cursor.open(note.id)
        val paras = NoteFragmentHelper.paragraphs(note.content)
        val preview = paras.firstOrNull()?.text?.take(120).orEmpty()
        val nb = note.notebookName?.let { ", блокнот «$it»" }.orEmpty()
        return ToolResult.Ok(
            "Открыта #${note.id} «${note.title}»$nb. Абзацев: ${paras.size}. " +
                "Курсор: абзац 1. " +
                if (preview.isNotEmpty()) "Начало: $preview" else "Тело пустое.",
        )
    }

    suspend fun read(
        noteIdOrTitle: String?,
        mode: String,
        paragraphIndex: Int?,
        endIndex: Int?,
    ): ToolResult {
        val note = resolveActiveOrNamed(noteIdOrTitle)
            ?: return ToolResult.Err("Нет активной заметки. Откройте через vox_notes_open.")
        ensureCursor(note.id)
        val paras = NoteFragmentHelper.paragraphs(note.content)
        if (paras.isEmpty() && mode != "full") {
            return ToolResult.Ok("Заметка «${note.title}» пуста.")
        }
        return when (mode.trim().lowercase()) {
            "full" -> {
                cursor.setParagraph(1)
                ToolResult.Ok("«${note.title}»\n\n${note.content}")
            }
            "current" -> {
                val p = NoteFragmentHelper.readAtCursor(note.content, cursor.getParagraphIndex())
                    ?: return ToolResult.Ok("Нет абзаца на курсоре.")
                ToolResult.Ok("Абзац ${p.index}/${paras.size}: ${p.text}")
            }
            "next" -> {
                val next = NoteFragmentHelper.nextIndex(note.content, cursor.getParagraphIndex())
                cursor.setParagraph(next)
                val p = NoteFragmentHelper.readAtCursor(note.content, next)!!
                ToolResult.Ok("Абзац ${p.index}/${paras.size}: ${p.text}")
            }
            "prev", "previous" -> {
                val prev = NoteFragmentHelper.prevIndex(note.content, cursor.getParagraphIndex())
                cursor.setParagraph(prev)
                val p = NoteFragmentHelper.readAtCursor(note.content, prev)!!
                ToolResult.Ok("Абзац ${p.index}/${paras.size}: ${p.text}")
            }
            "paragraph" -> {
                val idx = paragraphIndex ?: return ToolResult.Err("Нужен paragraph_index")
                val p = NoteFragmentHelper.readParagraph(note.content, idx)
                    ?: return ToolResult.Err("Абзац $idx не найден")
                cursor.setParagraph(p.index)
                ToolResult.Ok("Абзац ${p.index}/${paras.size}: ${p.text}")
            }
            "range" -> {
                val start = paragraphIndex ?: 1
                val end = endIndex ?: start
                val text = NoteFragmentHelper.readRange(note.content, start, end)
                cursor.setParagraph(start)
                ToolResult.Ok("Абзацы $start–$end:\n$text")
            }
            else -> ToolResult.Err("mode: full|current|next|prev|paragraph|range")
        }
    }

    suspend fun navigate(target: String, paragraphIndex: Int?, query: String?): ToolResult {
        val note = resolveActiveOrNamed(null)
            ?: return ToolResult.Err("Нет активной заметки. Откройте через vox_notes_open.")
        ensureCursor(note.id)
        val paras = NoteFragmentHelper.paragraphs(note.content)
        if (paras.isEmpty()) return ToolResult.Ok("Заметка пуста.")
        val newIndex = when (target.trim().lowercase()) {
            "start", "begin", "начало" -> 1
            "end", "конец" -> paras.size
            "next" -> NoteFragmentHelper.nextIndex(note.content, cursor.getParagraphIndex())
            "prev", "previous", "предыдущий" ->
                NoteFragmentHelper.prevIndex(note.content, cursor.getParagraphIndex())
            "paragraph" -> {
                val idx = paragraphIndex ?: return ToolResult.Err("Нужен paragraph_index")
                idx.coerceIn(1, paras.size)
            }
            "find", "search" -> {
                val q = query?.trim().orEmpty()
                if (q.isEmpty()) return ToolResult.Err("Нужен query")
                NoteFragmentHelper.findParagraphIndex(note.content, q)
                    ?: return ToolResult.Err("Фраза не найдена: $q")
            }
            else -> return ToolResult.Err("target: start|end|next|prev|paragraph|find")
        }
        cursor.setParagraph(newIndex)
        val p = NoteFragmentHelper.readAtCursor(note.content, newIndex)!!
        return ToolResult.Ok("Курсор → абзац ${p.index}/${paras.size}: ${p.text}")
    }

    suspend fun search(query: String, noteIdOrTitle: String?, notebook: String?): ToolResult {
        val q = query.trim()
        if (q.isEmpty()) return ToolResult.Err("Нужен query")
        val named = noteIdOrTitle?.trim()?.takeIf { it.isNotEmpty() }?.let { resolveNote(it) }
        val matches = when {
            named != null -> store.searchInNote(named.id, q)
            else -> {
                val notebookId = resolveNotebookId(notebook)
                if (notebook != null && notebook.isNotBlank() && notebookId == null) {
                    return ToolResult.Err("Блокнот не найден: $notebook")
                }
                store.searchNotes(q, notebookId)
            }
        }
        if (matches.isEmpty()) return ToolResult.Ok("Совпадений нет для «$q».")
        val lines = matches.take(20).map { m ->
            val title = m.noteTitle.orEmpty()
            val para = if (m.paragraphIndex > 0) " абз.${m.paragraphIndex}" else " (заголовок)"
            "#${m.noteId} «$title»$para: ${m.snippet}"
        }
        val more = if (matches.size > 20) "\n…ещё ${matches.size - 20}" else ""
        return ToolResult.Ok(lines.joinToString("\n") + more)
    }

    suspend fun edit(
        noteIdOrTitle: String?,
        operation: String,
        text: String?,
        targetFragment: String?,
        paragraphIndex: Int?,
        preserveOriginalText: Boolean?,
    ): ToolResult {
        val note = resolveActiveOrNamed(noteIdOrTitle)
            ?: return ToolResult.Err("Нет активной заметки.")
        ensureCursor(note.id)
        val op = operation.trim().lowercase()
        return when (op) {
            "set_title" -> {
                val t = text?.trim().orEmpty()
                if (t.isEmpty()) return ToolResult.Err("Нужен text (новый title)")
                val updated = store.updateNote(note.id, NotePatch(title = t))
                    ?: return ToolResult.Err("Не удалось обновить")
                ToolResult.Ok("Заголовок #${updated.id}: «${updated.title}»")
            }
            "set_notebook" -> {
                val patch = when {
                    text.isNullOrBlank() ||
                        text.equals("none", true) ||
                        text.equals("null", true) -> OptionalNotebookRef(null)
                    else -> OptionalNotebookRef(store.getOrCreateNotebook(text).id)
                }
                val updated = store.updateNote(note.id, NotePatch(notebook = patch))
                    ?: return ToolResult.Err("Не удалось обновить")
                ToolResult.Ok(
                    "Блокнот #${updated.id}: ${updated.notebookName ?: "без блокнота"}",
                )
            }
            "set_preserve_original" -> {
                val flag = preserveOriginalText ?: text?.equals("true", true) == true
                val updated = store.updateNote(
                    note.id,
                    NotePatch(preserveOriginalText = OptionalBool(flag)),
                ) ?: return ToolResult.Err("Не удалось обновить")
                ToolResult.Ok(
                    "preserve_original_text=#${updated.id}: ${updated.preserveOriginalText}",
                )
            }
            else -> {
                val body = note.content
                val newBody = when (op) {
                    "append" -> {
                        val t = text ?: return ToolResult.Err("Нужен text")
                        NoteFragmentHelper.append(body, t)
                    }
                    "prepend" -> {
                        val t = text ?: return ToolResult.Err("Нужен text")
                        NoteFragmentHelper.prepend(body, t)
                    }
                    "insert_after_paragraph" -> {
                        val t = text ?: return ToolResult.Err("Нужен text")
                        val idx = paragraphIndex ?: cursor.getParagraphIndex()
                        NoteFragmentHelper.insertAfterParagraph(body, idx, t)
                    }
                    "insert_at_cursor" -> {
                        val t = text ?: return ToolResult.Err("Нужен text")
                        NoteFragmentHelper.insertAtCursor(body, cursor.getParagraphIndex(), t)
                    }
                    "replace_fragment" -> {
                        val target =
                            targetFragment ?: return ToolResult.Err("Нужен target_fragment")
                        val t = text ?: return ToolResult.Err("Нужен text")
                        NoteFragmentHelper.replaceFragment(body, target, t)
                    }
                    "replace_paragraph" -> {
                        val t = text ?: return ToolResult.Err("Нужен text")
                        val idx = paragraphIndex ?: cursor.getParagraphIndex()
                        NoteFragmentHelper.replaceParagraph(body, idx, t)
                    }
                    "delete_paragraph" -> {
                        val idx = paragraphIndex ?: cursor.getParagraphIndex()
                        NoteFragmentHelper.deleteParagraph(body, idx)
                    }
                    else -> return ToolResult.Err(
                        "operation: append|prepend|insert_after_paragraph|insert_at_cursor|" +
                            "replace_fragment|replace_paragraph|delete_paragraph|" +
                            "set_title|set_notebook|set_preserve_original",
                    )
                }
                val preservePatch = preserveOriginalText?.let { OptionalBool(it) }
                val updated = store.updateNote(
                    note.id,
                    NotePatch(
                        content = OptionalNoteString(newBody),
                        preserveOriginalText = preservePatch,
                    ),
                ) ?: return ToolResult.Err("Не удалось сохранить правку")
                val count = NoteFragmentHelper.paragraphCount(updated.content)
                val nextCursor = cursor.getParagraphIndex().coerceIn(1, count.coerceAtLeast(1))
                cursor.setParagraph(nextCursor)
                ToolResult.Ok(
                    "Правка «$op» применена к #${updated.id} «${updated.title}». " +
                        "Абзацев: $count. Курсор: $nextCursor.",
                )
            }
        }
    }

    suspend fun delete(noteIdOrTitle: String): ToolResult {
        val note = resolveNote(noteIdOrTitle)
            ?: return ToolResult.Err("Заметка не найдена: $noteIdOrTitle")
        return if (store.deleteNote(note.id)) {
            if (cursor.getActiveNoteId() == note.id) cursor.reset()
            ToolResult.Ok("Удалена заметка #${note.id}: «${note.title}»")
        } else {
            ToolResult.Err("Не удалось удалить заметку")
        }
    }

    suspend fun resolveNotebook(name: String) =
        store.findNotebookByName(name) ?: name.toLongOrNull()?.let { store.getNotebook(it) }

    suspend fun deleteBoundNotebook(id: Long, name: String): ToolResult {
        if (store.getNotebook(id)?.name != name) {
            return ToolResult.Err("Блокнот изменён или удалён.")
        }
        return if (store.deleteNotebook(id)) {
            ToolResult.Ok("Удалён блокнот «$name»")
        } else {
            ToolResult.Err("Не удалось удалить блокнот")
        }
    }

    suspend fun notebooks(action: String, name: String?, newName: String?): ToolResult {
        return when (action.trim().lowercase()) {
            "list" -> {
                val list = store.listNotebooks()
                if (list.isEmpty()) {
                    ToolResult.Ok("Блокнотов нет.")
                } else {
                    ToolResult.Ok(list.joinToString("\n") { "#${it.id} ${it.name}" })
                }
            }
            "create" -> {
                val n = name?.trim().orEmpty()
                if (n.isEmpty()) return ToolResult.Err("Нужен name")
                val nb = store.createNotebook(n)
                ToolResult.Ok("Создан блокнот #${nb.id}: «${nb.name}»")
            }
            "rename" -> {
                val n = name?.trim().orEmpty()
                val nn = newName?.trim().orEmpty()
                if (n.isEmpty() || nn.isEmpty()) {
                    return ToolResult.Err("Нужны name и new_name")
                }
                val existing = store.findNotebookByName(n)
                    ?: n.toLongOrNull()?.let { store.getNotebook(it) }
                    ?: return ToolResult.Err("Блокнот не найден: $n")
                val renamed = store.renameNotebook(existing.id, nn)
                    ?: return ToolResult.Err("Не удалось переименовать (имя занято?)")
                ToolResult.Ok("Блокнот #${renamed.id} теперь «${renamed.name}»")
            }
            "delete" -> {
                val n = name?.trim().orEmpty()
                if (n.isEmpty()) return ToolResult.Err("Нужен name")
                val existing = store.findNotebookByName(n)
                    ?: n.toLongOrNull()?.let { store.getNotebook(it) }
                    ?: return ToolResult.Err("Блокнот не найден: $n")
                if (!store.deleteNotebook(existing.id)) {
                    return ToolResult.Err("Не удалось удалить блокнот")
                }
                ToolResult.Ok("Удалён блокнот «${existing.name}» (заметки сохранены без блокнота)")
            }
            else -> ToolResult.Err("Неизвестный action: $action (list|create|rename|delete)")
        }
    }

    suspend fun shareNote(noteIdOrTitle: String): VoxNote? = resolveNote(noteIdOrTitle)

    private suspend fun resolveNote(idOrTitle: String): VoxNote? {
        val raw = idOrTitle.trim()
        raw.toLongOrNull()?.let { id -> store.getNote(id)?.let { return it } }
        return store.findNoteByTitle(raw)
    }

    private suspend fun resolveActiveOrNamed(noteIdOrTitle: String?): VoxNote? {
        val named = noteIdOrTitle?.trim()?.takeIf { it.isNotEmpty() }
        if (named != null) {
            val note = resolveNote(named) ?: return null
            cursor.open(note.id)
            return note
        }
        val id = cursor.getActiveNoteId() ?: return null
        return store.getNote(id)
    }

    private suspend fun resolveNotebookId(notebook: String?): Long? {
        val raw = notebook?.trim().orEmpty()
        if (raw.isEmpty()) return null
        raw.toLongOrNull()?.let { id -> store.getNotebook(id)?.let { return it.id } }
        return store.findNotebookByName(raw)?.id
    }

    private fun ensureCursor(noteId: Long) {
        if (cursor.getActiveNoteId() != noteId) cursor.open(noteId)
    }

    companion object {
        fun isUsingBuiltInNotes(defaultApps: DefaultAppsStore): Boolean {
            val selection = defaultApps.get(DefaultAppCategory.NOTES)
            return VoxBuiltInApps.isVoxPackage(selection?.packageName)
        }

        fun shareIntent(
            context: Context,
            note: VoxNote,
            format: String?,
            channel: String?,
            defaultApps: DefaultAppsStore,
        ): ToolResult {
            val fmt = format?.trim()?.lowercase().orEmpty()
            val useFile = fmt == "txt_file" || fmt == "txt" || fmt == "file" || fmt.isEmpty()
            val intent = Intent(Intent.ACTION_SEND).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                putExtra(Intent.EXTRA_SUBJECT, note.title)
                putExtra(Intent.EXTRA_TEXT, NoteTxtExporter.formatPlainText(note))
            }
            if (useFile) {
                try {
                    val file = NoteTxtExporter.writeTxt(context.cacheDir, note)
                    val uri = FileProvider.getUriForFile(
                        context,
                        "${context.packageName}.fileprovider",
                        file,
                    )
                    intent.type = "text/plain"
                    intent.putExtra(Intent.EXTRA_STREAM, uri)
                    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                } catch (e: Exception) {
                    intent.type = "text/plain"
                }
            } else {
                intent.type = "text/plain"
            }
            val ch = channel?.trim()?.lowercase().orEmpty()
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
                    "Открыт лист отправки заметки «${note.title}». " +
                        "Дождитесь подтверждения отправки пользователем — " +
                        "не считайте сообщение доставленным.",
                )
            } catch (e: Exception) {
                ToolResult.Err("Не удалось открыть отправку: ${e.message}")
            }
        }
    }
}
