package ru.vox.assistant.data.mediacleanup

import ru.vox.feature.a11y.RecentsNode
import ru.vox.feature.a11y.RecentsSnapshot
import ru.vox.feature.a11y.ScreenDistiller.DistilledNode

/** Mutable fake for MediaCleanupRunner and notification-control scenario tests. */
class FakeMediaCleanupDevice(
    var packageName: String = "com.example.player",
) : MediaCleanupDevice {

    var sessionAccess = true
    var musicActive = false
    var foreground: String? = null
    var locked = false
    var shadeOpen = false
    var quickSettingsOpen = false
    var controlCenter: List<DistilledNode> = emptyList()
    /** Packages omitted from Recents until the container is scrolled. */
    val nextPage = linkedSetOf<String>()
    val recentsOffScreen = linkedSetOf<String>()
    var recentsScrolls = 0
    var trackedWindows = setOf<String>()
    val sessions = mutableListOf<MediaSessionInfo>()
    val windows = mutableListOf<MediaWindowInfo>()
    var appNodes: List<DistilledNode> = emptyList()
    var shade: List<DistilledNode> = emptyList()
    val pausedSessions = mutableListOf<String>()
    val playedSessions = mutableListOf<String>()
    val clicks = mutableListOf<String>()
    var a11yPauses = 0
    var backs = 0
    var homes = 0
    var recentsOpens = 0
    var kills = 0
    var ownPackage = "ru.vox.assistant"
    var recentsOpen = false
    /** Packages still shown as Recents cards. */
    val recentsPackages = linkedSetOf(packageName)
    var recentsDismiss = HyperOsRecentsFixtures.Dismiss.SWIPE_ONLY
    var recentsStuck = false
    var recentsUnavailable = false
    var killRemovesCard = false
    var processRunning: Boolean? = null
    val recentsActions = mutableListOf<String>()
    var settleCount = 0
    /**
     * After this many [settle] calls, inject package-bound pause nodes / session
     * to simulate playback that starts late after a failed scenario.
     */
    var lateOwnPlaybackAfterSettles: Int = -1
    var lateOwnNodes: List<DistilledNode> = emptyList()
    var lateOwnSession: MediaSessionInfo? = null
    var foreignNodes: List<DistilledNode> = emptyList()

    override fun hasMediaSessionAccess(): Boolean = sessionAccess

    override fun snapshot(): MediaCleanupSnapshot =
        MediaCleanupSnapshot(
            sessionKeys = sessions.map { it.id.key }.toSet(),
            musicActive = musicActive,
        )

    override fun sessionsFor(packageName: String): List<MediaSessionInfo> =
        sessions.filter { it.id.packageName.equals(packageName, ignoreCase = true) }

    override fun isMusicActive(): Boolean = musicActive

    override fun pauseSession(session: MediaSessionInfo): Boolean {
        pausedSessions += session.id.key
        val idx = sessions.indexOfFirst { it.id.key == session.id.key }
        if (idx >= 0) {
            sessions[idx] = sessions[idx].copy(playing = false)
            musicActive = sessions.any { it.playing }
            markShadePaused()
            return true
        }
        return false
    }

    override fun playSession(session: MediaSessionInfo): Boolean {
        playedSessions += session.id.key
        val idx = sessions.indexOfFirst { it.id.key == session.id.key }
        if (idx >= 0) {
            sessions[idx] = sessions[idx].copy(playing = true)
            musicActive = true
            return true
        }
        return false
    }

    override fun nextSession(session: MediaSessionInfo): Boolean = true

    fun markShadePaused() {
        if (shade.isEmpty()) return
        shade = shade.map { n ->
            if (MediaNotificationControls.isPause(n) ||
                (n.viewId?.contains("pause", ignoreCase = true) == true)
            ) {
                n.copy(
                    desc = "Play",
                    text = "Play",
                    viewId = n.viewId?.replace("pause", "play", ignoreCase = true),
                )
            } else {
                n
            }
        }
    }

    override fun pauseViaA11y(packageName: String): Boolean {
        a11yPauses++
        val pause = appNodes.firstOrNull { MediaNotificationControls.isPause(it) }
        if (pause != null) {
            appNodes = appNodes.map {
                if (it == pause) it.copy(desc = "Play", text = "Play", viewId = "btn_play") else it
            }
            musicActive = false
            sessions.replaceAll {
                if (it.id.packageName.equals(packageName, ignoreCase = true)) {
                    it.copy(playing = false)
                } else {
                    it
                }
            }
            return true
        }
        return false
    }

    override fun packageWindows(packageName: String): List<MediaWindowInfo> =
        windows.filter { it.packageName.equals(packageName, ignoreCase = true) }

    override fun windowNodes(packageName: String): List<DistilledNode> {
        maybeInjectLatePlayback()
        val pool = appNodes + foreignNodes
        return pool.filter {
            it.packageName == null || it.packageName.equals(packageName, ignoreCase = true)
        }
    }

    override fun clickNode(node: DistilledNode, packageName: String): Boolean {
        clicks += labels(node)
        if (MediaNotificationControls.isPause(node)) {
            musicActive = false
            sessions.replaceAll {
                if (it.id.packageName.equals(packageName, ignoreCase = true) ||
                    node.packageName.equals(packageName, ignoreCase = true)
                ) {
                    it.copy(playing = false)
                } else {
                    it
                }
            }
            // Toggle shade pause → play button
            shade = shade.map { n ->
                when {
                    MediaNotificationControls.isPause(n) -> n.copy(desc = "Play", text = "Play")
                    else -> n
                }
            }
        }
        if (MediaNotificationControls.isPlay(node)) {
            musicActive = true
            sessions.replaceAll {
                if (it.id.packageName.equals(packageName, ignoreCase = true) ||
                    node.packageName.equals(packageName, ignoreCase = true)
                ) {
                    it.copy(playing = true)
                } else {
                    it
                }
            }
            shade = shade.map { n ->
                when {
                    MediaNotificationControls.isPlay(n) -> n.copy(desc = "Pause", text = "Pause")
                    else -> n
                }
            }
        }
        if (MediaNotificationControls.isCloseControl(node)) {
            windows.removeAll { it.packageName.equals(packageName, ignoreCase = true) }
        }
        return true
    }

    override fun dismissCloseControls(packageName: String): Boolean {
        val close = windowNodes(packageName).firstOrNull { MediaNotificationControls.isCloseControl(it) }
            ?: return false
        return clickNode(close, packageName)
    }

    override fun back(): Boolean {
        backs++
        if (quickSettingsOpen) {
            quickSettingsOpen = false
            return true
        }
        if (shadeOpen) {
            shadeOpen = false
            return true
        }
        if (foreground.equals(packageName, ignoreCase = true)) {
            foreground = "com.android.launcher"
        }
        return true
    }

    override fun home(): Boolean {
        homes++
        recentsOpen = false
        foreground = "com.android.launcher"
        return true
    }

    override fun openRecents(): Boolean {
        recentsOpens++
        if (recentsUnavailable) return false
        recentsOpen = true
        foreground = "com.miui.home"
        return true
    }

    override fun recentsSnapshot(): RecentsSnapshot =
        if (recentsOpen) {
            val visible = recentsPackages.filterNot { it in recentsOffScreen }
            HyperOsRecentsFixtures.snapshot(visible, recentsDismiss)
        } else {
            HyperOsRecentsFixtures.homeScreen()
        }

    override fun performRecentsAction(node: RecentsNode, actionId: Int): Boolean {
        recentsActions += "action:${cardAt(node.centerX, node.centerY)}"
        return removeCardAt(node.centerX, node.centerY)
    }

    override fun clickRecentsNode(node: RecentsNode): Boolean {
        recentsActions += "click:${node.viewId}:${cardAt(node.centerX, node.centerY)}"
        return node.viewId == "task_close" && removeCardAt(node.centerX, node.centerY)
    }

    override fun swipeRecents(swipe: RecentsDismissPolicy.Swipe): Boolean {
        recentsActions += "swipe:${cardAt(swipe.startX, swipe.startY)}"
        removeCardAt(swipe.startX, swipe.startY)
        return true
    }

    override fun scrollRecents(container: RecentsNode, forward: Boolean): Boolean {
        if (recentsOffScreen.isEmpty() && nextPage.isEmpty()) return false
        recentsPackages += nextPage
        nextPage.clear()
        recentsScrolls++
        recentsOffScreen.clear()
        return true
    }

    override fun stopWindowTracking(): Set<String> = trackedWindows

    private fun cardAt(x: Int, y: Int): String? {
        val snap = recentsSnapshot()
        return recentsPackages.firstOrNull { pkg ->
            val r = RecentsDismissPolicy.findCard(snap, pkg, appLabel(pkg))?.root
            r != null && x in r.left until r.right && y in r.top until r.bottom
        }
    }

    private fun removeCardAt(x: Int, y: Int): Boolean {
        if (recentsStuck) return false
        val pkg = cardAt(x, y) ?: return false
        return recentsPackages.remove(pkg)
    }

    override fun appLabel(packageName: String): String? = HyperOsRecentsFixtures.label(packageName)

    override fun killBackgroundProcess(packageName: String): Boolean {
        if (RecentsDismissPolicy.isVoxPackage(packageName, ownPackage)) return false
        kills++
        if (killRemovesCard) recentsPackages.remove(packageName)
        return true
    }

    override fun isProcessRunning(packageName: String): Boolean? = processRunning

    override fun ownPackageName(): String = ownPackage

    override fun foregroundPackage(): String? = foreground

    override fun openNotificationShade(): Boolean {
        shadeOpen = true
        return true
    }

    override fun dismissNotificationShade(): Boolean {
        shadeOpen = false
        return true
    }

    override fun shadeNodes(): List<DistilledNode> = if (shadeOpen) shade else emptyList()

    override fun openQuickSettings(): Boolean {
        quickSettingsOpen = true
        shadeOpen = false
        return true
    }

    override fun controlCenterNodes(): List<DistilledNode> =
        if (quickSettingsOpen) controlCenter else emptyList()

    override fun clickControlCenterNode(node: DistilledNode): Boolean {
        if (!quickSettingsOpen) return false
        clicks += labels(node)
        val pausing = MediaNotificationControls.isPause(node)
        controlCenter = controlCenter.map { n ->
            if (n.id == node.id) n.copy(desc = if (pausing) "Воспроизвести" else "Пауза", text = null) else n
        }
        sessions.replaceAll { it.copy(playing = !pausing) }
        musicActive = !pausing
        return true
    }

    override fun isDeviceLocked(): Boolean = locked

    override fun settle(ms: Long) {
        settleCount++
        maybeInjectLatePlayback()
    }

    private fun maybeInjectLatePlayback() {
        if (lateOwnPlaybackAfterSettles < 0) return
        if (settleCount < lateOwnPlaybackAfterSettles) return
        if (lateOwnNodes.isNotEmpty() && appNodes.none { MediaNotificationControls.isPause(it) }) {
            appNodes = lateOwnNodes
        }
        lateOwnSession?.let { session ->
            if (sessions.none { it.id.key == session.id.key }) {
                sessions += session
                musicActive = session.playing || musicActive
            }
        }
        lateOwnPlaybackAfterSettles = -1
    }

    fun addPlayingSession(pkg: String, tag: String = "1", title: String = "Track") {
        sessions += MediaSessionInfo(
            id = MediaSessionId(pkg, tag),
            playing = true,
            title = title,
        )
        musicActive = true
    }

    private fun labels(node: DistilledNode): String =
        listOfNotNull(node.text, node.desc).joinToString("|")
}
