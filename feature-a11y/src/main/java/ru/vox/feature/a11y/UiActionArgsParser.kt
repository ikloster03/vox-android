package ru.vox.feature.a11y

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.intOrNull
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive

/**
 * Parses `ui_action` / `wait_for` JSON arguments into typed fields.
 * Supports nested `selector` objects and flat selector fields.
 */
object UiActionArgsParser {
    private val json = Json { ignoreUnknownKeys = true }

    data class Parsed(
        val action: String? = null,
        val nodeId: Int? = null,
        val tapX: Int? = null,
        val tapY: Int? = null,
        val text: String? = null,
        val direction: String? = null,
        val settle: ScreenSettleMode = ScreenSettleMode.NORMAL,
        val maxScrolls: Int? = null,
        val timeoutMs: Long? = null,
        val packageName: String? = null,
        val selector: UiNodeSelector? = null,
        /** Desired checked state for set_toggle / ensure_checked. */
        val desiredChecked: Boolean? = null,
        /** Optional row time hint (HH:mm) when resolving a list switch. */
        val rowTime: String? = null,
        val rowSubtitle: String? = null,
    )

    fun parse(argsJson: String): Parsed {
        val root = runCatching {
            json.parseToJsonElement(argsJson).jsonObject
        }.getOrNull() ?: return Parsed()

        val action = string(root, "action")
        val nodeId = int(root, "node") ?: int(root, "node_id")
        val tapX = numberAsInt(root, "x")
        val tapY = numberAsInt(root, "y")
        val text = string(root, "text")
        val direction = string(root, "direction")
        val settle = ScreenSettleMode.parse(string(root, "settle"))
        val maxScrolls = int(root, "max_scrolls") ?: int(root, "maxScrolls")
        val timeoutMs = long(root, "timeout_ms") ?: long(root, "timeoutMs")
        val packageName = string(root, "package_name")
            ?: string(root, "packageName")
            ?: string(root, "package")

        val nested = root["selector"] as? JsonObject
        // Flat selector fields only — do not treat top-level `text` as a selector here
        // (it is the typed string for set_text). Callers may promote text for
        // scroll_until / wait_for via [selectorForScrollOrWait].
        val selector = parseSelector(nested, root, promoteTopLevelText = false)
        val desiredChecked = parseDesiredChecked(root)
        val rowTime = string(root, "row_time")
            ?: string(root, "rowTime")
            ?: string(root, "time")
        val rowSubtitle = string(root, "row_subtitle")
            ?: string(root, "rowSubtitle")
            ?: string(root, "subtitle")

        return Parsed(
            action = action,
            nodeId = nodeId,
            tapX = tapX,
            tapY = tapY,
            text = text,
            direction = direction,
            settle = settle,
            maxScrolls = maxScrolls,
            timeoutMs = timeoutMs,
            packageName = packageName,
            selector = selector,
            desiredChecked = desiredChecked,
            rowTime = rowTime,
            rowSubtitle = rowSubtitle,
        )
    }

    /**
     * Parses desired checked for set_toggle: `checked`, `desired_checked`,
     * `desired`, or on/off/true/false strings.
     */
    fun parseDesiredChecked(root: JsonObject): Boolean? {
        boolean(root, "checked")?.let { return it }
        boolean(root, "desired_checked")?.let { return it }
        boolean(root, "desiredChecked")?.let { return it }
        val desired = string(root, "desired") ?: return null
        return when (desired.trim().lowercase()) {
            "true", "1", "yes", "on", "enabled", "вкл", "включено" -> true
            "false", "0", "no", "off", "disabled", "выкл", "выключено", "отключено" -> false
            else -> null
        }
    }

    /**
     * Selector for scroll_until / wait_for: allows top-level `text` / `text_contains`
     * as the match target when no nested selector was provided.
     */
    fun selectorForScrollOrWait(parsed: Parsed): UiNodeSelector? {
        parsed.selector?.let { return it }
        return UiNodeSelector.fromFlat(
            text = null,
            textContains = parsed.text,
            contentDesc = null,
            resourceId = null,
            className = null,
            clickableOnly = null,
            index = 0,
        )
    }

    /**
     * Builds a selector from nested object and/or flat fields.
     * Nested fields win over flat duplicates.
     * When [promoteTopLevelText] is false, flat `text` is ignored (set_text body).
     */
    fun parseSelector(
        nested: JsonObject?,
        flat: JsonObject?,
        promoteTopLevelText: Boolean = true,
    ): UiNodeSelector? {
        fun pickString(fromNestedOnly: Boolean = false, vararg keys: String): String? {
            for (key in keys) {
                nested?.let { string(it, key) }?.let { return it }
            }
            if (fromNestedOnly) return null
            for (key in keys) {
                flat?.let { string(it, key) }?.let { return it }
            }
            return null
        }

        fun pickBool(vararg keys: String): Boolean? {
            for (key in keys) {
                nested?.let { boolean(it, key) }?.let { return it }
            }
            for (key in keys) {
                flat?.let { boolean(it, key) }?.let { return it }
            }
            return null
        }

        fun pickInt(vararg keys: String): Int? {
            for (key in keys) {
                nested?.let { int(it, key) }?.let { return it }
            }
            for (key in keys) {
                flat?.let { int(it, key) }?.let { return it }
            }
            return null
        }

        val exactText = if (promoteTopLevelText) {
            pickString(false, "text")
        } else {
            // Only nested selector.text — never flat set_text body.
            pickString(fromNestedOnly = true, "text")
        }
        val textContains = pickString(false, "text_contains", "textContains", "contains")
        val contentDesc = pickString(false, "content_desc", "contentDesc", "content_description", "desc")
        val resourceId = pickString(false, "resource_id", "resourceId", "view_id", "viewId")
        val className = pickString(false, "class_name", "className", "cls")
        val clickableOnly = pickBool("clickable_only", "clickableOnly")
        val index = pickInt("index")

        return UiNodeSelector.fromFlat(
            text = exactText,
            textContains = textContains,
            contentDesc = contentDesc,
            resourceId = resourceId,
            className = className,
            clickableOnly = clickableOnly,
            index = index,
        )
    }

    private fun string(obj: JsonObject, key: String): String? {
        val el = obj[key] ?: return null
        return when (el) {
            is JsonPrimitive -> el.contentOrNull?.trim()?.ifBlank { null }
            else -> el.toString().trim().ifBlank { null }
        }
    }

    private fun int(obj: JsonObject, key: String): Int? {
        val el = obj[key] ?: return null
        if (el is JsonPrimitive) {
            el.intOrNull?.let { return it }
            return el.contentOrNull?.trim()?.toDoubleOrNull()?.toInt()
        }
        return null
    }

    private fun long(obj: JsonObject, key: String): Long? {
        val el = obj[key] ?: return null
        if (el is JsonPrimitive) {
            el.contentOrNull?.trim()?.toLongOrNull()?.let { return it }
            return el.contentOrNull?.trim()?.toDoubleOrNull()?.toLong()
        }
        return null
    }

    private fun numberAsInt(obj: JsonObject, key: String): Int? = int(obj, key)

    private fun boolean(obj: JsonObject, key: String): Boolean? {
        val el = obj[key] ?: return null
        if (el is JsonPrimitive) {
            el.booleanOrNull?.let { return it }
            return when (el.contentOrNull?.trim()?.lowercase()) {
                "true", "1", "yes" -> true
                "false", "0", "no" -> false
                else -> null
            }
        }
        return null
    }
}
