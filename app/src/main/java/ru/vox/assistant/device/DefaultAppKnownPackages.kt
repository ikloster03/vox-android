package ru.vox.assistant.device

import ru.vox.assistant.data.defaultapps.DefaultAppCategory

/**
 * Preferred / known package names per Vox default-app category (priority order).
 */
object DefaultAppKnownPackages {

    fun recommended(category: DefaultAppCategory): List<String> = when (category) {
        DefaultAppCategory.MESSENGER -> listOf(
            "org.telegram.messenger",
            "org.telegram.messenger.web",
            "org.thunderdog.challegram",
            "com.whatsapp",
            "com.whatsapp.w4b",
            "com.viber.voip",
            "com.vkontakte.android",
            "com.google.android.apps.messaging",
            "com.android.mms",
            "com.samsung.android.messaging",
        )
        DefaultAppCategory.MAIL -> listOf(
            "com.google.android.gm",
            "ru.yandex.mail",
            "com.microsoft.office.outlook",
            "ru.mail.mailapp",
            "com.samsung.android.email.provider",
            "com.android.email",
        )
        DefaultAppCategory.CALLS_CONTACTS -> listOf(
            "com.google.android.dialer",
            "com.android.dialer",
            "com.samsung.android.dialer",
            "com.android.contacts",
            "com.google.android.contacts",
            "com.miui.contacts",
            "com.android.phone",
        )
        DefaultAppCategory.CALENDAR -> listOf(
            "com.google.android.calendar",
            "com.android.calendar",
            "com.xiaomi.calendar",
            "com.samsung.android.calendar",
        )
        DefaultAppCategory.TASKS -> listOf(
            "com.todoist",
            "com.singularityapp",
            "com.ticktick.task",
            "com.google.android.apps.tasks",
            "com.microsoft.todos",
            "org.anydo",
        )
        DefaultAppCategory.NOTES -> listOf(
            "com.evernote",
            "com.miui.notes",
            "com.miui.notes.pad",
            "com.google.android.keep",
            "md.obsidian",
            "notion.id",
            "com.samsung.android.app.notes",
            "com.simplemobiletools.notes.pro",
        )
        DefaultAppCategory.MAPS -> listOf(
            "ru.yandex.yandexmaps",
            "ru.yandex.yandexnavi",
            "com.google.android.apps.maps",
            "ru.dublgis.dgismobile",
            "com.waze",
        )
        DefaultAppCategory.CLOCKS -> listOf(
            "com.google.android.deskclock",
            "com.android.deskclock",
            "com.sec.android.app.clockpackage",
            "com.android.deskclock.go",
            "com.huawei.deskclock",
            "com.coloros.alarmclock",
            "com.oneplus.deskclock",
            "com.samsung.android.app.clockpack",
            "com.miui.clock",
        )
    }

    fun isTelegramPackage(packageName: String): Boolean {
        val pkg = packageName.lowercase()
        return pkg == "org.telegram.messenger" ||
            pkg == "org.telegram.messenger.web" ||
            pkg == "org.thunderdog.challegram"
    }
}
