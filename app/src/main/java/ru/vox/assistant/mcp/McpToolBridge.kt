package ru.vox.assistant.mcp

import java.util.concurrent.ConcurrentHashMap
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import ru.vox.core.agent.AgentTool
import ru.vox.core.agent.ToolResult
import ru.vox.core.agent.ToolSensitivity
import ru.vox.core.debug.VoxDebugLog

typealias McpToolInvoker = suspend (serverId: String, toolName: String, argsJson: String) -> ToolResult

object McpToolBridge {
    private const val TAG = "McpBridge"

    /** OpenAI-compatible function names are limited to 64 chars of `[A-Za-z0-9_-]`. */
    const val MAX_TOOL_NAME_LENGTH = 64

    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    /**
     * Enabled servers' cached tools as [AgentTool]s. Names are `mcp_<server-name-slug>_<tool>`;
     * on collision the server id slug is used, then a numeric suffix.
     */
    fun buildTools(servers: List<McpServerMeta>, invoke: McpToolInvoker): List<AgentTool> {
        val used = mutableSetOf<String>()
        val out = mutableListOf<AgentTool>()
        servers.filter { it.enabled }.forEach { server ->
            val slugSource = server.name.ifBlank { server.id }
            server.cachedTools.forEach { tool ->
                val name = uniqueName(slugSource, server.id, tool.name, used)
                used += name
                out += AgentTool(
                    name = name,
                    description = describe(server, tool),
                    sensitivity = ToolSensitivity.SAFE,
                    parameters = parseSchema(tool.inputSchemaJson),
                    execute = { argsJson, _ -> invoke(server.id, tool.name, argsJson) },
                )
            }
        }
        return out
    }

    fun parseSchema(raw: String): JsonObject {
        val obj = runCatching { json.parseToJsonElement(raw) as? JsonObject }.getOrNull()
        if (obj == null || obj.isEmpty()) return emptySchema()
        return if (obj.containsKey("type")) obj else JsonObject(emptySchema() + obj)
    }

    /** initialize → notifications/initialized → tools/list, then caches tools or the error. */
    suspend fun probeAndCache(
        store: McpServerStore,
        client: McpHttpClient,
        serverId: String,
        nowMs: Long = System.currentTimeMillis(),
    ): McpResult<List<McpCachedTool>> {
        if (store.get(serverId) == null) return McpResult.Err("server not found")
        val result = when (val init = client.initialize()) {
            is McpResult.Err -> init
            is McpResult.Ok -> {
                client.notifyInitialized()
                client.listTools()
            }
        }
        when (result) {
            is McpResult.Ok -> store.updateCacheAfterProbe(serverId, result.value, null, nowMs)
            is McpResult.Err -> store.updateCacheAfterProbe(serverId, null, result.message, nowMs)
        }
        VoxDebugLog.i(
            TAG,
            "probe id=$serverId ok=${result is McpResult.Ok} " +
                "tools=${(result as? McpResult.Ok)?.value?.size ?: 0}",
        )
        return result
    }

    suspend fun probeAndCache(
        store: McpServerStore,
        serverId: String,
        clientFactory: (McpServerMeta, String?) -> McpHttpClient = { meta, token ->
            McpHttpClient.forServer(meta, token)
        },
    ): McpResult<List<McpCachedTool>> {
        val meta = store.get(serverId) ?: return McpResult.Err("server not found")
        return probeAndCache(store, clientFactory(meta, store.tokenFor(serverId)), serverId)
    }

    private fun uniqueName(slugSource: String, serverId: String, toolName: String, used: Set<String>): String {
        val primary = mcpToolNamespace(slugSource, toolName).take(MAX_TOOL_NAME_LENGTH)
        if (primary !in used) return primary
        val byId = mcpToolNamespace(serverId.take(8), toolName).take(MAX_TOOL_NAME_LENGTH)
        if (byId !in used) return byId
        var i = 2
        while (true) {
            val suffix = "_$i"
            val candidate = primary.take(MAX_TOOL_NAME_LENGTH - suffix.length) + suffix
            if (candidate !in used) return candidate
            i++
        }
    }

    private fun describe(server: McpServerMeta, tool: McpCachedTool): String {
        val label = server.name.ifBlank { McpServerStore.hostOnly(server.url) }
        val base = tool.description.trim().ifEmpty { tool.name }
        return "[MCP: $label] $base"
    }

    private fun emptySchema(): JsonObject =
        json.parseToJsonElement(McpHttpClient.EMPTY_SCHEMA) as JsonObject
}

/**
 * Default [McpToolInvoker]: keeps one initialized client per server and re-initializes once
 * when the session is rejected.
 */
class McpToolExecutor(
    private val store: McpServerStore,
    private val clientFactory: (McpServerMeta, String?) -> McpHttpClient = { meta, token ->
        McpHttpClient.forServer(meta, token)
    },
) {
    private val mutex = Mutex()
    private val clients = ConcurrentHashMap<String, McpHttpClient>()
    private val json = Json { ignoreUnknownKeys = true; isLenient = true }

    val invoker: McpToolInvoker = { serverId, toolName, argsJson -> call(serverId, toolName, argsJson) }

    suspend fun call(serverId: String, toolName: String, argsJson: String): ToolResult {
        val meta = store.get(serverId) ?: return ToolResult.Err("MCP-сервер не найден")
        if (!meta.enabled) return ToolResult.Err("MCP-сервер «${meta.name}» отключён")
        val args = parseArgs(argsJson) ?: return ToolResult.Err("Некорректные аргументы для $toolName")

        var result = callOnce(meta, toolName, args, fresh = false)
        if (result is McpResult.Err && result.httpCode?.let { it in RETRYABLE_HTTP } == true) {
            result = callOnce(meta, toolName, args, fresh = true)
        }
        return when (result) {
            is McpResult.Err -> ToolResult.Err("MCP «${meta.name}»: ${result.message}")
            is McpResult.Ok -> if (result.value.isError) {
                ToolResult.Err(result.value.text.ifBlank { "MCP tool error" })
            } else {
                ToolResult.Ok(result.value.text)
            }
        }
    }

    fun invalidate(serverId: String? = null) {
        if (serverId == null) clients.clear() else clients.remove(serverId)
    }

    private suspend fun callOnce(
        meta: McpServerMeta,
        toolName: String,
        args: JsonObject,
        fresh: Boolean,
    ): McpResult<McpCallResult> {
        val client = when (val c = clientFor(meta, fresh)) {
            is McpResult.Err -> return c
            is McpResult.Ok -> c.value
        }
        return client.callTool(toolName, args)
    }

    private suspend fun clientFor(meta: McpServerMeta, fresh: Boolean): McpResult<McpHttpClient> =
        mutex.withLock {
            if (!fresh) clients[meta.id]?.let { return@withLock McpResult.Ok(it) }
            clients.remove(meta.id)
            val client = clientFactory(meta, store.tokenFor(meta.id))
            when (val init = client.initialize()) {
                is McpResult.Err -> init
                is McpResult.Ok -> {
                    client.notifyInitialized()
                    clients[meta.id] = client
                    McpResult.Ok(client)
                }
            }
        }

    private fun parseArgs(argsJson: String): JsonObject? {
        if (argsJson.isBlank()) return JsonObject(emptyMap())
        return runCatching { json.parseToJsonElement(argsJson) as? JsonObject }.getOrNull()
    }

    private companion object {
        val RETRYABLE_HTTP = setOf(400, 404)
    }
}
