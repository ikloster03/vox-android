package ru.vox.assistant.data.defaultapps

import android.content.Context
import android.content.SharedPreferences
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import ru.vox.core.agent.DefaultAppPromptEntry

/**
 * Persists Vox-default apps per [DefaultAppCategory].
 * Reactive [selections] omits unset categories; deleted apps are treated as unset when resolved.
 */
class DefaultAppsStore(
    private val kv: DefaultAppsKeyValueStore,
) {
    constructor(context: Context) : this(
        SharedPreferencesDefaultAppsKeyValueStore(
            context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
        ),
    )

    private val lock = ReentrantLock()

    private val _selections =
        MutableStateFlow<Map<DefaultAppCategory, DefaultAppSelection>>(emptyMap())
    val selections: StateFlow<Map<DefaultAppCategory, DefaultAppSelection>> =
        _selections.asStateFlow()

    init {
        lock.withLock { _selections.value = loadAll() }
    }

    fun get(category: DefaultAppCategory): DefaultAppSelection? {
        val stored = selections.value[category]
        if (stored != null) return stored
        return softDefault(category)
    }

    /**
     * Raw persisted map (no soft defaults). Prefer [get] / [resolve] for agent/UI.
     */
    fun stored(category: DefaultAppCategory): DefaultAppSelection? =
        selections.value[category]

    fun set(category: DefaultAppCategory, selection: DefaultAppSelection?) {
        lock.withLock {
            if (selection == null || selection.packageName.isBlank()) {
                kv.putString(pkgKey(category), null)
                kv.putString(labelKey(category), null)
            } else {
                kv.putString(pkgKey(category), selection.packageName.trim())
                kv.putString(
                    labelKey(category),
                    selection.appLabel.trim().ifBlank { selection.packageName.trim() },
                )
            }
            _selections.value = loadAll()
        }
    }

    fun clear(category: DefaultAppCategory) = set(category, null)

    /**
     * Returns stored selection only if [packageName] is still installed.
     * Soft-default Vox Tasks/Notes is always treated as installed.
     * Optionally clears stale entries from storage when [clearStale] is true.
     */
    fun resolve(
        category: DefaultAppCategory,
        installedPackages: Set<String>,
        clearStale: Boolean = false,
    ): DefaultAppSelection? {
        val stored = get(category) ?: return null
        if (VoxBuiltInApps.isVoxPackage(stored.packageName)) return stored
        val installed = installedPackages.any {
            it.equals(stored.packageName, ignoreCase = true)
        }
        if (installed) return stored
        if (clearStale) {
            // Only clear real persisted rows — soft defaults have nothing to remove.
            if (selections.value[category] != null) clear(category)
            return softDefault(category)
        }
        return null
    }

    fun resolvedMap(
        installedPackages: Set<String>,
        clearStale: Boolean = false,
    ): Map<DefaultAppCategory, DefaultAppSelection> {
        val out = linkedMapOf<DefaultAppCategory, DefaultAppSelection>()
        for (category in DefaultAppCategory.entries) {
            resolve(category, installedPackages, clearStale)?.let { out[category] = it }
        }
        return out
    }

    fun promptEntries(
        installedPackages: Set<String>,
        labelFor: (DefaultAppCategory) -> String,
    ): List<DefaultAppPromptEntry> =
        resolvedMap(installedPackages, clearStale = false).map { (category, selection) ->
            DefaultAppPromptEntry(
                categoryId = category.id,
                categoryLabel = labelFor(category),
                packageName = selection.packageName,
                appLabel = selection.appLabel,
            )
        }

    private fun loadAll(): Map<DefaultAppCategory, DefaultAppSelection> {
        val out = linkedMapOf<DefaultAppCategory, DefaultAppSelection>()
        for (category in DefaultAppCategory.entries) {
            val pkg = kv.getString(pkgKey(category))?.trim().orEmpty()
            if (pkg.isEmpty()) continue
            val label = kv.getString(labelKey(category))?.trim().orEmpty().ifBlank { pkg }
            out[category] = DefaultAppSelection(packageName = pkg, appLabel = label)
        }
        return out
    }

    private fun softDefault(category: DefaultAppCategory): DefaultAppSelection? =
        when (category) {
            DefaultAppCategory.TASKS -> VoxBuiltInApps.TASKS_DEFAULT
            DefaultAppCategory.NOTES -> VoxBuiltInApps.NOTES_DEFAULT
            else -> null
        }

    private fun pkgKey(category: DefaultAppCategory): String = "default_app_${category.id}_pkg"
    private fun labelKey(category: DefaultAppCategory): String = "default_app_${category.id}_label"

    companion object {
        const val PREFS_NAME = "vox_default_apps"
    }
}

class SharedPreferencesDefaultAppsKeyValueStore(
    private val prefs: SharedPreferences,
) : DefaultAppsKeyValueStore {
    override fun getString(key: String): String? = prefs.getString(key, null)

    override fun putString(key: String, value: String?) {
        prefs.edit().apply {
            if (value == null) remove(key) else putString(key, value)
        }.apply()
    }
}

/** In-memory backend for unit tests. */
class InMemoryDefaultAppsKeyValueStore(
    private val map: MutableMap<String, String> = mutableMapOf(),
) : DefaultAppsKeyValueStore {
    override fun getString(key: String): String? = map[key]

    override fun putString(key: String, value: String?) {
        if (value == null) map.remove(key) else map[key] = value
    }
}
