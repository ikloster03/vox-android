package ru.vox.assistant.data.defaultapps

import androidx.annotation.StringRes
import ru.vox.assistant.R

/**
 * Categories of apps Vox prefers by default (independent of Android system defaults).
 * Ids are stable for SharedPreferences — never rename existing [id] values.
 */
enum class DefaultAppCategory(
    val id: String,
    @StringRes val labelRes: Int,
) {
    MESSENGER("messenger", R.string.default_apps_category_messenger),
    SMS("sms", R.string.default_apps_category_sms),
    MAIL("mail", R.string.default_apps_category_mail),
    CALLS_CONTACTS("calls_contacts", R.string.default_apps_category_calls_contacts),
    BROWSER("browser", R.string.default_apps_category_browser),
    CALENDAR("calendar", R.string.default_apps_category_calendar),
    TASKS("tasks", R.string.default_apps_category_tasks),
    NOTES("notes", R.string.default_apps_category_notes),
    CLOCKS("clocks", R.string.default_apps_category_clocks),
    LOCAL_MUSIC("local_music", R.string.default_apps_category_local_music),
    STREAMING_MUSIC("streaming_music", R.string.default_apps_category_streaming_music),
    LOCAL_VIDEO("local_video", R.string.default_apps_category_local_video),
    STREAMING_VIDEO("streaming_video", R.string.default_apps_category_streaming_video),
    AUDIOBOOKS("audiobooks", R.string.default_apps_category_audiobooks),
    HEALTH("health", R.string.default_apps_category_health),
    BLOOD_GLUCOSE("blood_glucose", R.string.default_apps_category_blood_glucose),
    WEATHER("weather", R.string.default_apps_category_weather),
    MAPS("maps", R.string.default_apps_category_maps),
    ;

    companion object {
        fun fromId(id: String): DefaultAppCategory? =
            entries.firstOrNull { it.id == id }
    }
}

/** UI section headers on the default-apps settings screen. */
enum class DefaultAppCategoryGroup(
    @StringRes val labelRes: Int,
    val categories: List<DefaultAppCategory>,
) {
    COMMUNICATION(
        R.string.default_apps_group_communication,
        listOf(
            DefaultAppCategory.MESSENGER,
            DefaultAppCategory.SMS,
            DefaultAppCategory.MAIL,
            DefaultAppCategory.CALLS_CONTACTS,
            DefaultAppCategory.BROWSER,
        ),
    ),
    PLANNING(
        R.string.default_apps_group_planning,
        listOf(
            DefaultAppCategory.CALENDAR,
            DefaultAppCategory.TASKS,
            DefaultAppCategory.NOTES,
            DefaultAppCategory.CLOCKS,
        ),
    ),
    MEDIA(
        R.string.default_apps_group_media,
        listOf(
            DefaultAppCategory.LOCAL_MUSIC,
            DefaultAppCategory.STREAMING_MUSIC,
            DefaultAppCategory.LOCAL_VIDEO,
            DefaultAppCategory.STREAMING_VIDEO,
            DefaultAppCategory.AUDIOBOOKS,
        ),
    ),
    HEALTH_AND_UTILS(
        R.string.default_apps_group_health_utils,
        listOf(
            DefaultAppCategory.HEALTH,
            DefaultAppCategory.BLOOD_GLUCOSE,
            DefaultAppCategory.WEATHER,
            DefaultAppCategory.MAPS,
        ),
    ),
    ;

    companion object {
        /** Flattened ordered categories as shown in settings (18). */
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
