package ru.vox.assistant.data.systemapi

import android.content.Context
import android.content.SharedPreferences
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Persists per-[SystemApiKind] enable toggles. Every API is enabled until the user turns it off.
 */
class SystemApiPreferences(
    private val kv: SystemApiKeyValueStore,
) {
    constructor(context: Context) : this(
        SharedPreferencesSystemApiKeyValueStore(
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
        ),
    )

    private val lock = ReentrantLock()

    private val _enabled = MutableStateFlow<Map<SystemApiKind, Boolean>>(emptyMap())
    val enabled: StateFlow<Map<SystemApiKind, Boolean>> = _enabled.asStateFlow()

    init {
        lock.withLock { _enabled.value = loadAll() }
    }

    fun isEnabled(kind: SystemApiKind): Boolean =
        enabled.value[kind] ?: DEFAULT_ENABLED

    fun setEnabled(kind: SystemApiKind, enabled: Boolean) {
        lock.withLock {
            kv.putBoolean(enabledKey(kind), enabled)
            _enabled.value = loadAll()
        }
    }

    private fun loadAll(): Map<SystemApiKind, Boolean> {
        val out = linkedMapOf<SystemApiKind, Boolean>()
        for (kind in SystemApiKind.entries) {
            out[kind] = kv.getBoolean(enabledKey(kind)) ?: DEFAULT_ENABLED
        }
        return out
    }

    private fun enabledKey(kind: SystemApiKind): String = "system_api_${kind.id}_enabled"

    companion object {
        const val PREFS_NAME = "vox_system_apis"
        const val DEFAULT_ENABLED = true
    }
}

class SharedPreferencesSystemApiKeyValueStore(
    private val prefs: SharedPreferences,
) : SystemApiKeyValueStore {
    override fun getBoolean(key: String): Boolean? =
        if (prefs.contains(key)) prefs.getBoolean(key, true) else null

    override fun putBoolean(key: String, value: Boolean) {
        prefs.edit().putBoolean(key, value).apply()
    }
}

/** In-memory backend for unit tests. */
class InMemorySystemApiKeyValueStore(
    private val map: MutableMap<String, Boolean> = mutableMapOf(),
) : SystemApiKeyValueStore {
    override fun getBoolean(key: String): Boolean? = map[key]

    override fun putBoolean(key: String, value: Boolean) {
        map[key] = value
    }
}
