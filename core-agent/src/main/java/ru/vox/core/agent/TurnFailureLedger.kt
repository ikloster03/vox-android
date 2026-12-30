package ru.vox.core.agent

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Tracks unresolved tool failures for one agent run (including step-budget
 * continuation).
 *
 * Keys are action identities (tool + normalized target), not bare tool names.
 * A later success clears only the same identity. Passive tools clear their own
 * failure on a later Ok, but never clear another tool's failure. Screen
 * handoffs («продолжи через ui_action») clear only when the same goal has
 * verified evidence — not on an arbitrary `ui_action` success.
 */
class TurnFailureLedger {
    private val unresolved = linkedMapOf<String, Entry>()
    private val softKeys = linkedSetOf<String>()

    fun recordUnknownTool(name: String) {
        putHard(unknownKey(name), "unknown:$name")
    }

    fun recordDenied(toolName: String, argsJson: String? = null) {
        putHard(actionKey(toolName, argsJson), "denied:$toolName")
    }

    fun record(toolName: String, result: ToolResult, argsJson: String? = null) {
        val key = actionKey(toolName, argsJson)
        when (result) {
            is ToolResult.Err -> {
                put(key, "err:${result.message}", soft = isSoftObservation(toolName))
            }
            is ToolResult.Ok -> {
                when {
                    isUnconfirmedGoal(result.output) -> {
                        putHard(key, "unconfirmed:${result.output}")
                    }
                    isScreenHandoff(result.output) -> {
                        // Pending screen handoff for this identity — not a hard
                        // send failure, but still blocks Completed until evidence.
                        putHard(key, "handoff:${result.output}")
                    }
                    looksLikeGoalEvidence(toolName, result.output) -> {
                        unresolved.remove(key)
                        softKeys.remove(key)
                        clearSoftObservations()
                    }
                    isPassive(toolName) -> {
                        // Own later success clears this passive failure only.
                        unresolved.remove(key)
                        softKeys.remove(key)
                    }
                    else -> {
                        unresolved.remove(key)
                        softKeys.remove(key)
                        if (isPrimaryGoalTool(toolName)) {
                            clearSoftObservations()
                        }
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
    }

    private fun putHard(key: String, detail: String) = put(key, detail, soft = false)

    private fun put(key: String, detail: String, soft: Boolean) {
        unresolved[key] = Entry(detail, soft)
        if (soft) softKeys += key else softKeys.remove(key)
    }

    private fun clearSoftObservations() {
        softKeys.toList().forEach { unresolved.remove(it) }
        softKeys.clear()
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
                lower.contains("пока заметка реально не сохранена")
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
                else -> !isIncomplete(output)
            }
        }

        fun actionKey(toolName: String, argsJson: String?): String {
            val target = normalizeTarget(toolName, argsJson)
            return if (target.isNullOrBlank()) {
                "action:$toolName"
            } else {
                "action:$toolName:$target"
            }
        }

        private fun unknownKey(name: String): String = "unknown:$name"

        fun normalizeTarget(toolName: String, argsJson: String?): String? {
            if (argsJson.isNullOrBlank()) return null
            return when (toolName) {
                BuiltinTools.SEND_TELEGRAM_MESSAGE ->
                    norm(Args.string(argsJson, "chat"))
                BuiltinTools.OPEN_APP ->
                    norm(Args.string(argsJson, "package") ?: argsJson.trim().trim('"'))
                BuiltinTools.GET_WEATHER ->
                    norm(
                        Args.string(argsJson, "city")
                            ?: Args.string(argsJson, "place")
                            ?: Args.string(argsJson, "location"),
                    ) ?: "_"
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
                BuiltinTools.UI_ACTION,
                BuiltinTools.WAIT_FOR,
                -> uiTarget(argsJson)
                BuiltinTools.READ_SCREEN,
                BuiltinTools.GET_CURRENT_TIME,
                BuiltinTools.GET_LAST_ACTION,
                BuiltinTools.LIST_PLAN_TASKS,
                BuiltinTools.UPDATE_PROGRESS,
                BuiltinTools.ANALYZE_SCREEN_VISION,
                -> "_"
                else -> null
            }
        }

        private fun uiTarget(argsJson: String): String? {
            val root = runCatching {
                json.parseToJsonElement(argsJson).jsonObject
            }.getOrNull()
            val action = norm(
                root?.let { string(it, "action") } ?: Args.string(argsJson, "action"),
            ) ?: "act"
            val selector = root?.get("selector") as? JsonObject
            val label = norm(
                string(selector, "text_contains")
                    ?: string(selector, "text")
                    ?: string(selector, "content_desc")
                    ?: string(selector, "contentDescription")
                    ?: string(selector, "resource_id")
                    ?: string(selector, "resourceId")
                    ?: string(root, "text_contains")
                    ?: string(root, "content_desc")
                    ?: string(root, "contentDescription")
                    ?: string(root, "resource_id")
                    ?: string(root, "resourceId")
                    ?: string(root, "row_time")
                    ?: string(root, "rowTime"),
            )
            if (label != null) return "a=$action|sel=$label"
            val node = Args.int(argsJson, "node") ?: Args.int(argsJson, "node_id")
            if (node != null) return "a=$action|n=$node"
            val x = Args.int(argsJson, "x")
            val y = Args.int(argsJson, "y")
            if (x != null && y != null) return "a=$action|xy=$x,$y"
            // set_text: identity by typed payload prefix so retries can match.
            if (action == "set_text" || action == "type") {
                val typed = norm(Args.string(argsJson, "text"))?.take(32)
                if (typed != null) return "a=$action|text=$typed"
            }
            return "a=$action"
        }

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
