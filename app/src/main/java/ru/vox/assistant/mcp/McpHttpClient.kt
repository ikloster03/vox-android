package ru.vox.assistant.mcp

import java.io.IOException
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicLong
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonNull
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.booleanOrNull
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.longOrNull
import kotlinx.serialization.json.put
import kotlinx.serialization.json.putJsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import ru.vox.core.debug.VoxDebugLog

sealed class McpResult<out T> {
    data class Ok<T>(val value: T) : McpResult<T>()
    data class Err(val message: String, val httpCode: Int? = null) : McpResult<Nothing>()
}

data class McpServerInfo(
    val protocolVersion: String,
    val serverName: String?,
    val serverVersion: String?,
)

data class McpCallResult(
    val text: String,
    val isError: Boolean,
)

/**
 * Minimal MCP client over Streamable HTTP (JSON-RPC 2.0 via POST; response as JSON or SSE).
 * Never throws for transport/protocol errors — they come back as [McpResult.Err].
 * Token values are never logged. A bare token sent via `Authorization` gets a `Bearer ` prefix;
 * a token containing a space (e.g. `Basic …`) is sent verbatim.
 */
class McpHttpClient(
    private val url: String,
    private val authHeaderName: String? = null,
    private val token: String? = null,
    private val http: OkHttpClient = defaultHttpClient(),
) {
    private val nextId = AtomicLong(1)

    @Volatile
    var sessionId: String? = null
        private set

    suspend fun initialize(): McpResult<McpServerInfo> {
        val params = buildJsonObject {
            put("protocolVersion", PROTOCOL_VERSION)
            putJsonObject("capabilities") {}
            putJsonObject("clientInfo") {
                put("name", CLIENT_NAME)
                put("version", CLIENT_VERSION)
            }
        }
        return when (val r = request("initialize", params)) {
            is McpResult.Err -> r
            is McpResult.Ok -> {
                val obj = r.value as? JsonObject ?: return McpResult.Err("initialize: result is not an object")
                val info = obj["serverInfo"] as? JsonObject
                McpResult.Ok(
                    McpServerInfo(
                        protocolVersion = obj.string("protocolVersion") ?: PROTOCOL_VERSION,
                        serverName = info?.string("name"),
                        serverVersion = info?.string("version"),
                    ),
                )
            }
        }
    }

    suspend fun notifyInitialized(): McpResult<Unit> {
        val body = buildJsonObject {
            put("jsonrpc", "2.0")
            put("method", "notifications/initialized")
        }
        return withContext(Dispatchers.IO) {
            post(body) { code, _, _ ->
                if (code in 200..299) McpResult.Ok(Unit) else httpError(code)
            }
        }
    }

    suspend fun listTools(): McpResult<List<McpCachedTool>> {
        val tools = mutableListOf<McpCachedTool>()
        var cursor: String? = null
        repeat(MAX_TOOL_PAGES) {
            val params = cursor?.let { c -> buildJsonObject { put("cursor", c) } }
            when (val r = request("tools/list", params)) {
                is McpResult.Err -> return r
                is McpResult.Ok -> {
                    val obj = r.value as? JsonObject ?: return McpResult.Err("tools/list: result is not an object")
                    val arr = obj["tools"] as? JsonArray ?: return McpResult.Err("tools/list: missing tools array")
                    arr.forEach { el ->
                        val t = el as? JsonObject ?: return@forEach
                        val name = t.string("name")?.takeIf { it.isNotBlank() } ?: return@forEach
                        tools += McpCachedTool(
                            name = name,
                            description = t.string("description").orEmpty(),
                            inputSchemaJson = (t["inputSchema"] as? JsonObject)?.toString() ?: EMPTY_SCHEMA,
                        )
                    }
                    cursor = obj.string("nextCursor")?.takeIf { it.isNotBlank() }
                    if (cursor == null) return McpResult.Ok(tools)
                }
            }
        }
        return McpResult.Ok(tools)
    }

    suspend fun callTool(name: String, arguments: JsonObject): McpResult<McpCallResult> {
        val params = buildJsonObject {
            put("name", name)
            put("arguments", arguments)
        }
        return when (val r = request("tools/call", params)) {
            is McpResult.Err -> r
            is McpResult.Ok -> {
                val obj = r.value as? JsonObject ?: return McpResult.Err("tools/call: result is not an object")
                McpResult.Ok(
                    McpCallResult(
                        text = renderContent(obj),
                        isError = (obj["isError"] as? JsonPrimitive)?.booleanOrNull == true,
                    ),
                )
            }
        }
    }

    private suspend fun request(method: String, params: JsonObject?): McpResult<JsonElement> {
        val id = nextId.getAndIncrement()
        val body = buildJsonObject {
            put("jsonrpc", "2.0")
            put("id", id)
            put("method", method)
            if (params != null) put("params", params)
        }
        return withContext(Dispatchers.IO) {
            post(body) { code, contentType, text ->
                if (code !in 200..299) return@post httpError(code)
                val messages = if (isSse(contentType, text)) parseSse(text) else listOfNotNull(parseJson(text))
                pickResponse(messages, id, method)
            }
        }
    }

    private fun <T> post(
        body: JsonObject,
        handle: (code: Int, contentType: String?, text: String) -> McpResult<T>,
    ): McpResult<T> {
        val builder = Request.Builder()
            .url(url)
            .header("Accept", "application/json, text/event-stream")
            .post(body.toString().toRequestBody(JSON_MEDIA))
        sessionId?.let { builder.header(SESSION_HEADER, it) }
        val headerName = authHeaderName?.trim().orEmpty()
        if (headerName.isNotEmpty() && !token.isNullOrBlank()) {
            val value = if (headerName.equals("Authorization", ignoreCase = true) &&
                !token.contains(' ')
            ) {
                "Bearer $token"
            } else {
                token
            }
            builder.header(headerName, value)
        }
        val request = runCatching { builder.build() }.getOrElse {
            return McpResult.Err("invalid url")
        }
        return try {
            http.newCall(request).execute().use { resp ->
                resp.header(SESSION_HEADER)?.takeIf { it.isNotBlank() }?.let { sessionId = it }
                handle(resp.code, resp.header("Content-Type"), resp.body?.string().orEmpty())
            }
        } catch (e: IOException) {
            VoxDebugLog.w(TAG, "transport error: ${e.javaClass.simpleName}")
            McpResult.Err("network error: ${e.message ?: e.javaClass.simpleName}")
        }
    }

    private fun pickResponse(messages: List<JsonElement>, id: Long, method: String): McpResult<JsonElement> {
        val responses = messages.filterIsInstance<JsonObject>().filter {
            it.containsKey("result") || it.containsKey("error")
        }
        val matching = responses.filter { (it["id"] as? JsonPrimitive)?.longOrNull == id }
            .ifEmpty { responses }
        val ok = matching.lastOrNull { it.containsKey("result") }
        if (ok != null) return McpResult.Ok(ok["result"] ?: JsonNull)
        val err = matching.lastOrNull()?.get("error") as? JsonObject
            ?: return McpResult.Err("$method: no JSON-RPC response")
        val code = (err["code"] as? JsonPrimitive)?.longOrNull
        val message = err.string("message") ?: "unknown error"
        return McpResult.Err("$method: JSON-RPC error${code?.let { " $it" }.orEmpty()}: $message")
    }

    private fun parseJson(text: String): JsonElement? =
        runCatching { json.parseToJsonElement(text.trim()) }.getOrNull()

    /** Collects `data:` lines per SSE event; each event payload is one JSON-RPC message. */
    private fun parseSse(text: String): List<JsonElement> {
        val out = mutableListOf<JsonElement>()
        val data = StringBuilder()
        fun flush() {
            if (data.isNotEmpty()) {
                parseJson(data.toString())?.let { el ->
                    if (el is JsonArray) out.addAll(el) else out.add(el)
                }
                data.clear()
            }
        }
        text.lineSequence().forEach { raw ->
            val line = raw.trimEnd('\r')
            when {
                line.isEmpty() -> flush()
                line.startsWith("data:") -> {
                    if (data.isNotEmpty()) data.append('\n')
                    data.append(line.removePrefix("data:").removePrefix(" "))
                }
            }
        }
        flush()
        return out
    }

    private fun renderContent(result: JsonObject): String {
        val content = result["content"] as? JsonArray
        val parts = content.orEmpty().mapNotNull { el ->
            val item = el as? JsonObject ?: return@mapNotNull null
            when (item.string("type")) {
                "text" -> item.string("text")
                "image" -> item.string("mimeType")?.let { "[image $it]" } ?: "[image]"
                "audio" -> "[audio]"
                "resource" -> (item["resource"] as? JsonObject)?.let { it.string("text") ?: it.string("uri") }
                "resource_link" -> item.string("uri")
                else -> null
            }
        }
        if (parts.isNotEmpty()) return parts.joinToString("\n")
        return result["structuredContent"]?.toString().orEmpty()
    }

    private fun httpError(code: Int): McpResult.Err {
        val reason = when (code) {
            401 -> "unauthorized (check token)"
            403 -> "forbidden"
            404 -> "not found"
            else -> "request failed"
        }
        if (code == 404) sessionId = null
        return McpResult.Err("HTTP $code: $reason", httpCode = code)
    }

    companion object {
        private const val TAG = "McpHttp"
        const val PROTOCOL_VERSION = "2024-11-05"
        const val CLIENT_NAME = "vox-android"
        const val CLIENT_VERSION = "1.0"
        const val SESSION_HEADER = "Mcp-Session-Id"
        const val EMPTY_SCHEMA = """{"type":"object","properties":{}}"""
        private const val MAX_TOOL_PAGES = 20
        private val JSON_MEDIA = "application/json".toMediaType()
        private val json = Json { ignoreUnknownKeys = true; isLenient = true }

        fun defaultHttpClient(): OkHttpClient = OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(15, TimeUnit.SECONDS)
            .writeTimeout(15, TimeUnit.SECONDS)
            .build()

        fun forServer(meta: McpServerMeta, token: String?, http: OkHttpClient = defaultHttpClient()) =
            McpHttpClient(meta.url, meta.authHeaderName, token, http)

        private fun isSse(contentType: String?, body: String): Boolean {
            if (contentType?.contains("text/event-stream", ignoreCase = true) == true) return true
            val head = body.trimStart()
            return head.startsWith("data:") || head.startsWith("event:") || head.startsWith("id:")
        }

        private fun JsonObject.string(key: String): String? =
            (this[key] as? JsonPrimitive)?.takeIf { it !is JsonNull }?.contentOrNull
    }
}
