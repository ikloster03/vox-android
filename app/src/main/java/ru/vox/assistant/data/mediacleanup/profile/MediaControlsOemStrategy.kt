package ru.vox.assistant.data.mediacleanup.profile

import java.util.Locale
import kotlin.math.abs
import ru.vox.assistant.data.mediacleanup.MediaNotificationControls as C
import ru.vox.assistant.data.mediacleanup.MediaNotificationControls.MediaControls
import ru.vox.assistant.data.scenarios.profile.DeviceRomProfile
import ru.vox.assistant.data.scenarios.profile.ScenarioStrategySelector
import ru.vox.assistant.data.scenarios.profile.ScenarioStrategyTier
import ru.vox.assistant.data.scenarios.profile.StrategyDomain
import ru.vox.feature.a11y.ScreenDistiller.DistilledNode

/** Where and how media transport controls are found outside the app. */
interface MediaControlsOemStrategy {
    val tier: ScenarioStrategyTier

    /** Whether to also search the Control Center when the shade has no match. */
    val searchesControlCenter: Boolean

    fun match(nodes: List<DistilledNode>, packageName: String, evidence: List<String>): MediaControls
}

class GenericMediaControlsStrategy(override val tier: ScenarioStrategyTier = ScenarioStrategyTier.GENERIC) :
    MediaControlsOemStrategy {
    override val searchesControlCenter = false

    override fun match(nodes: List<DistilledNode>, packageName: String, evidence: List<String>): MediaControls =
        C.forPackageVerified(nodes, packageName, evidence)
}

/** HyperOS hosts the media player in the Control Center (`miui.systemui.plugin`). */
class HyperOsMediaControlsStrategy(override val tier: ScenarioStrategyTier) : MediaControlsOemStrategy {
    override val searchesControlCenter = true

    override fun match(nodes: List<DistilledNode>, packageName: String, evidence: List<String>): MediaControls {
        val verified = C.forPackageVerified(nodes, packageName, evidence)
        if (verified.present) return verified
        val wanted = evidence.map(::norm).filter { it.length >= 3 }.distinct()
        if (wanted.isEmpty()) return MediaControls()
        val host = nodes.filter { isHost(it.packageName) }
        val toggles = host.filter { isPause(it) || isPlay(it) }
        if (toggles.isEmpty()) return MediaControls()
        // Prefer the toggle whose nearby cluster shows package evidence. Never pick a
        // lone unattributed player when several media widgets are present.
        data class Hit(val toggle: DistilledNode, val anchor: DistilledNode, val near: List<DistilledNode>)
        val hits = toggles.mapNotNull { toggle ->
            val near = host.filter { abs((it.top ?: 0) - (toggle.top ?: 0)) <= SPAN_PX }
            val anchor = near.firstOrNull { n ->
                n !== toggle && !C.isNext(n) && !C.isPrevious(n) &&
                    own(n).any { l -> wanted.any { w -> matches(l, w) } }
            } ?: return@mapNotNull null
            Hit(toggle, anchor, near)
        }
        val hit = hits.singleOrNull() ?: return MediaControls()
        return MediaControls(
            pause = hit.toggle.takeIf(::isPause),
            play = hit.toggle.takeIf { !isPause(it) && isPlay(it) },
            next = hit.near.firstOrNull(C::isNext),
            previous = hit.near.firstOrNull(C::isPrevious),
            anchor = hit.anchor,
        )
    }

    private fun matches(label: String, wanted: String): Boolean {
        if (label == wanted) return true
        val head = label.substringBefore(',').substringBefore(" · ").trim()
        if (head == wanted) return true
        // Truncated titles in the compact Control Center player (exact heads already matched).
        val cut = label.trimEnd('\u2026', '.').trim()
        return cut.length >= 4 && (wanted.startsWith(cut) || cut.startsWith(wanted))
    }

    private fun isHost(pkg: String?): Boolean {
        val p = pkg?.lowercase(Locale.ROOT).orEmpty()
        return p == "com.android.systemui" || p == "com.miui.systemui" || p.startsWith("miui.systemui")
    }

    private fun isPause(n: DistilledNode): Boolean {
        val l = own(n)
        if (l.any { it in PLAY }) return false
        return l.any { it in PAUSE || it.startsWith("пауза") || it.startsWith("pause") } ||
            (l.isEmpty() && C.isPause(n))
    }

    private fun isPlay(n: DistilledNode): Boolean {
        val l = own(n)
        if (l.any { it in PAUSE }) return false
        return l.any { it in PLAY || it.startsWith("воспроизв") || it.startsWith("play") } ||
            (l.isEmpty() && C.isPlay(n))
    }

    private fun own(n: DistilledNode): List<String> =
        listOf(norm(n.text), norm(n.desc)).filter { it.isNotEmpty() }.distinct()

    private fun norm(raw: String?): String = raw.orEmpty().trim().lowercase(Locale.ROOT).replace('ё', 'е')

    private companion object {
        const val SPAN_PX = 700
        val PAUSE = setOf("пауза", "pause", "приостановить", "поставить на паузу")
        val PLAY = setOf("play", "воспроизвести", "воспроизведение", "продолжить", "играть", "resume")
    }
}

object MediaControlsStrategyFactory {
    fun create(profile: DeviceRomProfile): MediaControlsOemStrategy {
        val tier = ScenarioStrategySelector.tierFor(profile, StrategyDomain.MEDIA_CONTROLS)
        return if (ScenarioStrategySelector.usesOemHyperOs(tier)) {
            HyperOsMediaControlsStrategy(tier)
        } else {
            GenericMediaControlsStrategy(tier)
        }
    }
}
