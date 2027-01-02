package ru.vox.core.agent

import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject

/**
 * Native offline Vox Notes tools (SQLite). Wired from the app when Notes default is Vox
 * or the user targets built-in notes.
 */
object VoxNotesTools {
    const val CREATE = "vox_notes_create"
    const val LIST = "vox_notes_list"
    const val OPEN = "vox_notes_open"
    const val READ = "vox_notes_read"
    const val NAVIGATE = "vox_notes_navigate"
    const val SEARCH = "vox_notes_search"
    const val EDIT = "vox_notes_edit"
    const val DELETE = "vox_notes_delete"
    const val NOTEBOOKS = "vox_notes_notebooks"
    const val SHARE = "vox_notes_share"

    val ALL_NAMES: Set<String> = setOf(
        CREATE,
        LIST,
        OPEN,
        READ,
        NAVIGATE,
        SEARCH,
        EDIT,
        DELETE,
        NOTEBOOKS,
        SHARE,
    )

    fun tools(
        create: suspend (
            title: String,
            content: String?,
            notebook: String?,
            preserveOriginalText: Boolean,
        ) -> ToolResult = { title, _, _, _ ->
            ToolResult.Ok("Создана заметка: $title")
        },
        list: suspend (
            notebook: String?,
            query: String?,
        ) -> ToolResult = { _, _ ->
            ToolResult.Ok("Заметок нет.")
        },
        open: suspend (noteIdOrTitle: String) -> ToolResult = { id ->
            ToolResult.Ok("Открыта заметка: $id")
        },
        read: suspend (
            noteIdOrTitle: String?,
            mode: String,
            paragraphIndex: Int?,
            endIndex: Int?,
        ) -> ToolResult = { _, mode, _, _ ->
            ToolResult.Ok("Чтение заметки (режим $mode)")
        },
        navigate: suspend (
            target: String,
            paragraphIndex: Int?,
            query: String?,
        ) -> ToolResult = { target, _, _ ->
            ToolResult.Ok("Навигация: $target")
        },
        search: suspend (
            query: String,
            noteIdOrTitle: String?,
            notebook: String?,
        ) -> ToolResult = { query, _, _ ->
            ToolResult.Ok("Поиск: $query")
        },
        edit: suspend (
            noteIdOrTitle: String?,
            operation: String,
            text: String?,
            targetFragment: String?,
            paragraphIndex: Int?,
            preserveOriginalText: Boolean?,
        ) -> ToolResult = { _, operation, _, _, _, _ ->
            ToolResult.Ok("Изменение заметки: $operation")
        },
        delete: suspend (noteIdOrTitle: String) -> ToolResult = { id ->
            ToolResult.Ok("Удалена заметка: $id")
        },
        notebooks: suspend (
            action: String,
            name: String?,
            newName: String?,
        ) -> ToolResult = { action, name, _ ->
            ToolResult.Ok("notebooks $action ${name.orEmpty()}")
        },
        share: suspend (
            noteIdOrTitle: String,
            format: String,
            channel: String?,
        ) -> ToolResult = { target, format, _ ->
            ToolResult.Ok("Шеринг заметки: $target ($format)")
        },
        deleteBoundNotebook: (suspend (Long, String) -> ToolResult)? = null,
    ): List<AgentTool> = listOf(
        createTool(create),
        listTool(list),
        openTool(open),
        readTool(read),
        navigateTool(navigate),
        searchTool(search),
        editTool(edit),
        deleteTool(delete),
        notebooksTool(notebooks, deleteBoundNotebook),
        shareTool(share),
    )

