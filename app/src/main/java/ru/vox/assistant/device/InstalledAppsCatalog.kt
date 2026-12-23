package ru.vox.assistant.device

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.AlarmClock
import android.provider.CalendarContract
import java.util.Locale
import ru.vox.assistant.data.defaultapps.DefaultAppCategory

data class CatalogApp(
    val label: String,
    val packageName: String,
)

/**
 * Discovers launchable installed apps and ranks category-suitable ones.
 * Listing is injected for unit tests; production uses [PackageManager] via [fromContext].
 */
class InstalledAppsCatalog(
    private val listLauncherApps: () -> List<CatalogApp>,
    private val intentHandlerPackages: (DefaultAppCategory) -> Set<String> = { emptySet() },
) {

    fun allLaunchableSorted(): List<CatalogApp> =
        listLauncherApps()
            .distinctBy { it.packageName.lowercase(Locale.US) }
            .sortedBy { it.label.lowercase(Locale.getDefault()) }

    fun installedPackageNames(): Set<String> =
        allLaunchableSorted().map { it.packageName.lowercase(Locale.US) }.toSet()

    /**
     * Recommended installed apps for [category]: known packages first (priority order),
     * then intent handlers, then soft label/package keyword heuristics.
     */
    fun recommendedFor(category: DefaultAppCategory): List<CatalogApp> {
        val byPkg = allLaunchableSorted().associateBy { it.packageName.lowercase(Locale.US) }
            .toMutableMap()
        // Built-in Vox Tasks/Notes always selectable even if launcher query is incomplete.
        if (category == DefaultAppCategory.TASKS || category == DefaultAppCategory.NOTES) {
            val voxKey = "ru.vox.assistant"
            if (voxKey !in byPkg) {
                byPkg[voxKey] = CatalogApp(label = "Vox", packageName = "ru.vox.assistant")
            }
        }
        val seen = linkedSetOf<String>()
        val out = mutableListOf<CatalogApp>()

        for (pkg in DefaultAppKnownPackages.recommended(category)) {
            val key = pkg.lowercase(Locale.US)
            val app = byPkg[key] ?: continue
            if (seen.add(key)) out += app
        }
        for (pkg in intentHandlerPackages(category)) {
            val key = pkg.lowercase(Locale.US)
            val app = byPkg[key] ?: continue
            if (seen.add(key)) out += app
        }
        for (app in allLaunchableSorted()) {
            val key = app.packageName.lowercase(Locale.US)
            if (key in seen) continue
            if (DefaultAppKnownPackages.matchesHeuristic(category, app.label, app.packageName)) {
                if (seen.add(key)) out += app
            }
        }
        return out
    }

    fun search(query: String, apps: List<CatalogApp> = allLaunchableSorted()): List<CatalogApp> {
        val q = query.trim().lowercase(Locale.getDefault())
        if (q.isEmpty()) return apps
        return apps.filter {
            it.label.lowercase(Locale.getDefault()).contains(q) ||
                it.packageName.lowercase(Locale.US).contains(q)
        }
    }

    companion object {
        fun fromContext(context: Context): InstalledAppsCatalog {
            val appContext = context.applicationContext
            val pm = appContext.packageManager
            return InstalledAppsCatalog(
                listLauncherApps = {
                    AppLauncher.listLauncherApps(pm).map {
                        CatalogApp(label = it.label, packageName = it.packageName)
                    }
                },
                intentHandlerPackages = { category ->
                    queryIntentPackages(pm, category)
                },
            )
        }

        private fun queryIntentPackages(
            pm: PackageManager,
            category: DefaultAppCategory,
        ): Set<String> {
            val intents = when (category) {
                DefaultAppCategory.MAIL -> listOf(
                    Intent(Intent.ACTION_SENDTO).apply { data = Uri.parse("mailto:") },
                    Intent(Intent.ACTION_SEND).apply { type = "message/rfc822" },
                )
                DefaultAppCategory.CALLS_CONTACTS -> listOf(
                    Intent(Intent.ACTION_DIAL).apply { data = Uri.parse("tel:") },
                    Intent(Intent.ACTION_CALL).apply { data = Uri.parse("tel:") },
                )
                DefaultAppCategory.MESSENGER -> listOf(
                    Intent(Intent.ACTION_SENDTO).apply { data = Uri.parse("smsto:") },
                    Intent(Intent.ACTION_SEND).apply { type = "text/plain" },
                )
                DefaultAppCategory.SMS -> listOf(
                    Intent(Intent.ACTION_SENDTO).apply { data = Uri.parse("sms:") },
                    Intent(Intent.ACTION_SENDTO).apply { data = Uri.parse("smsto:") },
                )
                DefaultAppCategory.BROWSER -> listOf(
                    Intent(Intent.ACTION_VIEW, Uri.parse("https://example.com")).apply {
                        addCategory(Intent.CATEGORY_BROWSABLE)
                    },
                )
                DefaultAppCategory.CALENDAR -> listOf(
                    Intent(Intent.ACTION_INSERT).apply { data = CalendarContract.Events.CONTENT_URI },
                    Intent(Intent.ACTION_VIEW).apply { data = CalendarContract.CONTENT_URI },
                )
                DefaultAppCategory.NOTES -> listOf(
                    Intent(Intent.ACTION_SEND).apply { type = "text/plain" },
                )
                DefaultAppCategory.MAPS -> listOf(
                    Intent(Intent.ACTION_VIEW).apply { data = Uri.parse("geo:0,0?q=test") },
                    Intent(Intent.ACTION_VIEW).apply {
                        data = Uri.parse("google.navigation:q=test")
                    },
                )
                DefaultAppCategory.CLOCKS -> listOf(
                    Intent(AlarmClock.ACTION_SET_ALARM),
                    Intent(AlarmClock.ACTION_SET_TIMER),
                    Intent(AlarmClock.ACTION_SHOW_ALARMS),
                )
                DefaultAppCategory.LOCAL_MUSIC -> listOf(
                    Intent(Intent.ACTION_VIEW).apply { type = "audio/*" },
                )
                DefaultAppCategory.LOCAL_VIDEO -> listOf(
                    Intent(Intent.ACTION_VIEW).apply { type = "video/*" },
                )
                DefaultAppCategory.TASKS,
                DefaultAppCategory.STREAMING_MUSIC,
                DefaultAppCategory.STREAMING_VIDEO,
                DefaultAppCategory.AUDIOBOOKS,
                DefaultAppCategory.HEALTH,
                DefaultAppCategory.BLOOD_GLUCOSE,
                DefaultAppCategory.WEATHER,
                -> emptyList()
            }
            val out = linkedSetOf<String>()
            val matchAll = category == DefaultAppCategory.BROWSER
            for (intent in intents) {
                out += resolvePackages(pm, intent, matchAll = matchAll)
            }
            return out
        }

        private fun resolvePackages(
            pm: PackageManager,
            intent: Intent,
            matchAll: Boolean = false,
        ): Set<String> {
            val flags = if (matchAll) PackageManager.MATCH_ALL.toLong() else 0L
            val resolved = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(flags))
            } else {
                @Suppress("DEPRECATION")
                pm.queryIntentActivities(intent, flags.toInt())
            }
            return resolved.mapNotNull { it.activityInfo?.packageName }.toSet()
        }
    }
}
