package ru.vox.assistant.mcp

import kotlinx.serialization.Serializable

@Serializable
data class McpCachedTool(
    val name: String,
    val description: String = "",
    val inputSchemaJson: String = "{}",
)

@Serializable
data class McpServerMeta(
    val id: String,
    val name: String,
    val url: String,
    val enabled: Boolean = true,
    val authHeaderName: String = "Authorization",
    val cachedTools: List<McpCachedTool> = emptyList(),
    /** connected | error | disabled | unknown */
    val lastStatus: String = McpStatus.UNKNOWN,
    val lastError: String? = null,
    val lastCheckedAt: Long? = null,
)

@Serializable
data class McpServersFile(val servers: List<McpServerMeta> = emptyList())

object McpStatus {
    const val CONNECTED = "connected"
    const val ERROR = "error"
    const val DISABLED = "disabled"
    const val UNKNOWN = "unknown"
}

private const val MCP_PREFIX = "mcp_"

fun mcpSlug(raw: String): String {
    val slug = raw.trim()
        .lowercase()
        .replace(Regex("[^a-z0-9_]+"), "_")
        .replace(Regex("_+"), "_")
        .trim('_')
    return slug.ifEmpty { "server" }
}

/** `mcp_<slug>_<toolName>`; tool name itself is sanitized the same way to stay LLM-safe. */
fun mcpToolNamespace(serverNameOrSlug: String, toolName: String): String {
    val tool = toolName.trim()
        .replace(Regex("[^A-Za-z0-9_\\-]+"), "_")
        .trim('_')
        .ifEmpty { "tool" }
    return "$MCP_PREFIX${mcpSlug(serverNameOrSlug)}_$tool"
}

fun isMcpToolName(name: String): Boolean = name.startsWith(MCP_PREFIX)