    private fun createTool(
        create: suspend (
            title: String,
            content: String?,
            notebook: String?,
            preserveOriginalText: Boolean,
        ) -> ToolResult,
    ) = AgentTool(
        name = CREATE,
        description = "Создать заметку во встроенном офлайн-блокноте Vox (SQLite). SAFE. " +
            "Когда «Заметки» по умолчанию = Vox — вызывай СРАЗУ вместо " +
            "create_note и open_app. " +
            "preserve_original_text — сохранять диктовку дословно " +
            "(пунктуация/орфография без правок). " +
            "notebook — имя блокнота (создаст, если нет).",
        sensitivity = ToolSensitivity.SAFE,
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("title") {
                    put("type", "string")
                    put("description", "Заголовок заметки")
                }
                putJsonObject("content") { put("type", "string") }
                putJsonObject("notebook") {
                    put("type", "string")
                    put("description", "Имя блокнота")
                }
                putJsonObject("preserve_original_text") { put("type", "boolean") }
            }
            put("required", JsonArray(listOf(JsonPrimitive("title"))))
        },
        execute = { args, _ ->
            val title = Args.string(args, "title")
                ?: return@AgentTool ToolResult.Err("Нужен title")
            val preserve = parseBool(args, "preserve_original_text") ?: false
            create(
                title,
                Args.string(args, "content") ?: Args.string(args, "body"),
                Args.string(args, "notebook"),
                preserve,
            )
        },
    )

    private fun listTool(
        list: suspend (
            notebook: String?,
            query: String?,
        ) -> ToolResult,
    ) = AgentTool(
        name = LIST,
        description =
        "Список заметок Vox (офлайн). SAFE. Фильтр notebook и " +
            "необязательный query по заголовку.",
        sensitivity = ToolSensitivity.SAFE,
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("notebook") { put("type", "string") }
                putJsonObject("query") { put("type", "string") }
            }
        },
        execute = { args, _ ->
            list(Args.string(args, "notebook"), Args.string(args, "query"))
        },
    )

    private fun openTool(open: suspend (noteIdOrTitle: String) -> ToolResult) = AgentTool(
        name = OPEN,
        description =
        "Открыть заметку для голосового чтения/редактирования (курсор с начала). SAFE. " +
            "note_id_or_title — id или заголовок.",
        sensitivity = ToolSensitivity.SAFE,
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("note_id_or_title") { put("type", "string") }
            }
            put("required", JsonArray(listOf(JsonPrimitive("note_id_or_title"))))
        },
        execute = { args, _ ->
            val idOrTitle = noteIdOrTitleFrom(args)
                ?: return@AgentTool ToolResult.Err("Нужен note_id_or_title")
            open(idOrTitle)
        },
    )

    private fun readTool(
        read: suspend (
            noteIdOrTitle: String?,
            mode: String,
            paragraphIndex: Int?,
            endIndex: Int?,
        ) -> ToolResult,
    ) = AgentTool(
        name = READ,
        description = "Прочитать заметку или фрагмент вслух (офлайн). SAFE. " +
            "mode: full|current|next|prev|paragraph|range. " +
            "paragraph_index / end_index — 1-based для paragraph и range. " +
            "Без note_id_or_title — активная открытая заметка.",
        sensitivity = ToolSensitivity.SAFE,
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("note_id_or_title") { put("type", "string") }
                putJsonObject("mode") {
                    put("type", "string")
                    put("description", "full|current|next|prev|paragraph|range")
                }
                putJsonObject("paragraph_index") { put("type", "integer") }
                putJsonObject("end_index") { put("type", "integer") }
            }
            put("required", JsonArray(listOf(JsonPrimitive("mode"))))
        },
        execute = { args, _ ->
            val mode = Args.string(args, "mode")?.trim()?.lowercase()
                ?: return@AgentTool ToolResult.Err("Нужен mode")
            read(
                noteIdOrTitleFrom(args),
                mode,
                Args.int(args, "paragraph_index"),
                Args.int(args, "end_index"),
            )
        },
    )

    private fun navigateTool(
        navigate: suspend (
            target: String,
            paragraphIndex: Int?,
            query: String?,
        ) -> ToolResult,
    ) = AgentTool(
        name = NAVIGATE,
        description = "Переместить голосовой курсор в заметке. SAFE. " +
            "target: start|end|next|prev|paragraph|find. " +
            "paragraph_index для paragraph; query для find.",
        sensitivity = ToolSensitivity.SAFE,
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("target") {
                    put("type", "string")
                    put("description", "start|end|next|prev|paragraph|find")
                }
                putJsonObject("paragraph_index") { put("type", "integer") }
                putJsonObject("query") { put("type", "string") }
            }
            put("required", JsonArray(listOf(JsonPrimitive("target"))))
        },
        execute = { args, _ ->
            val target = Args.string(args, "target")?.trim()?.lowercase()
                ?: return@AgentTool ToolResult.Err("Нужен target")
            navigate(
                target,
                Args.int(args, "paragraph_index"),
                Args.string(args, "query"),
            )
        },
    )

    private fun searchTool(
        search: suspend (
            query: String,
            noteIdOrTitle: String?,
            notebook: String?,
        ) -> ToolResult,
    ) = AgentTool(
        name = SEARCH,
        description = "Поиск текста в заметках Vox (офлайн). SAFE. " +
            "query обязателен; note_id_or_title и notebook сужают область.",
        sensitivity = ToolSensitivity.SAFE,
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("query") { put("type", "string") }
                putJsonObject("note_id_or_title") { put("type", "string") }
                putJsonObject("notebook") { put("type", "string") }
            }
            put("required", JsonArray(listOf(JsonPrimitive("query"))))
        },
        execute = { args, _ ->
            val query = Args.string(args, "query")
                ?: return@AgentTool ToolResult.Err("Нужен query")
            search(query, noteIdOrTitleFrom(args), Args.string(args, "notebook"))
        },
    )

    private fun editTool(
        edit: suspend (
            noteIdOrTitle: String?,
            operation: String,
            text: String?,
            targetFragment: String?,
            paragraphIndex: Int?,
            preserveOriginalText: Boolean?,
        ) -> ToolResult,
    ) = AgentTool(
        name = EDIT,
        description = "Изменить заметку Vox (офлайн). SAFE. " +
            "operation: " +
            "append|prepend|insert_after_paragraph|insert_at_cursor|replace_fragment| " +
            "replace_paragraph|delete_paragraph|set_title|set_notebook|" +
            "set_preserve_original. " +
            "preserve_original_text — дословное сохранение при правках. " +
            "Перед исправлением орфографии/грамматики без явной просьбы — " +
            "предложи текст и спроси разрешение.",
        sensitivity = ToolSensitivity.SAFE,
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("note_id_or_title") { put("type", "string") }
                putJsonObject("operation") { put("type", "string") }
                putJsonObject("text") { put("type", "string") }
                putJsonObject("target_fragment") { put("type", "string") }
                putJsonObject("paragraph_index") { put("type", "integer") }
                putJsonObject("preserve_original_text") { put("type", "boolean") }
            }
            put("required", JsonArray(listOf(JsonPrimitive("operation"))))
        },
        execute = { args, _ ->
            val operation = Args.string(args, "operation")?.trim()?.lowercase()
                ?: return@AgentTool ToolResult.Err("Нужен operation")
            edit(
                noteIdOrTitleFrom(args),
                operation,
                Args.string(args, "text"),
                Args.string(args, "target_fragment"),
                Args.int(args, "paragraph_index"),
                parseBool(args, "preserve_original_text"),
            )
        },
    )

    private fun deleteTool(delete: suspend (noteIdOrTitle: String) -> ToolResult) = AgentTool(
        name = DELETE,
        description = "Удалить заметку Vox по id или заголовку. " +
            "ДЕСТРУКТИВНО: требует голосового подтверждения «подтверждаю». " +
            "Сразу вызывай tool — НЕ спрашивай подтверждение обычным текстом с tools=[].",
        sensitivity = ToolSensitivity.SENSITIVE,
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("note_id_or_title") { put("type", "string") }
            }
            put("required", JsonArray(listOf(JsonPrimitive("note_id_or_title"))))
        },
        execute = { args, _ ->
            val idOrTitle = noteIdOrTitleFrom(args)
                ?: return@AgentTool ToolResult.Err("Нужен note_id_or_title")
            delete(idOrTitle)
        },
    )

    private fun notebooksTool(
        notebooks: suspend (
            action: String,
            name: String?,
            newName: String?,
        ) -> ToolResult,
        deleteBoundNotebook: (suspend (Long, String) -> ToolResult)?,
    ) = AgentTool(
        name = NOTEBOOKS,
        description = "Управление блокнотами заметок Vox. SAFE. " +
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
                deleteBoundNotebook != null
            ) {
                val id = Args.string(args, "id")?.toLongOrNull()
                    ?: return@AgentTool ToolResult.Err("Не указан id")
                val name =
                    Args.string(args, "name")
                        ?: return@AgentTool ToolResult.Err("Не указано имя")
                return@AgentTool deleteBoundNotebook(id, name)
            }
            notebooks(
                action,
                Args.string(args, "name"),
                Args.string(args, "new_name"),
            )
        },
    )

    private fun shareTool(
        share: suspend (
            noteIdOrTitle: String,
            format: String,
            channel: String?,
        ) -> ToolResult,
    ) = AgentTool(
        name = SHARE,
        description = "Подготовить текст заметки Vox и открыть отправку (ACTION_SEND). SAFE. " +
            "format: txt_file|text. " +
            "НЕ говори «отправлено», пока реальная отправка не подтверждена.",
        sensitivity = ToolSensitivity.SAFE,
        parameters = buildJsonObject {
            put("type", "object")
            putJsonObject("properties") {
                putJsonObject("note_id_or_title") { put("type", "string") }
                putJsonObject("format") {
                    put("type", "string")
                    put("description", "txt_file|text")
                }
                putJsonObject("channel") {
                    put("type", "string")
                    put("description", "messenger|mail|system (опционально)")
                }
            }
            put(
                "required",
                JsonArray(
                    listOf(
                        JsonPrimitive("note_id_or_title"),
                        JsonPrimitive("format"),
                    ),
                ),
            )
        },
        execute = { args, _ ->
            val target = noteIdOrTitleFrom(args)
                ?: return@AgentTool ToolResult.Err("Нужен note_id_or_title")
            val format = Args.string(args, "format")?.trim()?.lowercase()
                ?: return@AgentTool ToolResult.Err("Нужен format")
            share(target, format, Args.string(args, "channel"))
        },
    )

    /** True when [vox_notes_notebooks] args request a destructive delete. */
    fun isNotebooksDelete(arguments: String): Boolean {
        val action = Args.string(arguments, "action")?.trim()?.lowercase().orEmpty()
        return action == "delete"
    }

    private fun noteIdOrTitleFrom(args: String): String? = Args.string(args, "note_id_or_title")
        ?: Args.string(args, "id_or_title")
        ?: Args.string(args, "id")
        ?: Args.string(args, "title")
        ?: Args.string(args, "query")

    private fun parseBool(args: String, key: String): Boolean? {
        val raw = Args.string(args, key) ?: return null
        return when {
            raw.equals("true", true) || raw == "1" -> true
            raw.equals("false", true) || raw == "0" -> false
            else -> null
        }
    }
}
