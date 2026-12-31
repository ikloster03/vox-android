package ru.vox.assistant.mcp

import android.content.Context
import java.io.File
import java.net.URI
import java.util.UUID
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.serialization.json.Json
import ru.vox.core.data.storage.StorageDispatchers
import ru.vox.core.data.storage.StorageLoadState
import ru.vox.core.debug.VoxDebugLog

data class McpDiagnosticRow(
    val name: String,
    val host: String,
    val status: String,
    val toolCount: Int,
)

/**
 * MCP server registry: metadata + cached tools in `mcp_servers.json`,
 * tokens only in [McpSecrets]. Thread-safe.
 */
class McpServerStore(
    private val file: File,
    private val secrets: McpSecrets,
    private val storageDispatchers: StorageDispatchers = StorageDispatchers(),
) {
    constructor(
        context: Context,
        storageDispatchers: StorageDispatchers = StorageDispatchers(),
    ) : this(
        File(context.filesDir, FILE_NAME),
        McpSecretStore(context),
        storageDispatchers,
    )

    private val lock = ReentrantLock()
    private val json = Json {
        ignoreUnknownKeys = true
        prettyPrint = true
        encodeDefaults = true
    }

    private val _loadState = MutableStateFlow<StorageLoadState>(StorageLoadState.Loading)
    val loadState: StateFlow<StorageLoadState> = _loadState.asStateFlow()

    private val _servers = MutableStateFlow<List<McpServerMeta>>(emptyList())
    val servers: StateFlow<List<McpServerMeta>> = _servers.asStateFlow()

    suspend fun load() {
        _loadState.value = StorageLoadState.Loading
        try {
            storageDispatchers.onIo {
                lock.withLock { _servers.value = loadFromDisk() }
            }
            _loadState.value = StorageLoadState.Ready
        } catch (t: Throwable) {
            _loadState.value = StorageLoadState.Failed(t.javaClass.simpleName, recoverable = true)
        }
    }

    private fun ensureBootstrappedLocked() {
        if (_loadState.value is StorageLoadState.Ready) return
        try {
            _servers.value = loadFromDisk()
            _loadState.value = StorageLoadState.Ready
        } catch (t: Throwable) {
            _loadState.value = StorageLoadState.Failed(t.javaClass.simpleName, recoverable = true)
        }
    }

    private suspend fun <T> onDiskAsync(block: () -> T): T = storageDispatchers.onIo {
        lock.withLock {
            ensureBootstrappedLocked()
            block()
        }
    }

    fun list(): List<McpServerMeta> = _servers.value

    fun get(serverId: String): McpServerMeta? = _servers.value.firstOrNull { it.id == serverId }

    fun enabledServers(): List<McpServerMeta> = _servers.value.filter { it.enabled }

    fun tokenFor(serverId: String): String? = secrets.getToken(serverId)

    fun hasToken(serverId: String): Boolean = !secrets.getToken(serverId).isNullOrEmpty()

    /**
     * Inserts or replaces by id. [token]: null keeps the stored token, blank removes it.
     */
    suspend fun upsert(meta: McpServerMeta, token: String? = null): McpServerMeta {
        val normalized = meta.copy(
            id = meta.id.ifBlank { newId() },
            name = meta.name.trim(),
            url = meta.url.trim(),
            authHeaderName = meta.authHeaderName.trim().ifEmpty { DEFAULT_AUTH_HEADER },
        )
        onDiskAsync {
            val current = _servers.value
            val index = current.indexOfFirst { it.id == normalized.id }
            val next = if (index >= 0) {
                current.toMutableList().also { it[index] = normalized }
            } else {
                current + normalized
            }
            commitLocked(next)
            if (token != null) {
                if (token.isBlank()) {
                    secrets.removeToken(
                        normalized.id,
                    )
                } else {
                    secrets.setToken(normalized.id, token)
                }
            }
        }
        VoxDebugLog.i(TAG, "upsert id=${normalized.id} host=${hostOnly(normalized.url)}")
        return normalized
    }

    suspend fun delete(serverId: String): Boolean {
        val removed = onDiskAsync {
            val current = _servers.value
            val next = current.filterNot { it.id == serverId }
            secrets.removeToken(serverId)
            if (next.size == current.size) return@onDiskAsync false
            commitLocked(next)
            true
        }
        if (removed) VoxDebugLog.i(TAG, "delete id=$serverId")
        return removed
    }

    suspend fun setEnabled(serverId: String, enabled: Boolean): McpServerMeta? = update(serverId) {
        it.copy(
            enabled = enabled,
            lastStatus = if (enabled) McpStatus.UNKNOWN else McpStatus.DISABLED,
            lastError = if (enabled) it.lastError else null,
        )
    }

    /** [tools] replaces the cache on success; on [error] the previous cache is kept. */
    suspend fun updateCacheAfterProbe(
        serverId: String,
        tools: List<McpCachedTool>?,
        error: String? = null,
        nowMs: Long = System.currentTimeMillis(),
    ): McpServerMeta? = update(serverId) {
        if (error == null && tools != null) {
            it.copy(
                cachedTools = tools,
                lastStatus = McpStatus.CONNECTED,
                lastError = null,
                lastCheckedAt = nowMs,
            )
        } else {
            it.copy(
                lastStatus = McpStatus.ERROR,
                lastError = error ?: "unknown error",
                lastCheckedAt = nowMs,
            )
        }
    }

    /** Safe for diagnostics export: no tokens, no URL path/userinfo/query/fragment. */
    fun diagnosticRows(): List<McpDiagnosticRow> = _servers.value.map {
        McpDiagnosticRow(
            name = it.name,
            host = hostOnly(it.url),
            status = it.lastStatus,
            toolCount = it.cachedTools.size,
        )
    }

    private suspend fun update(
        serverId: String,
        transform: (McpServerMeta) -> McpServerMeta,
    ): McpServerMeta? = onDiskAsync {
        val current = _servers.value
        val index = current.indexOfFirst { it.id == serverId }
        if (index < 0) return@onDiskAsync null
        val updated = transform(current[index])
        commitLocked(current.toMutableList().also { it[index] = updated })
        updated
    }

    private fun commitLocked(next: List<McpServerMeta>) {
        _servers.value = next
        persist(next)
    }

    private fun loadFromDisk(): List<McpServerMeta> {
        if (!file.exists()) return emptyList()
        return runCatching {
            json.decodeFromString(McpServersFile.serializer(), file.readText()).servers
        }.getOrElse {
            VoxDebugLog.w(TAG, "failed to load mcp servers: ${it.message}")
            emptyList()
        }
    }

    private fun persist(servers: List<McpServerMeta>) {
        runCatching {
            file.parentFile?.mkdirs()
            file.writeText(
                json.encodeToString(McpServersFile.serializer(), McpServersFile(servers)),
            )
        }.onFailure {
            VoxDebugLog.e(TAG, "failed to persist mcp servers: ${it.message}")
        }
    }

    companion object {
        private const val TAG = "McpStore"
        const val FILE_NAME = "mcp_servers.json"
        const val DEFAULT_AUTH_HEADER = "Authorization"

        fun newId(): String = UUID.randomUUID().toString()

        /** `scheme://host[:port]` only; unparseable input yields `invalid-url`. */
        fun hostOnly(url: String): String {
            val uri = runCatching { URI(url.trim()) }.getOrNull() ?: return INVALID_URL
            val host = uri.host ?: return INVALID_URL
            val scheme = uri.scheme?.lowercase() ?: "https"
            val port = if (uri.port >= 0) ":${uri.port}" else ""
            return "$scheme://$host$port"
        }

        private const val INVALID_URL = "invalid-url"
    }
}
