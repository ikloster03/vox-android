package ru.vox.assistant.data.defaultapps

/**
 * Categories of apps Vox prefers by default (independent of Android system defaults).
 */
enum class DefaultAppCategory(
    val id: String,
    val labelRu: String,
) {
    MESSENGER("messenger", "Мессенджер"),
    MAIL("mail", "Почта"),
    CALLS_CONTACTS("calls_contacts", "Звонки и контакты"),
    CALENDAR("calendar", "Календарь"),
    TASKS("tasks", "Таск-менеджер"),
    NOTES("notes", "Заметки"),
    MAPS("maps", "Карты и навигация"),
    CLOCKS("clocks", "Время и часы"),
    ;

    companion object {
        fun fromId(id: String): DefaultAppCategory? =
            entries.firstOrNull { it.id == id }
    }
}

data class DefaultAppSelection(
    val packageName: String,
    val appLabel: String,
)

/** Thin key-value backend so unit tests avoid Android SharedPreferences stubs. */
interface DefaultAppsKeyValueStore {
    fun getString(key: String): String?
    fun putString(key: String, value: String?)
}
