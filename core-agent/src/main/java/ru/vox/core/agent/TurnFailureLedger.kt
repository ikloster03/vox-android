package ru.vox.core.agent

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put

/**
 * Tracks unresolved tool failures for one agent run (including step-budget
 * continuation).
 *
 * Keys are action identities (tool + normalized target), not bare tool names.
 * A later success clears only the same identity. Passive tools clear their own
 * failure on a later Ok, but never clear another tool's failure. Screen
 * handoffs («продолжи через ui_action») clear only on [ToolResult.GoalAchieved]
 * for the same identity (or a same-tool Ok with verified evidence) — not on an
 * arbitrary `ui_action` success. Intermediate `ui_action` misses settle when
 * that goal evidence arrives, without letting an unrelated tap clear them.
 */
class TurnFailureLedger {
    private val unresolved = linkedMapOf<String, Entry>()
    private val softKeys = linkedSetOf<String>()
    /** UI miss key → primary goal key it belonged to (open handoff/unconfirmed). */
    private val uiMissRelatedGoal = linkedMapOf<String, String>()

    fun recordUnknownTool(name: String) {
        putHard(unknownKey(name), "unknown:$name")
    }

    fun recordDenied(toolName: String, argsJson: String? = null) {
        putHard(actionKey(toolName, argsJson), "denied:$toolName")
    }

    fun record(
        toolName: String,
        result: ToolResult,
        argsJson: String? = null,
        screenJson: String? = null,
    ) {
        when (result) {
            is ToolResult.GoalAchieved -> {
                val key = actionKey(result.identityTool, result.identityArgsJson)
                unresolved.remove(key)
                softKeys.remove(key)
                clearSoftObservations()
                clearUiActionMissesFor(key)
            }
            is ToolResult.Err -> {
                val key = actionKey(toolName, argsJson, screenJson)
                when {
                    isScreenHandoff(result.message) ->
                        putHard(key, "handoff:${result.message}")
                    isUnconfirmedGoal(result.message) ->
                        putHard(key, "unconfirmed:${result.message}")
                    else -> {
                        put(key, "err:${result.message}", soft = isSoftObservation(toolName))
                        if (toolName == BuiltinTools.UI_ACTION) {
                            tagUiMissWithOpenGoal(key)
                        }
                    }
                }
            }
            is ToolResult.Ok -> {
                val key = actionKey(toolName, argsJson, screenJson)
                when {
                    isUnconfirmedGoal(result.output) -> {
                        putHard(key, "unconfirmed:${result.output}")
                    }
                    isScreenHandoff(result.output) -> {
                        putHard(key, "handoff:${result.output}")
                    }
                    looksLikeGoalEvidence(toolName, result.output) -> {
                        unresolved.remove(key)
                        softKeys.remove(key)
                        clearSoftObservations()
                        clearUiActionMissesFor(key)
                    }
                    unresolved[key]?.detail?.startsWith("handoff:") == true ||
                        unresolved[key]?.detail?.startsWith("unconfirmed:") == true -> Unit
                    isPassive(toolName) -> {
                        // Own later success only — never settle another action's failure.
                        unresolved.remove(key)
                        softKeys.remove(key)
                        uiMissRelatedGoal.remove(key)
                    }
                    else -> {
                        // Action-tool Ok clears only its own key (and softs of that key).
                        unresolved.remove(key)
                        softKeys.remove(key)
                        uiMissRelatedGoal.remove(key)
                    }
                }
            }
            is ToolResult.NeedsConfirmation,
            is ToolResult.NeedsClarification,
            -> Unit
        }
    }

    fun hasUnresolved(): Boolean = unresolved.isNotEmpty()

    fun snapshot(): Map<String, String> =
        unresolved.mapValues { it.value.detail }

    fun restore(entries: Map<String, String>) {
        unresolved.clear()
        softKeys.clear()
        uiMissRelatedGoal.clear()
        entries.forEach { (k, v) ->
            val soft = k.startsWith("action:read_screen") ||
                k.startsWith("action:wait_for") ||
                k.startsWith("action:analyze_screen_vision") ||
                k.startsWith("action:update_progress") ||
                k.startsWith("action:get_last_action") ||
                k.startsWith("action:list_plan_tasks")
            put(k, v, soft = soft)
        }
    }

    fun clear() {
        unresolved.clear()
        softKeys.clear()
        uiMissRelatedGoal.clear()
    }

    private fun putHard(key: String, detail: String) = put(key, detail, soft = false)

