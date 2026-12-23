package ru.vox.assistant.mcp

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys
import java.util.concurrent.ConcurrentHashMap

/** Per-server MCP auth tokens. Implementations must never log token values. */
interface McpSecrets {
    fun getToken(serverId: String): String?
    fun setToken(serverId: String, token: String)
    fun removeToken(serverId: String)
}

/** Tokens in EncryptedSharedPreferences (Android Keystore), separate from MCP server JSON. */
class McpSecretStore(context: Context) : McpSecrets {

    private val masterKeyAlias = MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC)

    private val prefs: SharedPreferences = EncryptedSharedPreferences.create(
        PREFS_NAME,
        masterKeyAlias,
        context,
        EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
        EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
    )

    override fun getToken(serverId: String): String? =
        prefs.getString(key(serverId), null)?.takeIf { it.isNotEmpty() }

    override fun setToken(serverId: String, token: String) {
        if (token.isBlank()) {
            removeToken(serverId)
            return
        }
        prefs.edit().putString(key(serverId), token).apply()
    }

    override fun removeToken(serverId: String) {
        prefs.edit().remove(key(serverId)).apply()
    }

    companion object {
        const val PREFS_NAME = "vox_mcp_secrets"
        fun key(serverId: String): String = "token_$serverId"
    }
}

class InMemoryMcpSecrets : McpSecrets {
    private val tokens = ConcurrentHashMap<String, String>()

    override fun getToken(serverId: String): String? = tokens[serverId]

    override fun setToken(serverId: String, token: String) {
        if (token.isBlank()) tokens.remove(serverId) else tokens[serverId] = token
    }

    override fun removeToken(serverId: String) {
        tokens.remove(serverId)
    }
}
