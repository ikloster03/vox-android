package ru.vox.assistant.device

import java.util.Locale
import ru.vox.assistant.data.defaultapps.DefaultAppCategory

/**
 * Preferred / known package names per Vox default-app category (priority order),
 * plus soft label/package keyword heuristics for «Подходящие».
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
        DefaultAppCategory.SMS -> listOf(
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
        DefaultAppCategory.BROWSER -> listOf(
            "com.android.chrome",
            "com.chrome.beta",
            "com.chrome.dev",
            "com.chrome.canary",
            "com.vivaldi.browser",
            "com.vivaldi.browser.snapshot",
            "com.yandex.browser",
            "com.yandex.browser.lite",
            "com.yandex.browser.beta",
            "org.mozilla.firefox",
            "org.mozilla.fenix",
            "org.mozilla.focus",
            "com.opera.browser",
            "com.opera.mini.native",
            "com.opera.gx",
            "com.microsoft.emmx",
            "com.brave.browser",
            "com.sec.android.app.sbrowser",
            "com.mi.globalbrowser",
            "com.android.browser",
            "com.duckduckgo.mobile.android",
        )
        DefaultAppCategory.CALENDAR -> listOf(
            "com.google.android.calendar",
            "com.android.calendar",
            "com.xiaomi.calendar",
            "com.samsung.android.calendar",
        )
        DefaultAppCategory.TASKS -> listOf(
            "ru.vox.assistant",
            "com.todoist",
            "com.singularityapp",
            "com.ticktick.task",
            "com.google.android.apps.tasks",
            "com.microsoft.todos",
            "org.anydo",
        )
        DefaultAppCategory.NOTES -> listOf(
            "ru.vox.assistant",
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
        DefaultAppCategory.LOCAL_MUSIC -> listOf(
            "org.videolan.vlc",
            "com.maxmpz.audioplayer",
            "com.miui.player",
            "com.aimp.player",
            "com.foobar2000.foobar2000",
            "com.google.android.music",
        )
        DefaultAppCategory.STREAMING_MUSIC -> listOf(
            "com.spotify.music",
            "ru.yandex.music",
            "com.google.android.apps.youtube.music",
            "com.vkontakte.android",
            "com.apple.android.music",
            "ru.mts.music.android",
            "com.zvuk.app",
        )
        DefaultAppCategory.LOCAL_VIDEO -> listOf(
            "org.videolan.vlc",
            "com.mxtech.videoplayer.ad",
            "com.mxtech.videoplayer.pro",
            "com.miui.videoplayer",
            "com.miui.gallery",
            "com.google.android.apps.photos",
        )
        DefaultAppCategory.STREAMING_VIDEO -> listOf(
            "com.google.android.youtube",
            "ru.rutube.app",
            "com.vk.vkvideo",
            "ru.kinopoisk",
            "tv.twitch.android.app",
            "com.vanced.android.youtube",
            "app.revanced.android.youtube",
        )
        DefaultAppCategory.AUDIOBOOKS -> listOf(
            "de.ph1b.audiobook",
            "today.author.app",
            "ru.bookmate",
            "ru.yandex.books",
            "ru.litres.android",
            "ak.alizandro.smartaudiobookplayer",
            "com.audible.application",
        )
        DefaultAppCategory.HEALTH -> listOf(
            "com.xiaomi.wearable",
            "com.google.android.apps.healthdata",
            "com.google.android.apps.fitness",
            "com.huami.watch.hmwatchmanager",
            "com.xiaomi.hm.health",
            "com.sec.android.app.shealth",
            "com.fitbit.FitbitMobile",
        )
        DefaultAppCategory.BLOOD_GLUCOSE -> listOf(
            "com.ottai.cgm",
            "com.ottai.seas",
            "com.satellit.online",
            "com.ascensia.contour.ru",
            "com.eveningoutpost.dexdrip",
            "com.freestylelibre.app.ru",
            "com.dexcom.g7",
            "com.dexcom.g6",
            "com.mySugr.android.companion",
        )
        DefaultAppCategory.WEATHER -> listOf(
            "ru.yandex.weatherplugin",
            "com.miui.weather2",
            "com.google.android.apps.weather",
            "com.gismeteo.client",
            "com.accuweather.android",
        )
    }

    /**
     * Soft keywords matched against app label or package (lowercase).
     * Empty for categories that rely on known packages / intents only.
     */
    fun heuristicKeywords(category: DefaultAppCategory): List<String> = when (category) {
        DefaultAppCategory.BLOOD_GLUCOSE -> listOf(
            "ottai",
            "сахар",
            "глюкоз",
            "glucose",
            "cgm",
            "сателлит",
            "satellit",
            "contour",
            "libre",
            "dexcom",
            "mysugr",
            "xdrip",
        )
        DefaultAppCategory.WEATHER -> listOf(
            "погод",
            "weather",
            "gismeteo",
            "accuweather",
        )
        DefaultAppCategory.HEALTH -> listOf(
            "fitness",
            "health",
            "здоров",
            "фитнес",
            "zepp",
            "shealth",
            "wearable",
            "fitbit",
        )
        DefaultAppCategory.AUDIOBOOKS -> listOf(
            "audiobook",
            "аудиокниг",
            "bookmate",
            "litres",
            "audible",
            "author.today",
            "author today",
            "yandex.books",
            "яндекс книг",
        )
        DefaultAppCategory.LOCAL_MUSIC -> listOf(
            "vlc",
            "poweramp",
            "foobar",
            "aimp",
        )
        DefaultAppCategory.STREAMING_MUSIC -> listOf(
            "spotify",
            "yandex.music",
            "яндекс.музык",
            "youtube.music",
            "apple.music",
            "zvuk",
        )
        DefaultAppCategory.LOCAL_VIDEO -> listOf(
            "vlc",
            "mxplayer",
            "mx player",
            "videoplayer",
        )
        DefaultAppCategory.STREAMING_VIDEO -> listOf(
            "youtube",
            "rutube",
            "kinopoisk",
            "кинопоиск",
            "twitch",
            "vkvideo",
            "vk video",
        )
        DefaultAppCategory.SMS -> listOf(
            "messaging",
            "messages",
            "сообщен",
            "sms",
            "mms",
        )
        DefaultAppCategory.BROWSER -> listOf(
            "chrome",
            "vivaldi",
            "yandex.browser",
            "яндекс.браузер",
            "яндекс браузер",
            "firefox",
            "fenix",
            "opera",
            "edge",
            "brave",
            "sbrowser",
            "samsung internet",
            "duckduckgo",
            "browser",
            "браузер",
        )
        else -> emptyList()
    }

    fun matchesHeuristic(
        category: DefaultAppCategory,
        label: String,
        packageName: String,
    ): Boolean {
        val keywords = heuristicKeywords(category)
        if (keywords.isEmpty()) return false
        val haystack = buildString {
            append(label.lowercase(Locale.getDefault()))
            append(' ')
            append(packageName.lowercase(Locale.US))
        }
        return keywords.any { keyword -> haystack.contains(keyword) }
    }

    fun isTelegramPackage(packageName: String): Boolean {
        val pkg = packageName.lowercase(Locale.US)
        return pkg == "org.telegram.messenger" ||
            pkg == "org.telegram.messenger.web" ||
            pkg == "org.thunderdog.challegram"
    }
}
