package ru.vox.assistant.data.mediacleanup.profile

import java.util.Locale
import ru.vox.assistant.data.mediacleanup.RecentsDismissPolicy as P
import ru.vox.assistant.data.scenarios.profile.DeviceRomProfile
import ru.vox.assistant.data.scenarios.profile.ScenarioStrategySelector
import ru.vox.assistant.data.scenarios.profile.ScenarioStrategyTier
import ru.vox.assistant.data.scenarios.profile.StrategyDomain
import ru.vox.feature.a11y.RecentsNode
import ru.vox.feature.a11y.RecentsSnapshot

/** OEM-specific Recents card matching. */
interface RecentsOemStrategy {
    val tier: ScenarioStrategyTier

    /**
     * Card of [packageName]. [otherLabels] are labels of other apps that must not
     * be taken for this one.
     */
    fun findCard(
        snapshot: RecentsSnapshot,
        packageName: String,
        appLabel: String?,
        otherLabels: Set<String> = emptySet(),
    ): P.Card?

    fun scrollContainer(snapshot: RecentsSnapshot): RecentsNode? = P.scrollContainer(snapshot)
}

/** Exact label matching; gives up when more than one card matches. */
class GenericRecentsStrategy(override val tier: ScenarioStrategyTier = ScenarioStrategyTier.GENERIC) :
    RecentsOemStrategy {
    override fun findCard(
        snapshot: RecentsSnapshot,
        packageName: String,
        appLabel: String?,
        otherLabels: Set<String>,
    ): P.Card? {
        val pkg = P.norm(packageName)
        val label = P.norm(appLabel)
        val cards = P.findCards(snapshot) { n ->
            P.labels(n).any { l ->
                val h = P.head(l)
                (pkg.isNotEmpty() && (h == pkg || l == pkg)) || (label.isNotEmpty() && (h == label || l == label))
            }
        }
        return cards.singleOrNull()
    }
}

/** HyperOS `com.miui.home` Recents: aliases and partial, case-insensitive matching. */
class HyperOsRecentsStrategy(override val tier: ScenarioStrategyTier) : RecentsOemStrategy {
    override fun findCard(
        snapshot: RecentsSnapshot,
        packageName: String,
        appLabel: String?,
        otherLabels: Set<String>,
    ): P.Card? {
        val pkg = P.norm(packageName)
        val others = otherLabels.map(P::norm).filter { it.isNotEmpty() }.toSet()
        val own = P.norm(appLabel)
        val names = (listOf(own) + HyperOsAppAliases.forPackage(packageName).map(P::norm))
            .filter { it.isNotEmpty() && (it == own || it !in others) }
            .distinct()
        val foreign = others - names.toSet()

        fun usable(n: RecentsNode): List<String> = P.labels(n).filter { l ->
            val h = P.head(l)
            h !in foreign && !h.startsWith("vox")
        }

        val exact = P.findCards(snapshot) { n ->
            usable(n).any { l ->
                val h = P.head(l)
                (pkg.isNotEmpty() && (h == pkg || l == pkg)) || names.any { h == it || l == it }
            }
        }
        if (exact.isNotEmpty()) return exact.first()

        val partial = P.findCards(snapshot) { n ->
            usable(n).any { l ->
                val h = P.head(l)
                names.any { name -> partialMatch(h, name) }
            }
        }
        return partial.singleOrNull()
    }

    private fun partialMatch(head: String, name: String): Boolean {
        if (name.length < 3 || head.length < 3) return false
        return containsWords(head, name) || containsWords(name, head)
    }

    private fun containsWords(hay: String, needle: String): Boolean {
        val i = hay.indexOf(needle)
        if (i < 0) return false
        val before = hay.getOrNull(i - 1)
        val after = hay.getOrNull(i + needle.length)
        return (before == null || !before.isLetterOrDigit()) && (after == null || !after.isLetterOrDigit())
    }
}

/** Launcher labels seen for packages whose Recents card was not found. */
object HyperOsAppAliases {
    fun forPackage(packageName: String): List<String> = when (packageName.lowercase(Locale.ROOT)) {
        "com.android.contacts", "com.google.android.contacts",
        "com.miui.contacts", "com.xiaomi.contacts" -> listOf(
            "Контакты", "Телефон", "Phone", "Contacts", "People",
            "Телефонная книга", "Address Book", "Журнал", "Call history",
            "Вызовы", "Calls", "Dialer",
        )
        "com.android.dialer", "com.google.android.dialer",
        "com.android.server.telecom" -> listOf(
            "Телефон", "Phone", "Контакты", "Contacts", "Вызовы", "Calls", "Dialer",
        )
        "ru.yandex.music" -> listOf("Яндекс Музыка", "Музыка", "Yandex Music", "Music")
        "ru.yandex.yandexmaps" -> listOf("Яндекс Карты", "Карты", "Yandex Maps", "Maps")
        "org.videolan.vlc", "org.videolan.vlc.debug" -> listOf("VLC", "VLC for Android")
        "com.google.android.youtube" -> listOf("YouTube", "Ютуб", "YouTube Music")
        "com.google.android.gm", "com.google.android.apps.gmail" -> listOf(
            "Gmail", "Почта", "Google Почта", "Inbox", "Mail", "Google Mail",
        )
        "com.audible.application", "com.google.android.apps.books" -> listOf(
            "Audible", "Аудиокниги", "Audiobooks", "Play Книги", "Play Books", "Книги", "Books",
        )
        "com.android.deskclock" -> listOf("Часы", "Clock")
        "com.android.mms", "com.google.android.apps.messaging" -> listOf("Сообщения", "Messages", "SMS")
        else -> emptyList()
    }
}

object RecentsStrategyFactory {
    fun create(profile: DeviceRomProfile): RecentsOemStrategy {
        val tier = ScenarioStrategySelector.tierFor(profile, StrategyDomain.RECENTS)
        return if (ScenarioStrategySelector.usesOemHyperOs(tier)) {
            HyperOsRecentsStrategy(tier)
        } else {
            GenericRecentsStrategy(tier)
        }
    }
}
