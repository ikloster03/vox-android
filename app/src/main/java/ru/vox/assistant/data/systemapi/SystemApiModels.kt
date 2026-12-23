package ru.vox.assistant.data.systemapi

import android.Manifest

/**
 * System APIs the agent can reach directly (ContentProviders / managers) without UI clicks.
 * Ids are stable for SharedPreferences — never rename existing [id] values.
 *
 * [runtimePermissions] lists dangerous permissions that must be granted at runtime;
 * an empty list means the API relies only on normal (install-time) permissions or a
 * separately checked system service.
 */
enum class SystemApiKind(
    val id: String,
    val displayName: String,
    val runtimePermissions: List<String>,
) {
    CONTACTS(
        "contacts",
        "Контакты",
        listOf(Manifest.permission.READ_CONTACTS, Manifest.permission.WRITE_CONTACTS),
    ),
    CALLS(
        "calls",
        "Звонки",
        listOf(Manifest.permission.READ_CALL_LOG, Manifest.permission.CALL_PHONE),
    ),
    SMS(
        "sms",
        "SMS",
        listOf(Manifest.permission.READ_SMS, Manifest.permission.SEND_SMS),
    ),
    CALENDAR(
        "calendar",
        "Календарь",
        listOf(Manifest.permission.READ_CALENDAR, Manifest.permission.WRITE_CALENDAR),
    ),
    MEDIA("media", "Медиа и громкость", emptyList()),
    CLOCKS("clocks", "Часы", emptyList()),
    ACCESSIBILITY("accessibility", "Спец. возможности", emptyList()),
    APP_FUNCTIONS(
        "app_functions",
        "AppFunctions",
        listOf("android.permission.EXECUTE_APP_FUNCTIONS"),
    ),
    ;

    /** True when status depends on runtime permissions rather than normal ones / a service. */
    val needsRuntimePermission: Boolean get() = runtimePermissions.isNotEmpty()

    companion object {
        fun fromId(id: String): SystemApiKind? =
            entries.firstOrNull { it.id == id }
    }
}

enum class SystemApiStatus {
    WORKING,
    NO_PERMISSION,
    DISABLED,
    UNAVAILABLE,
}

interface SystemApiKeyValueStore {
    fun getBoolean(key: String): Boolean?
    fun putBoolean(key: String, value: Boolean)
}
