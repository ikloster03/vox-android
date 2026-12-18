package ru.vox.assistant.device

/**
 * Case-insensitive app name / package matching with RU/EN aliases and contains/fuzzy fallback.
 */
object AppNameMatcher {

    data class LauncherApp(
        val label: String,
        val packageName: String,
    )

    data class Match(
        val app: LauncherApp,
        val score: Int,
    )

    /** Canonical alias → preferred package names (first wins when present). */
    private val ALIAS_PACKAGES: Map<String, List<String>> = mapOf(
        "telegram" to listOf("org.telegram.messenger", "org.telegram.messenger.web"),
        "телеграм" to listOf("org.telegram.messenger", "org.telegram.messenger.web"),
        "телеграмм" to listOf("org.telegram.messenger", "org.telegram.messenger.web"),
        "тг" to listOf("org.telegram.messenger", "org.telegram.messenger.web"),
        "whatsapp" to listOf("com.whatsapp", "com.whatsapp.w4b"),
        "ватсап" to listOf("com.whatsapp", "com.whatsapp.w4b"),
        "вотсап" to listOf("com.whatsapp", "com.whatsapp.w4b"),
        "вацап" to listOf("com.whatsapp", "com.whatsapp.w4b"),
        "settings" to listOf("com.android.settings"),
        "настройки" to listOf("com.android.settings"),
        "camera" to listOf("com.android.camera", "com.android.camera2", "com.miui.camera"),
        "камера" to listOf("com.android.camera", "com.android.camera2", "com.miui.camera"),
        "yandex" to listOf("ru.yandex.searchplugin", "com.yandex.browser", "ru.yandex.androidkeyboard"),
        "яндекс" to listOf("ru.yandex.searchplugin", "com.yandex.browser", "ru.yandex.androidkeyboard"),
        "chrome" to listOf("com.android.chrome"),
        "хром" to listOf("com.android.chrome"),
        "youtube" to listOf("com.google.android.youtube"),
        "ютуб" to listOf("com.google.android.youtube"),
        "maps" to listOf("com.google.android.apps.maps"),
        "карты" to listOf("com.google.android.apps.maps"),
        "phone" to listOf("com.android.dialer", "com.google.android.dialer"),
        "телефон" to listOf("com.android.dialer", "com.google.android.dialer"),
        "messages" to listOf("com.google.android.apps.messaging", "com.android.mms"),
        "сообщения" to listOf("com.google.android.apps.messaging", "com.android.mms"),
        "gallery" to listOf("com.miui.gallery", "com.google.android.apps.photos"),
        "галерея" to listOf("com.miui.gallery", "com.google.android.apps.photos"),
        "browser" to listOf("com.android.browser", "com.mi.globalbrowser", "com.android.chrome"),
        "браузер" to listOf("com.android.browser", "com.mi.globalbrowser", "com.android.chrome"),
        "vk" to listOf("com.vkontakte.android"),
        "вк" to listOf("com.vkontakte.android"),
        "music" to listOf("com.google.android.apps.youtube.music", "com.miui.player"),
        "музыка" to listOf("com.google.android.apps.youtube.music", "com.miui.player"),
        "notes" to listOf("com.miui.notes", "com.miui.notes.pad", "com.google.android.keep", "com.samsung.android.app.notes"),
        "note" to listOf("com.miui.notes", "com.miui.notes.pad", "com.google.android.keep", "com.samsung.android.app.notes"),
        "заметки" to listOf("com.miui.notes", "com.miui.notes.pad", "com.google.android.keep", "com.samsung.android.app.notes"),
        "заметка" to listOf("com.miui.notes", "com.miui.notes.pad", "com.google.android.keep", "com.samsung.android.app.notes"),
        "блокнот" to listOf("com.miui.notes", "com.miui.notes.pad", "com.google.android.keep", "com.samsung.android.app.notes"),
        "miui notes" to listOf("com.miui.notes", "com.miui.notes.pad"),
        "xiaomi notes" to listOf("com.miui.notes", "com.miui.notes.pad"),
        "google keep" to listOf("com.google.android.keep"),
        "keep" to listOf("com.google.android.keep"),
        "weather" to listOf(
            "com.miui.weather2",
            "com.android.providers.weather",
            "com.google.android.apps.weather",
            "ru.yandex.weatherplugin",
        ),
        "погода" to listOf(
            "com.miui.weather2",
            "com.android.providers.weather",
            "com.google.android.apps.weather",
            "ru.yandex.weatherplugin",
        ),
        "яндекс погода" to listOf("ru.yandex.weatherplugin"),
        "yandex weather" to listOf("ru.yandex.weatherplugin"),
    )

    fun normalize(query: String): String =
        query.trim().lowercase(java.util.Locale.getDefault())
            .replace('ё', 'е')
            .replace(Regex("""\s+"""), " ")

    /**
     * Resolve [query] against installed launcher apps.
     * Prefers exact package, then alias package, then label/package contains match.
     */
    fun resolve(query: String, apps: List<LauncherApp>): LauncherApp? {
        if (query.isBlank() || apps.isEmpty()) return null
        val q = normalize(query)
        val byPackage = apps.associateBy { it.packageName.lowercase(java.util.Locale.US) }

        // Exact package name
        byPackage[q]?.let { return it }

        // Alias → preferred packages
        ALIAS_PACKAGES[q]?.forEach { pkg ->
            byPackage[pkg.lowercase(java.util.Locale.US)]?.let { return it }
        }

        val scored = apps.mapNotNull { app ->
            score(q, app)?.let { Match(app, it) }
        }.sortedByDescending { it.score }

        return scored.firstOrNull()?.app
    }

    /** Exposed for unit tests: does [query] match Telegram-style aliases. */
    fun aliasPackages(query: String): List<String> =
        ALIAS_PACKAGES[normalize(query)].orEmpty()

    private fun score(query: String, app: LauncherApp): Int? {
        val label = normalize(app.label)
        val pkg = app.packageName.lowercase(java.util.Locale.US)
        return when {
            label == query -> 100
            pkg == query -> 95
            label.startsWith(query) -> 80
            pkg.startsWith(query) -> 75
            label.contains(query) -> 60
            pkg.contains(query) -> 55
            query.length >= 3 && levenshtein(label, query) <= 2 -> 40
            else -> null
        }
    }

    private fun levenshtein(a: String, b: String): Int {
        if (a == b) return 0
        if (a.isEmpty()) return b.length
        if (b.isEmpty()) return a.length
        val prev = IntArray(b.length + 1) { it }
        val cur = IntArray(b.length + 1)
        for (i in a.indices) {
            cur[0] = i + 1
            for (j in b.indices) {
                val cost = if (a[i] == b[j]) 0 else 1
                cur[j + 1] = minOf(cur[j] + 1, prev[j + 1] + 1, prev[j] + cost)
            }
            for (j in prev.indices) prev[j] = cur[j]
        }
        return prev[b.length]
    }
}
