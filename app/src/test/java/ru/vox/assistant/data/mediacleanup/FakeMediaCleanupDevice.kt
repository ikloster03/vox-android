package ru.vox.assistant.data.mediacleanup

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
    var recents: List<DistilledNode> = emptyList()
    /** Packages still shown as Recents cards. */
    val recentsPackages = mutableSetOf<String>()
    var dismissRecentsResult: Boolean? = null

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

    override fun windowNodes(packageName: String): List<DistilledNode> =
        appNodes.filter {
            it.packageName == null || it.packageName.equals(packageName, ignoreCase = true)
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
        recentsOpen = true
        foreground = "com.miui.home"
        return true
    }

    override fun recentsNodes(): List<DistilledNode> {
        if (!recentsOpen) return emptyList()
        if (recents.isNotEmpty()) {
            return recents.filter { n ->
                val pkg = n.packageName
                pkg == null || pkg in recentsPackages ||
                    RecentsDismissPolicy.isClearAll(n) ||
                    RecentsDismissPolicy.isDismissControl(n)
            }
        }
        // Synthesize one card node per remaining package.
        return recentsPackages.mapIndexed { index, pkg ->
            MediaShadeFixtures.node(
                id = index + 1,
                pkg = pkg,
                text = pkg.substringAfterLast('.'),
                clickable = true,
            )
        }
    }

    override fun dismissRecentsCard(packageName: String, appLabel: String?): Boolean {
        dismissRecentsResult?.let { return it }
        if (!recentsOpen) return false
        val cards = RecentsDismissPolicy.cardNodes(recentsNodes(), packageName, appLabel)
        if (cards.isEmpty()) return false
        // Refuse Clear All even if present.
        if (recentsNodes().any { RecentsDismissPolicy.isClearAll(it) } && cards.isEmpty()) return false
        recentsPackages.removeAll { it.equals(packageName, ignoreCase = true) }
        recents = recents.filterNot {
            it.packageName.equals(packageName, ignoreCase = true)
        }
        return true
    }

    override fun killBackgroundProcess(packageName: String): Boolean {
        if (RecentsDismissPolicy.isVoxPackage(packageName, ownPackage)) return false
        kills++
        return true
    }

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

    override fun isDeviceLocked(): Boolean = locked

    override fun settle(ms: Long) = Unit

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
