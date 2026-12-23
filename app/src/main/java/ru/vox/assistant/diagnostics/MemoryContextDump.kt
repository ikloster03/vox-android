package ru.vox.assistant.diagnostics

import ru.vox.core.debug.SecretRedactor

/**
 * Formats a shareable dump of Vox memory + LLM chat context for Diagnostics.
 * Must never include API keys or other secrets.
 */
object MemoryContextDump {

    data class FactRow(
        val source: String,
        val category: String,
        val text: String,
    )

    data class RecipeRow(
        val title: String,
        val intentKey: String,
        val packageName: String,
        val stepCount: Int,
        val successCount: Int,
        val failCount: Int,
        val enabled: Boolean,
    )

    data class DefaultAppRow(
        val categoryId: String,
        val categoryLabel: String,
        val packageName: String,
        val appLabel: String,
    )

    data class SystemApiRow(
        val id: String,
        val label: String,
        val enabled: Boolean,
        val status: String,
    )

    data class McpServerRow(
        val name: String,
        val host: String,
        val status: String,
        val toolCount: Int,
    )

    data class AppFunctionsDump(
        val status: String,
        val sdkInt: Int,
        val managerAvailable: Boolean,
        val permissionGranted: Boolean,
        val packages: List<String> = emptyList(),
    )

    data class ChatTurnRow(
        val role: String,
        val text: String,
    )

    data class Snapshot(
        val facts: List<FactRow> = emptyList(),
        val recipes: List<RecipeRow> = emptyList(),
        val defaultApps: List<DefaultAppRow> = emptyList(),
        val systemApis: List<SystemApiRow> = emptyList(),
        val mcpServers: List<McpServerRow> = emptyList(),
        val appFunctions: AppFunctionsDump? = null,
        val chatTurnCount: Int = 0,
        val llmContextWindow: Int = 20,
        val recentTurns: List<ChatTurnRow> = emptyList(),
    )

    fun format(snapshot: Snapshot, recentLimit: Int = DEFAULT_RECENT_TURNS): String = buildString {
        appendLine("=== Vox memory & context dump ===")
        appendLine("(no API keys)")
        appendLine()

        appendLine("--- Memory facts (${snapshot.facts.size}) ---")
        if (snapshot.facts.isEmpty()) {
            appendLine("(none)")
        } else {
            snapshot.facts.forEachIndexed { index, fact ->
                appendLine(
                    "${index + 1}. [${fact.source}/${fact.category}] ${safeText(fact.text)}",
                )
            }
        }
        appendLine()

        appendLine("--- Action recipes (${snapshot.recipes.size}) ---")
        if (snapshot.recipes.isEmpty()) {
            appendLine("(none)")
        } else {
            snapshot.recipes.forEachIndexed { index, recipe ->
                val trigger = recipe.intentKey.ifBlank { recipe.title }.ifBlank { "(no trigger)" }
                val enabled = if (recipe.enabled) "enabled" else "disabled"
                appendLine(
                    "${index + 1}. trigger=$trigger pkg=${recipe.packageName.ifBlank { "-" }} " +
                        "steps=${recipe.stepCount} ok=${recipe.successCount} " +
                        "fail=${recipe.failCount} $enabled",
                )
                if (recipe.title.isNotBlank() && recipe.title != trigger) {
                    appendLine("   title=${safeText(recipe.title)}")
                }
            }
        }
        appendLine()

        appendLine("--- Default apps (${snapshot.defaultApps.size}) ---")
        if (snapshot.defaultApps.isEmpty()) {
            appendLine("(none configured)")
        } else {
            snapshot.defaultApps.forEach { app ->
                val label = app.appLabel.ifBlank { app.packageName }
                appendLine(
                    "- ${app.categoryLabel} (${app.categoryId}): " +
                        "$label [${app.packageName}]",
                )
            }
        }
        appendLine()

        appendLine("--- System APIs (${snapshot.systemApis.size}) ---")
        if (snapshot.systemApis.isEmpty()) {
            appendLine("(none)")
        } else {
            snapshot.systemApis.forEach { api ->
                val toggle = if (api.enabled) "on" else "off"
                appendLine("- ${api.label} (${api.id}): $toggle / ${api.status}")
            }
        }
        appendLine()

        appendLine("--- MCP servers (${snapshot.mcpServers.size}) ---")
        if (snapshot.mcpServers.isEmpty()) {
            appendLine("(none)")
        } else {
            snapshot.mcpServers.forEach { server ->
                appendLine(
                    "- ${safeText(server.name)} host=${server.host} " +
                        "status=${server.status} tools=${server.toolCount}",
                )
            }
        }
        appendLine()

        appendLine("--- AppFunctions ---")
        val appFn = snapshot.appFunctions
        if (appFn == null) {
            appendLine("(none)")
        } else {
            appendLine(
                "status=${appFn.status} sdk=${appFn.sdkInt} " +
                    "manager=${if (appFn.managerAvailable) "yes" else "no"} " +
                    "permission=${if (appFn.permissionGranted) "yes" else "no"} " +
                    "apps=${appFn.packages.size}",
            )
            if (appFn.packages.isEmpty()) {
                appendLine("(no AppFunctionService packages)")
            } else {
                appFn.packages.forEach { pkg ->
                    appendLine("- $pkg")
                }
            }
        }
        appendLine()

        appendLine("--- Chat context ---")
        appendLine("Stored turns: ${snapshot.chatTurnCount}")
        appendLine("LLM context window: ${snapshot.llmContextWindow}")
        val recent = snapshot.recentTurns.takeLast(recentLimit.coerceAtLeast(0))
        appendLine("Recent turns (last ${recent.size}):")
        if (recent.isEmpty()) {
            appendLine("(none)")
        } else {
            recent.forEachIndexed { index, turn ->
                val body = safeText(turn.text).replace('\n', ' ').take(MAX_TURN_CHARS)
                appendLine("${index + 1}. ${turn.role}: $body")
            }
        }
    }

    const val DEFAULT_RECENT_TURNS = 10
    private const val MAX_TURN_CHARS = 240

    private fun safeText(text: String): String = SecretRedactor.redact(text)
}
