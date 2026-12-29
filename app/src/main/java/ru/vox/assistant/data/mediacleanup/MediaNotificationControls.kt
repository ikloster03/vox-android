package ru.vox.assistant.data.mediacleanup

import ru.vox.feature.a11y.ScreenDistiller.DistilledNode

/**
 * Pure a11y matchers for media-style notification shade / lock-screen widgets.
 * Never used for TTS — only for click targeting and verification.
 */
object MediaNotificationControls {

    data class MediaControls(
        val pause: DistilledNode? = null,
        val play: DistilledNode? = null,
        val next: DistilledNode? = null,
        val previous: DistilledNode? = null,
        /** Any node that belongs to the media notification row for [packageName]. */
        val anchor: DistilledNode? = null,
    ) {
        val present: Boolean get() = pause != null || play != null || next != null || previous != null
    }

    fun forPackage(nodes: List<DistilledNode>, packageName: String): MediaControls {
        val pkg = packageName.lowercase()
        val scoped = nodes.filter { n ->
            n.packageName?.equals(pkg, ignoreCase = true) == true ||
                labels(n).any { it.contains(pkg) }
        }.ifEmpty {
            // Some OEMs put SystemUI package on the row; match by media action labels nearby.
            nodes
        }
        val pause = scoped.firstOrNull { isPause(it) }
        val play = scoped.firstOrNull { isPlay(it) }
        val next = scoped.firstOrNull { isNext(it) }
        val previous = scoped.firstOrNull { isPrevious(it) }
        val anchor = scoped.firstOrNull {
            it.packageName?.equals(pkg, ignoreCase = true) == true
        } ?: pause ?: play ?: next
        val belongs = anchor != null && (
            anchor.packageName?.equals(pkg, ignoreCase = true) == true ||
                pause != null || play != null
            )
        return if (!belongs && scoped === nodes) {
            // Without package match, only accept when a single clear media cluster exists
            // and the caller already filtered by session evidence.
            MediaControls(pause = pause, play = play, next = next, previous = previous, anchor = anchor)
        } else {
            MediaControls(pause = pause, play = play, next = next, previous = previous, anchor = anchor)
        }
    }

    /** Strict package match used when we must not confuse another player's widget. */
    fun forPackageStrict(nodes: List<DistilledNode>, packageName: String): MediaControls {
        val pkg = packageName.lowercase()
        val scoped = nodes.filter { it.packageName?.equals(pkg, ignoreCase = true) == true }
        if (scoped.isEmpty()) return MediaControls()
        return MediaControls(
            pause = scoped.firstOrNull { isPause(it) },
            play = scoped.firstOrNull { isPlay(it) },
            next = scoped.firstOrNull { isNext(it) },
            previous = scoped.firstOrNull { isPrevious(it) },
            anchor = scoped.firstOrNull(),
        )
    }

    /**
     * Strict match, or a SystemUI-hosted media widget that shows this package's
     * exact session title or app label next to the only media toggle in the shade.
     */
    fun forPackageVerified(
        nodes: List<DistilledNode>,
        packageName: String,
        evidence: List<String>,
    ): MediaControls {
        val strict = forPackageStrict(nodes, packageName)
        if (strict.present) return strict
        val wanted = evidence.map { it.trim().lowercase() }.filter { it.length >= 2 }.toSet()
        if (wanted.isEmpty()) return MediaControls()
        val system = nodes.filter { it.packageName.equals("com.android.systemui", ignoreCase = true) }
        val toggles = nodes.filter { isPause(it) || isPlay(it) }
        val toggle = toggles.singleOrNull() ?: return MediaControls()
        if (toggle !in system) return MediaControls()
        val anchor = system.firstOrNull { n ->
            n !== toggle && !isNext(n) && !isPrevious(n) &&
                listOfNotNull(n.text, n.desc).any { it.trim().lowercase() in wanted } &&
                kotlin.math.abs((n.top ?: 0) - (toggle.top ?: 0)) <= WIDGET_SPAN_PX
        } ?: return MediaControls()
        val near = system.filter { kotlin.math.abs((it.top ?: 0) - (toggle.top ?: 0)) <= WIDGET_SPAN_PX }
        return MediaControls(
            pause = toggle.takeIf(::isPause),
            play = toggle.takeIf { !isPause(it) && isPlay(it) },
            next = near.firstOrNull(::isNext),
            previous = near.firstOrNull(::isPrevious),
            anchor = anchor,
        )
    }

