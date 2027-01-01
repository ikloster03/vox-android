package ru.vox.assistant.ui.assistant

import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import ru.vox.assistant.data.ChatMemoryStore
import ru.vox.core.agent.SensitiveCallPrep

private fun field(arguments: String, key: String): String? {
    val fields = try {
        Json.parseToJsonElement(arguments) as? JsonObject
    } catch (_: kotlinx.serialization.SerializationException) {
        null
    }
    return (fields?.get(key) as? JsonPrimitive)?.content?.trim()?.takeIf { it.isNotEmpty() }
}

internal suspend fun prepareCollectionDeletion(
    arguments: String,
    label: String,
    resolve: suspend (String) -> Pair<Long, String>?,
): SensitiveCallPrep {
    val name = field(arguments, "name") ?: return SensitiveCallPrep.Fail("Не указано имя.")
    val (id, title) = resolve(name) ?: return SensitiveCallPrep.Fail("Не найден $label «$name».")
    val bound = buildJsonObject {
        put("action", "delete")
        put("id", id)
        put("name", title)
    }
    return SensitiveCallPrep.Ready(bound.toString(), "Удалить $label «$title» (#$id)")
}

internal fun prepareFactDeletion(arguments: String, memory: ChatMemoryStore): SensitiveCallPrep {
    val query = field(arguments, "query") ?: field(arguments, "text")
        ?: return SensitiveCallPrep.Fail("Не указан факт.")
    val facts = memory.facts.value
    val fact = facts.singleOrNull { it.id == query }
        ?: facts.singleOrNull { it.text.contains(query, ignoreCase = true) }
        ?: return SensitiveCallPrep.Clarify("Какой именно факт забыть?")
    val bound = buildJsonObject { put("query", "${fact.updatedAt}:${fact.id}") }
    return SensitiveCallPrep.Ready(bound.toString(), "Забыть факт «${fact.text}»")
}

internal suspend fun deleteBoundFact(memory: ChatMemoryStore, query: String): Boolean {
    val version = query.substringBefore(':').toLongOrNull() ?: return false
    return memory.deleteFactById(query.substringAfter(':'), version)
}