    private fun put(key: String, detail: String, soft: Boolean) {
        unresolved[key] = Entry(detail, soft)
        if (soft) softKeys += key else softKeys.remove(key)
    }

    private fun clearSoftObservations() {
        softKeys.toList().forEach {
            unresolved.remove(it)
            uiMissRelatedGoal.remove(it)
        }
        softKeys.clear()
    }

    /**
     * Settle intermediate UI misses that belonged to [goalKey] only.
     * Success of another goal must not clear them.
     */
    private fun clearUiActionMissesFor(goalKey: String) {
        uiMissRelatedGoal
            .filter { it.value == goalKey }
            .keys
            .toList()
            .forEach {
                unresolved.remove(it)
                softKeys.remove(it)
                uiMissRelatedGoal.remove(it)
            }
    }

    private fun tagUiMissWithOpenGoal(uiKey: String) {
        val related = unresolved.entries.lastOrNull { (k, e) ->
            k != uiKey &&
                !k.startsWith("action:${BuiltinTools.UI_ACTION}") &&
                (e.detail.startsWith("handoff:") || e.detail.startsWith("unconfirmed:"))
        }?.key ?: return
        uiMissRelatedGoal[uiKey] = related
    }

    private data class Entry(val detail: String, val soft: Boolean)

    companion object {
        private val json = Json { ignoreUnknownKeys = true }

        private val PASSIVE = setOf(
            BuiltinTools.READ_SCREEN,
            BuiltinTools.WAIT_FOR,
            BuiltinTools.UPDATE_PROGRESS,
            BuiltinTools.ANALYZE_SCREEN_VISION,
            BuiltinTools.GET_LAST_ACTION,
            BuiltinTools.LIST_PLAN_TASKS,
            BuiltinTools.GET_CURRENT_TIME,
            BuiltinTools.GET_WEATHER,
            SystemApiTools.SEARCH_CONTACTS,
            SystemApiTools.GET_CALL_LOG,
            SystemApiTools.READ_SMS,
            SystemApiTools.LIST_CALENDAR_EVENTS,
            AppFunctionsTools.LIST_APP_FUNCTIONS,
            VoxTasksTools.LIST,
            VoxNotesTools.LIST,
            VoxNotesTools.READ,
            VoxNotesTools.OPEN,
            VoxNotesTools.SEARCH,
            VoxNotesTools.NAVIGATE,
            BuiltinTools.PAUSE_CURRENT_TASK,
            BuiltinTools.RESUME_PLAN_TASK,
        )

        private val SOFT_OBSERVATION = setOf(
            BuiltinTools.READ_SCREEN,
            BuiltinTools.WAIT_FOR,
            BuiltinTools.UPDATE_PROGRESS,
            BuiltinTools.ANALYZE_SCREEN_VISION,
            BuiltinTools.GET_LAST_ACTION,
            BuiltinTools.LIST_PLAN_TASKS,
        )

        private val PRIMARY_GOAL = setOf(
            BuiltinTools.SEND_TELEGRAM_MESSAGE,
            BuiltinTools.CALL_CONTACT,
            BuiltinTools.CALL_TELEGRAM,
            BuiltinTools.CREATE_NOTE,
            BuiltinTools.COMPOSE_EMAIL,
            BuiltinTools.SET_ALARM,
            BuiltinTools.SET_TIMER,
            BuiltinTools.OPEN_APP,
            BuiltinTools.FORGET_FACT,
            BuiltinTools.UI_ACTION,
            SystemApiTools.SEND_SMS,
            SystemApiTools.CALL_PHONE,
        )

        /**
         * Tools that mutate device/user state and MUST have an explicit identity
         * rule in [normalizeTarget]. Read-only / session tools live in [PASSIVE].
         * The schema regression test fails when a new state-changing tool is
         * registered without being listed here.
         */
        val EXPLICIT_IDENTITY_TOOLS: Set<String> = setOf(
            BuiltinTools.OPEN_APP,
            BuiltinTools.SEND_TELEGRAM_MESSAGE,
            BuiltinTools.UI_ACTION,
            BuiltinTools.CALL_CONTACT,
            BuiltinTools.CALL_TELEGRAM,
            BuiltinTools.SET_ALARM,
            BuiltinTools.SET_TIMER,
            BuiltinTools.GET_WEATHER,
            BuiltinTools.REMEMBER_FACT,
            BuiltinTools.FORGET_FACT,
            BuiltinTools.CREATE_NOTE,
            BuiltinTools.COMPOSE_EMAIL,
            BuiltinTools.OPEN_URL,
            BuiltinTools.WAIT_FOR,
            BuiltinTools.ADD_PLAN_TASK,
            BuiltinTools.EDIT_PLAN_TASK,
            BuiltinTools.DELETE_PLAN_TASK,
            SystemApiTools.CREATE_CONTACT,
            SystemApiTools.CALL_PHONE,
            SystemApiTools.SEND_SMS,
            SystemApiTools.CREATE_CALENDAR_EVENT,
            SystemApiTools.DELETE_CALENDAR_EVENT,
            SystemApiTools.MEDIA_CONTROL,
            SystemApiTools.SET_VOLUME,
            AppFunctionsTools.EXECUTE_APP_FUNCTION,
            VoxTasksTools.CREATE,
            VoxTasksTools.UPDATE,
            VoxTasksTools.DELETE,
            VoxTasksTools.PROJECTS,
            VoxTasksTools.SHARE,
            VoxNotesTools.CREATE,
            VoxNotesTools.EDIT,
            VoxNotesTools.DELETE,
            VoxNotesTools.NOTEBOOKS,
            VoxNotesTools.SHARE,
        )

        fun isPassive(toolName: String): Boolean = toolName in PASSIVE

        fun isSoftObservation(toolName: String): Boolean = toolName in SOFT_OBSERVATION

        fun isPrimaryGoalTool(toolName: String): Boolean = toolName in PRIMARY_GOAL

        fun isIncomplete(output: String): Boolean =
            CallActionHeuristics.toolOutputNeedsFollowup(output)

        /** Deliberate «finish through the screen» — not yet a verified goal. */
        fun isScreenHandoff(output: String): Boolean {
            val lower = output.lowercase()
            if (isUnconfirmedGoal(output)) return false
            return lower.contains("продолжи шаги") ||
                lower.contains("продолжи через") ||
                lower.contains("продолжаю через экран") ||
                lower.contains("ещё не начат") ||
                lower.contains("не удалось отправить автоматически")
        }

        fun isUnconfirmedGoal(output: String): Boolean {
            val lower = output.lowercase()
            return lower.contains("отправка не подтверждена") ||
                lower.contains("пока заметка реально не сохранена") ||
                lower.contains(TelegramSendClickPolicyHint.DO_NOT_RESEND_NEEDLE)
        }

        fun looksLikeGoalEvidence(toolName: String, output: String): Boolean {
            if (isIncomplete(output)) return false
            val lower = output.lowercase()
            return when (toolName) {
                BuiltinTools.SEND_TELEGRAM_MESSAGE ->
                    lower.contains("текст убран из поля ввода") ||
                        lower.contains("похоже, сообщение ушло") ||
                        lower.contains("сообщение доставлено")
                BuiltinTools.CREATE_NOTE ->
                    lower.contains("заметка сохранена") ||
                        lower.contains("заметка создана") ||
                        (lower.contains("создал") && lower.contains("заметк"))
                BuiltinTools.CALL_CONTACT,
                BuiltinTools.CALL_TELEGRAM,
                ->
                    lower.contains("звоню") ||
                        lower.contains("набираю") ||
                        lower.contains("звонок начат")
                // Never treat ordinary Ok (read_screen, open_app, set_volume, …)
                // as goal evidence — that would erase unrelated UI misses.
                else -> false
            }
        }

        /**
         * Build `GoalAchieved.identityArgsJson` with the JSON API so quotes /
         * backslashes in chat names stay valid, using the same normalization as
         * [normalizeTarget] for [BuiltinTools.SEND_TELEGRAM_MESSAGE].
         */
        fun telegramIdentityArgsJson(chat: String): String {
            val normalized = resolveTelegramChat(chat, text = null) ?: norm(chat).orEmpty()
            return buildJsonObject { put("chat", normalized) }.toString()
        }

        /**
         * Align with [TelegramSendPlanner.normalizeChatAndText] swap heuristic so
         * a rewritten chat argument keys the same as GoalAchieved.
         */
        fun resolveTelegramChat(chat: String?, text: String?): String? {
            val c = chat?.trim().orEmpty()
            val t = text?.trim().orEmpty()
            if (c.isEmpty()) return null
            if (t.isNotEmpty() && looksLikeMessageBody(c) && looksLikeChatName(t)) {
                return norm(t)
            }
            return norm(c)
        }

        private fun looksLikeMessageBody(value: String): Boolean {
            val v = value.trim()
            if (v.length >= 40) return true
            val words = v.split(Regex("""\s+""")).filter { it.isNotEmpty() }
            if (words.size >= 4) return true
            if (v.contains('?') || v.contains('!')) return true
            if (v.count { it == '.' } >= 1 && words.size >= 3) return true
            return false
        }

        private fun looksLikeChatName(value: String): Boolean {
            val v = value.trim()
            if (v.isEmpty() || v.length > 40) return false
            val words = v.split(Regex("""\s+""")).filter { it.isNotEmpty() }
            return words.size <= 3 && !looksLikeMessageBody(v)
        }

        fun actionKey(
            toolName: String,
            argsJson: String?,
            screenJson: String? = null,
        ): String {
            val target = normalizeTarget(toolName, argsJson, screenJson)
            return if (target.isNullOrBlank()) {
                "action:$toolName"
            } else {
                "action:$toolName:$target"
            }
        }

        private fun unknownKey(name: String): String = "unknown:$name"

        fun normalizeTarget(
            toolName: String,
            argsJson: String?,
            screenJson: String? = null,
        ): String? {
            if (argsJson.isNullOrBlank()) {
                return when (toolName) {
                    BuiltinTools.READ_SCREEN,
                    BuiltinTools.GET_CURRENT_TIME,
                    BuiltinTools.GET_LAST_ACTION,
                    BuiltinTools.LIST_PLAN_TASKS,
                    BuiltinTools.UPDATE_PROGRESS,
                    BuiltinTools.ANALYZE_SCREEN_VISION,
                    BuiltinTools.PAUSE_CURRENT_TASK,
                    -> "_"
                    else -> null
                }
            }
            val explicit = when (toolName) {
                BuiltinTools.SEND_TELEGRAM_MESSAGE ->
                    resolveTelegramChat(
                        Args.string(argsJson, "chat"),
                        Args.string(argsJson, "text"),
                    )
                BuiltinTools.OPEN_APP ->
                    norm(Args.string(argsJson, "package") ?: argsJson.trim().trim('"'))
                BuiltinTools.GET_WEATHER ->
                    norm(
                        Args.string(argsJson, "city")
                            ?: Args.string(argsJson, "place")
                            ?: Args.string(argsJson, "location"),
                    ) ?: "_"
                BuiltinTools.REMEMBER_FACT ->
                    norm(Args.string(argsJson, "text"))?.take(48)
                BuiltinTools.FORGET_FACT ->
                    norm(Args.string(argsJson, "query") ?: Args.string(argsJson, "text"))
                BuiltinTools.CALL_CONTACT,
                BuiltinTools.CALL_TELEGRAM,
                ->
                    norm(
                        Args.string(argsJson, "name_or_number")
                            ?: Args.string(argsJson, "name")
                            ?: Args.string(argsJson, "number")
                            ?: Args.string(argsJson, "chat"),
                    )
                BuiltinTools.SET_ALARM -> {
                    val h = Args.int(argsJson, "hour")
                    val m = Args.int(argsJson, "minute") ?: Args.int(argsJson, "minutes") ?: 0
                    if (h != null) "t=%02d:%02d".format(h, m) else null
                }
                BuiltinTools.SET_TIMER -> {
                    val sec = Args.int(argsJson, "length_seconds")
                        ?: Args.int(argsJson, "seconds")
                        ?: Args.int(argsJson, "length")
                    sec?.let { "sec=$it" }
                }
                BuiltinTools.COMPOSE_EMAIL ->
                    norm(
                        Args.string(argsJson, "to")
                            ?: Args.string(argsJson, "email")
                            ?: Args.string(argsJson, "recipient"),
                    )
                BuiltinTools.CREATE_NOTE ->
                    norm(
                        Args.string(argsJson, "body")
                            ?: Args.string(argsJson, "text")
                            ?: Args.string(argsJson, "title"),
                    )?.take(48)
                BuiltinTools.OPEN_URL ->
                    norm(
                        Args.string(argsJson, "url")
                            ?: Args.string(argsJson, "link")
                            ?: Args.string(argsJson, "uri"),
                    )
                BuiltinTools.UI_ACTION,
                BuiltinTools.WAIT_FOR,
                -> uiTarget(argsJson, screenJson)
                BuiltinTools.ADD_PLAN_TASK ->
                    norm(Args.string(argsJson, "title"))
                BuiltinTools.EDIT_PLAN_TASK,
                BuiltinTools.DELETE_PLAN_TASK,
                BuiltinTools.RESUME_PLAN_TASK,
                ->
                    norm(
                        Args.string(argsJson, "id_or_title")
                            ?: Args.string(argsJson, "id")
                            ?: Args.string(argsJson, "title")
                            ?: Args.string(argsJson, "query"),
                    )
                SystemApiTools.SEND_SMS ->
                    norm(
                        Args.string(argsJson, "phone_number")
                            ?: Args.string(argsJson, "phone")
                            ?: Args.string(argsJson, "number"),
                    )
                SystemApiTools.CALL_PHONE ->
                    norm(
                        Args.string(argsJson, "phone_number")
                            ?: Args.string(argsJson, "number")
                            ?: Args.string(argsJson, "phone"),
                    )
                SystemApiTools.CREATE_CONTACT ->
                    norm(Args.string(argsJson, "name"))
                SystemApiTools.CREATE_CALENDAR_EVENT ->
                    norm(
                        listOfNotNull(
                            Args.string(argsJson, "title"),
                            Args.string(argsJson, "start_iso") ?: Args.string(argsJson, "start"),
                        ).joinToString("|").takeIf { it.isNotBlank() },
                    )
                SystemApiTools.DELETE_CALENDAR_EVENT ->
                    norm(
                        Args.string(argsJson, "event_id") ?: Args.string(argsJson, "id"),
                    )
                SystemApiTools.MEDIA_CONTROL ->
                    norm(Args.string(argsJson, "action"))
                SystemApiTools.SET_VOLUME -> {
                    val stream = norm(Args.string(argsJson, "stream"))
                    val level = Args.int(argsJson, "level_percent") ?: Args.int(argsJson, "level")
                    if (stream != null && level != null) "$stream@$level" else stream
                }
                AppFunctionsTools.EXECUTE_APP_FUNCTION ->
                    norm(
                        listOfNotNull(
                            Args.string(argsJson, "package_name") ?: Args.string(argsJson, "package"),
                            Args.string(argsJson, "function_id") ?: Args.string(argsJson, "functionId"),
                        ).joinToString("/").takeIf { it.isNotBlank() },
                    )
                VoxTasksTools.CREATE ->
                    norm(Args.string(argsJson, "title"))
                VoxTasksTools.UPDATE,
                VoxTasksTools.DELETE,
                VoxTasksTools.SHARE,
                ->
                    norm(
                        Args.string(argsJson, "task_id_or_title")
                            ?: Args.string(argsJson, "id_or_title")
                            ?: Args.string(argsJson, "id")
                            ?: Args.string(argsJson, "title")
                            ?: Args.string(argsJson, "task_ids_or_project"),
                    )
                VoxTasksTools.PROJECTS ->
                    norm(
                        listOfNotNull(
                            Args.string(argsJson, "action"),
                            Args.string(argsJson, "name"),
                        ).joinToString("|").takeIf { it.isNotBlank() },
                    )
                VoxNotesTools.CREATE ->
                    norm(
                        Args.string(argsJson, "title")
                            ?: Args.string(argsJson, "content")?.take(48),
                    )
                VoxNotesTools.EDIT,
                VoxNotesTools.DELETE,
                VoxNotesTools.SHARE,
                ->
                    norm(
                        Args.string(argsJson, "note_id_or_title")
                            ?: Args.string(argsJson, "id_or_title")
                            ?: Args.string(argsJson, "id")
                            ?: Args.string(argsJson, "title"),
                    )
                VoxNotesTools.NOTEBOOKS ->
                    norm(
                        listOfNotNull(
                            Args.string(argsJson, "action"),
                            Args.string(argsJson, "name"),
                        ).joinToString("|").takeIf { it.isNotBlank() },
                    )
                BuiltinTools.READ_SCREEN,
                BuiltinTools.GET_CURRENT_TIME,
                BuiltinTools.GET_LAST_ACTION,
                BuiltinTools.LIST_PLAN_TASKS,
                BuiltinTools.UPDATE_PROGRESS,
                BuiltinTools.ANALYZE_SCREEN_VISION,
                BuiltinTools.PAUSE_CURRENT_TASK,
                -> "_"
                else -> null
            }
            if (explicit != null) return explicit
            // Unknown state-changing tool: fingerprint normalized args, never bare name.
            return canonicalArgsFingerprint(argsJson)
        }

        /**
         * Resolve a distilled node id to a stable element identity (label /
         * resource id / role) from the screen snapshot in use for the call.
         */
        fun resolveNodeIdentity(nodeId: Int, screenJson: String?): String? {
            if (screenJson.isNullOrBlank()) return null
            val nodes = runCatching {
                json.parseToJsonElement(screenJson).jsonArray
            }.getOrNull() ?: return null
            for (el in nodes) {
                val obj = el as? JsonObject ?: continue
                val id = (obj["id"] as? JsonPrimitive)?.contentOrNull?.toIntOrNull()
                    ?: (obj["id"] as? JsonPrimitive)?.contentOrNull?.toDoubleOrNull()?.toInt()
                    ?: continue
                if (id != nodeId) continue
                val label = norm(
                    string(obj, "text")
                        ?: string(obj, "desc")
                        ?: string(obj, "content_desc")
                        ?: string(obj, "contentDescription")
                        ?: string(obj, "viewId")
                        ?: string(obj, "resource_id")
                        ?: string(obj, "resourceId")
                        ?: string(obj, "row"),
                )
                return label
            }
            return null
        }

        fun uiTarget(argsJson: String, screenJson: String? = null): String? {
            val root = runCatching {
                json.parseToJsonElement(argsJson).jsonObject
            }.getOrNull()
            val rawAction = norm(
                root?.let { string(it, "action") } ?: Args.string(argsJson, "action"),
            ) ?: "act"
            val action = when (rawAction) {
                "tap", "tap_node" -> "click"
                "input_text", "type" -> "set_text"
                else -> rawAction
            }
            val selector = root?.get("selector") as? JsonObject
            fun field(vararg names: String) = names.firstNotNullOfOrNull {
                string(selector, it) ?: string(root, it)
            }
            val label = norm(
                field("row_time", "rowTime", "time")
                    ?: string(selector, "text")
                    ?: field("text_contains", "textContains", "contains")
                    ?: field("content_desc", "contentDesc", "content_description", "contentDescription", "desc")
                    ?: field("resource_id", "resourceId", "view_id", "viewId")
                    ?: string(root, "text").takeIf { action == "click" || action == "act" },
            )
            val index = field("index")?.let { "|index=$it" }.orEmpty()
            if (label != null) return "a=$action|sel=$label$index"
            val node = Args.int(argsJson, "node") ?: Args.int(argsJson, "node_id")
            if (node != null) {
                val resolved = resolveNodeIdentity(node, screenJson)
                if (resolved != null) return "a=$action|sel=$resolved"
                return "a=$action|n=$node"
            }
            val x = Args.int(argsJson, "x")
            val y = Args.int(argsJson, "y")
            if (x != null && y != null) return "a=$action|xy=$x,$y"
            if (action == "set_text" || action == "type") {
                val typed = norm(Args.string(argsJson, "text"))?.take(32)
                if (typed != null) return "a=$action|text=$typed"
            }
            return "a=$action"
        }

        fun canonicalArgsFingerprint(argsJson: String): String {
            val root = runCatching {
                json.parseToJsonElement(argsJson)
            }.getOrNull() as? JsonObject ?: return "args=${argsJson.trim().take(64)}"
            val parts = root.entries
                .sortedBy { it.key }
                .mapNotNull { (k, v) ->
                    val value = when (v) {
                        is JsonPrimitive -> v.contentOrNull?.trim().orEmpty()
                        is JsonArray, is JsonObject -> v.toString()
                        else -> v.toString()
                    }.lowercase().replace(Regex("\\s+"), " ")
                    if (value.isEmpty()) null else "$k=$value"
                }
            if (parts.isEmpty()) return "_"
            return parts.joinToString("&").take(96)
        }

        /**
         * State-changing tools present in [allToolNames] that lack an explicit
         * identity rule. Used by the schema regression test.
         */
        fun stateChangingToolsMissingIdentityRule(allToolNames: Collection<String>): List<String> =
            allToolNames
                .filter { it !in PASSIVE && it !in EXPLICIT_IDENTITY_TOOLS }
                .sorted()

        private fun string(obj: JsonObject?, key: String): String? {
            if (obj == null) return null
            val el = obj[key] ?: return null
            return when (el) {
                is JsonPrimitive -> el.contentOrNull
                else -> el.toString()
            }?.trim()?.takeIf { it.isNotEmpty() }
        }

        private fun norm(raw: String?): String? =
            raw?.trim()?.lowercase()?.replace(Regex("\\s+"), " ")?.takeIf { it.isNotEmpty() }
    }
}

/** Avoid a hard dependency on feature-a11y from core-agent for the needle check. */
internal object TelegramSendClickPolicyHint {
    const val DO_NOT_RESEND_NEEDLE = "не вызывай send_telegram_message повторно"
}
