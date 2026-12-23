package ru.vox.assistant.appfunctions

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.doubleOrNull
import kotlinx.serialization.json.longOrNull

/**
 * Flattens a JSON object into typed parameter bags that the reflection bridge
 * can copy onto a GenericDocument without depending on API 36 at compile time.
 */
object AppFunctionsJsonParams {
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    data class Bag(
        val strings: Map<String, List<String>> = emptyMap(),
        val longs: Map<String, List<Long>> = emptyMap(),
        val doubles: Map<String, List<Double>> = emptyMap(),
        val booleans: Map<String, List<Boolean>> = emptyMap(),
    )

    fun parse(parametersJson: String?): Bag {
        val raw = parametersJson?.trim().orEmpty()
        if (raw.isEmpty() || raw == "null") return Bag()
        val element = runCatching { json.parseToJsonElement(raw) }.getOrNull()
            ?: return Bag()
        val obj = element as? JsonObject ?: return Bag()
        val strings = linkedMapOf<String, List<String>>()
        val longs = linkedMapOf<String, List<Long>>()
        val doubles = linkedMapOf<String, List<Double>>()
        val booleans = linkedMapOf<String, List<Boolean>>()
        for ((key, value) in obj) {
            if (key.isBlank()) continue
            putValue(key, value, strings, longs, doubles, booleans)
        }
        return Bag(strings, longs, doubles, booleans)
    }

    private fun putValue(
        key: String,
        value: JsonElement,
        strings: MutableMap<String, List<String>>,
        longs: MutableMap<String, List<Long>>,
        doubles: MutableMap<String, List<Double>>,
        booleans: MutableMap<String, List<Boolean>>,
    ) {
        when (value) {
            is JsonNull -> Unit
            is JsonPrimitive -> putPrimitive(key, value, strings, longs, doubles, booleans)
            is JsonArray -> {
                val primitives = value.mapNotNull { it as? JsonPrimitive }
                if (primitives.isEmpty()) {
                    strings[key] = listOf(value.toString())
                    return
                }
                if (primitives.all { it.booleanOrNull != null && !it.isString }) {
                    booleans[key] = primitives.map { it.booleanOrNull == true }
                } else if (primitives.all { it.longOrNull != null && !it.isString }) {
                    longs[key] = primitives.mapNotNull { it.longOrNull }
                } else if (primitives.all { it.doubleOrNull != null && !it.isString }) {
                    doubles[key] = primitives.mapNotNull { it.doubleOrNull }
                } else {
                    strings[key] = primitives.map { it.content }
                }
            }
            is JsonObject -> strings[key] = listOf(value.toString())
        }
    }

    private fun putPrimitive(
        key: String,
        value: JsonPrimitive,
        strings: MutableMap<String, List<String>>,
        longs: MutableMap<String, List<Long>>,
        doubles: MutableMap<String, List<Double>>,
        booleans: MutableMap<String, List<Boolean>>,
    ) {
        if (!value.isString) {
            value.booleanOrNull?.let {
                booleans[key] = listOf(it)
                return
            }
            value.longOrNull?.let {
                longs[key] = listOf(it)
                return
            }
            value.doubleOrNull?.let {
                doubles[key] = listOf(it)
                return
            }
        }
        strings[key] = listOf(value.content)
    }
}