    private const val WIDGET_SPAN_PX = 700

    fun isPause(node: DistilledNode): Boolean {
        val labels = labels(node)
        // Prefer visible labels over stale view ids after a toggle.
        if (labels.any { it in PLAY_WORDS } && labels.none { it in PAUSE_WORDS }) return false
        val id = viewId(node)
        return labels.any { it in PAUSE_WORDS || it.contains("pause") || it.contains("пауза") } ||
            id == "pause" || id.endsWith("/pause") || id.endsWith("_pause") ||
            id.contains("pause_button") || id.contains("action_pause") || id.contains("media_pause")
    }

    fun isPlay(node: DistilledNode): Boolean {
        val labels = labels(node)
        if (labels.any { it in PAUSE_WORDS } && labels.none { it in PLAY_WORDS }) return false
        val id = viewId(node)
        return labels.any { it in PLAY_WORDS || it == "play" || it.contains("воспроизвести") } ||
            id == "play" || id.endsWith("/play") || id.endsWith("_play") ||
            id.contains("play_button") || id.contains("action_play") || id.contains("media_play")
    }

    fun isNext(node: DistilledNode): Boolean {
        val labels = labels(node)
        val id = viewId(node)
        return labels.any { it in NEXT_WORDS } ||
            id.contains("next") || id.contains("skip_next") || id.contains("media_next")
    }

    fun isPrevious(node: DistilledNode): Boolean {
        val labels = labels(node)
        val id = viewId(node)
        return labels.any { it in PREV_WORDS } ||
            id.contains("previous") || id.contains("skip_prev") || id.contains("media_prev")
    }

    fun isCloseControl(node: DistilledNode): Boolean {
        val labels = labels(node)
        val id = viewId(node)
        return labels.any { it in CLOSE_WORDS } ||
            labels.any { it == "×" || it == "✕" || it == "x" } ||
            id.contains("close") || id.contains("dismiss") || id.contains("cancel")
    }

    fun youtubeMiniplayerClose(nodes: List<DistilledNode>): DistilledNode? =
        nodes.firstOrNull { n ->
            isCloseControl(n) && labels(n).any {
                it.contains("миниплее") || it.contains("miniplayer") ||
                    it.contains("mini player") || it.contains("закрыть") || it.contains("close")
            } || (isCloseControl(n) && (n.viewId?.contains("modern_miniplayer_close") == true ||
                n.viewId?.contains("miniplayer_close") == true))
        }

    fun vlcPlayerClose(nodes: List<DistilledNode>): DistilledNode? =
        nodes.firstOrNull { n ->
            isCloseControl(n) ||
                labels(n).any { it.contains("stop") || it.contains("стоп") } ||
                n.viewId?.contains("close") == true
        }

    private fun labels(node: DistilledNode): List<String> =
        listOfNotNull(node.text, node.desc, node.row)
            .map { it.trim().lowercase() }
            .filter { it.isNotEmpty() }

    private fun viewId(node: DistilledNode): String =
        node.viewId?.substringAfterLast('/')?.lowercase().orEmpty()

    private val PAUSE_WORDS = setOf(
        "пауза", "pause", "приостановить", "остановить", "stop", "стоп",
    )
    private val PLAY_WORDS = setOf(
        "play", "воспроизвести", "воспроизведение", "играть", "слушать", "resume", "продолжить",
    )
    private val NEXT_WORDS = setOf(
        "next", "следующий", "следующее", "далее", "skip", "вперёд", "forward",
    )
    private val PREV_WORDS = setOf(
        "previous", "предыдущий", "предыдущее", "назад", "previous track",
    )
    private val CLOSE_WORDS = setOf(
        "закрыть", "close", "dismiss", "свернуть", "hide", "убрать",
    )
}
