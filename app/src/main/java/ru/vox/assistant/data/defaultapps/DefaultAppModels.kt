package ru.vox.assistant.data.defaultapps

/**
 * Categories of apps Vox prefers by default (independent of Android system defaults).
 * Ids are stable for SharedPreferences — never rename existing [id] values.
 */
enum class DefaultAppCategory(
    val id: String,
    val labelRu: String,
) {
    MESSENGER("messenger", "Мессенджер"),
    SMS("sms", "SMS"),
    MAIL("mail", "Почта"),
    CALLS_CONTACTS("calls_contacts", "Звонки и контакты"),
    CALENDAR("calendar", "Календарь"),
    TASKS("tasks", "Таск-менеджер"),
    NOTES("notes", "Заметки"),
    CLOCKS("clocks", "Время и часы"),
    LOCAL_MUSIC("local_music", "Музыка на устройстве"),
    STREAMING_MUSIC("streaming_music", "Музыка онлайн"),
    LOCAL_VIDEO("local_video", "Видео на устройстве"),
    STREAMING_VIDEO("streaming_video", "Видео онлайн"),
    AUDIOBOOKS("audiobooks", "Аудиокниги"),
    HEALTH("health", "Здоровье и фитнес"),
    BLOOD_GLUCOSE("blood_glucose", "Сахар в крови"),
    WEATHER("weather", "Погода"),
    MAPS("maps", "Карты и навигация"),
    ;

    companion object {
        fun fromId(id: String): DefaultAppCategory? =
            entries.firstOrNull { it.id == id }
    }
}

/** UI section headers on the default-apps settings screen. */
enum class DefaultAppCategoryGroup(
    val labelRu: String,
    val categories: List<DefaultAppCategory>,
) {
    COMMUNICATION(
        "Связь",
        listOf(
            DefaultAppCategory.MESSENGER,
            DefaultAppCategory.SMS,
            DefaultAppCategory.MAIL,
            DefaultAppCategory.CALLS_CONTACTS,
        ),
    ),
    PLANNING(
        "Планирование и работа",
        listOf(
            DefaultAppCategory.CALENDAR,
            DefaultAppCategory.TASKS,
            DefaultAppCategory.NOTES,
            DefaultAppCategory.CLOCKS,
        ),
    ),
    MEDIA(
        "Медиа",
        listOf(
            DefaultAppCategory.LOCAL_MUSIC,
            DefaultAppCategory.STREAMING_MUSIC,
            DefaultAppCategory.LOCAL_VIDEO,
            DefaultAppCategory.STREAMING_VIDEO,
            DefaultAppCategory.AUDIOBOOKS,
        ),
    ),
    HEALTH_AND_UTILS(
        "Здоровье и полезное",
        listOf(
            DefaultAppCategory.HEALTH,
            DefaultAppCategory.BLOOD_GLUCOSE,
            DefaultAppCategory.WEATHER,
            DefaultAppCategory.MAPS,
        ),
    ),
    ;

    companion object {
        /** Flattened ordered categories as shown in settings (17). */
        val orderedCategories: List<DefaultAppCategory> =
            entries.flatMap { it.categories }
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
