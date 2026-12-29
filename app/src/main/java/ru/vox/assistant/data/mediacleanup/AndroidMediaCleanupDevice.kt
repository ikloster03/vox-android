package ru.vox.assistant.data.mediacleanup

import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.media.AudioManager
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.view.WindowManager
import androidx.core.app.NotificationManagerCompat
import ru.vox.core.debug.VoxDebugLog
import ru.vox.feature.a11y.AccessibilityWindowPicker
import ru.vox.feature.a11y.ScreenDistiller.DistilledNode
import ru.vox.feature.a11y.VoxAccessibilityService
import ru.vox.feature.a11y.VoxAccessibilityService.ScenarioNodeAction
import ru.vox.feature.a11y.VoxActionMarker

/**
 * Production [MediaCleanupDevice] using AudioManager, optional MediaSession
 * (requires enabled [VoxMediaNotificationListener]), and a11y windows.
 */
class AndroidMediaCleanupDevice(
    private val context: Context,
) : MediaCleanupDevice {

    private fun service(): VoxAccessibilityService? = VoxAccessibilityService.instance

    private fun audio(): AudioManager? =
        context.getSystemService(AudioManager::class.java)

    private fun listenerComponent(): ComponentName =
        ComponentName(context, VoxMediaNotificationListener::class.java)

    override fun hasMediaSessionAccess(): Boolean =
        NotificationManagerCompat.getEnabledListenerPackages(context)
            .contains(context.packageName)

    override fun snapshot(): MediaCleanupSnapshot {
        val sessions = activeControllers()
        return MediaCleanupSnapshot(
            sessionKeys = sessions.map { controllerKey(it) }.toSet(),
            musicActive = isMusicActive(),
        )
    }

    override fun sessionsFor(packageName: String): List<MediaSessionInfo> {
        val pkg = packageName.lowercase()
        return activeControllers()
            .filter { it.packageName.equals(pkg, ignoreCase = true) }
            .map { toInfo(it) }
    }

    override fun isMusicActive(): Boolean =
        runCatching { audio()?.isMusicActive == true }.getOrDefault(false)

    override fun pauseSession(session: MediaSessionInfo): Boolean {
        val controller = activeControllers().firstOrNull {
            controllerKey(it) == session.id.key
        } ?: return false
        return runCatching {
            controller.transportControls.pause()
            true
        }.getOrDefault(false)
    }

    override fun playSession(session: MediaSessionInfo): Boolean {
        val controller = activeControllers().firstOrNull {
            controllerKey(it) == session.id.key
        } ?: return false
        return runCatching {
            controller.transportControls.play()
            true
        }.getOrDefault(false)
    }

    override fun nextSession(session: MediaSessionInfo): Boolean {
        val controller = activeControllers().firstOrNull {
            controllerKey(it) == session.id.key
        } ?: return false
        return runCatching {
            controller.transportControls.skipToNext()
            true
        }.getOrDefault(false)
    }

    override fun pauseViaA11y(packageName: String): Boolean {
        val nodes = windowNodes(packageName)
        val pause = nodes.firstOrNull { MediaNotificationControls.isPause(it) } ?: return false
        return clickNode(pause, packageName)
    }

    override fun packageWindows(packageName: String): List<MediaWindowInfo> {
        val svc = service() ?: return emptyList()
        val (screenW, screenH) = screenSize()
        return svc.probeMediaWindows()
            .filter { it.packageName.equals(packageName, ignoreCase = true) }
            .map { probe ->
                val floating = MediaCleanupPolicy.isFloatingWindow(
                    isPip = probe.isPip,
                    typeApplication = probe.type == AccessibilityWindowPicker.TYPE_APPLICATION,
                    width = probe.width,
                    height = probe.height,
                    screenW = screenW,
                    screenH = screenH,
                )
                MediaWindowInfo(
                    packageName = probe.packageName ?: packageName,
                    isPip = probe.isPip,
                    isFloating = floating,
                )
            }
    }

    override fun windowNodes(packageName: String): List<DistilledNode> =
        service()?.distillPackageOrShadeNodes(packageName = packageName, systemShade = false)
            .orEmpty()

    override fun clickNode(node: DistilledNode, packageName: String): Boolean {
        val svc = service() ?: return false
        VoxActionMarker.markVoxAction()
        return svc.performScenarioAction(node, packageName, ScenarioNodeAction.CLICK)
    }

    override fun dismissCloseControls(packageName: String): Boolean {
        val nodes = windowNodes(packageName)
        val close = nodes.firstOrNull { MediaNotificationControls.isCloseControl(it) } ?: return false
        return clickNode(close, packageName)
    }

    override fun back(): Boolean = service()?.performGlobalBack() == true

    override fun home(): Boolean = service()?.performGlobalHome() == true

    override fun openRecents(): Boolean = service()?.performGlobalRecents() == true

    override fun recentsNodes(): List<DistilledNode> =
        service()?.distillRecentsNodes().orEmpty()

    override fun dismissRecentsCard(packageName: String, appLabel: String?): Boolean {
        val svc = service() ?: return false
        val nodes = recentsNodes()
        val cards = RecentsDismissPolicy.cardNodes(nodes, packageName, appLabel)
        val card = cards.firstOrNull { it.clickable } ?: cards.firstOrNull() ?: return false
        // Prefer explicit dismiss/close control near the card.
        RecentsDismissPolicy.findDismissControl(nodes, card)?.let { dismiss ->
            if (clickNode(dismiss, dismiss.packageName ?: packageName)) return true
        }
        // Accessibility ACTION_DISMISS when exposed as a clickable card.
        if (clickNode(card, card.packageName ?: packageName)) {
            // Some OEMs treat card click as open — only count if card vanishes later.
        }
        val bounds = RecentsDismissPolicy.swipeUpBounds(card) ?: return false
        return svc.performRecentsSwipeDismiss(bounds[0], bounds[1], bounds[2], bounds[3])
    }

    override fun killBackgroundProcess(packageName: String): Boolean {
        if (RecentsDismissPolicy.isVoxPackage(packageName, ownPackageName())) return false
        return runCatching {
            val am = context.getSystemService(ActivityManager::class.java) ?: return false
            am.killBackgroundProcesses(packageName)
            true
        }.getOrElse {
            VoxDebugLog.w(TAG, "killBackgroundProcesses failed: ${it.message}")
            false
        }
    }

    override fun ownPackageName(): String = context.packageName

    override fun foregroundPackage(): String? = service()?.foregroundApplicationPackage()

    override fun openNotificationShade(): Boolean =
        service()?.performGlobalNotifications() == true

    override fun dismissNotificationShade(): Boolean =
        service()?.dismissNotificationShade() == true

    override fun shadeNodes(): List<DistilledNode> =
        service()?.distillPackageOrShadeNodes(systemShade = true).orEmpty()

    override fun isDeviceLocked(): Boolean {
        val km = context.getSystemService(android.app.KeyguardManager::class.java)
        return km?.isKeyguardLocked == true
    }

    override fun settle(ms: Long) {
        if (ms <= 0L) return
        SystemClock.sleep(ms.coerceAtMost(2_000L))
    }

    private fun activeControllers(): List<MediaController> {
        if (!hasMediaSessionAccess()) return emptyList()
        val manager = context.getSystemService(MediaSessionManager::class.java) ?: return emptyList()
        return runCatching {
            manager.getActiveSessions(listenerComponent())
        }.getOrElse {
            VoxDebugLog.w(TAG, "getActiveSessions failed: ${it.message}")
            emptyList()
        }
    }

    private fun toInfo(controller: MediaController): MediaSessionInfo {
        val state = controller.playbackState?.state
        val playing = state == PlaybackState.STATE_PLAYING ||
            state == PlaybackState.STATE_BUFFERING ||
            state == PlaybackState.STATE_FAST_FORWARDING ||
            state == PlaybackState.STATE_REWINDING
        val meta = controller.metadata
        val token = runCatching { controller.sessionToken.hashCode() }.getOrDefault(0)
        return MediaSessionInfo(
            id = MediaSessionId(
                packageName = controller.packageName.orEmpty(),
                tag = token.toString(),
            ),
            playing = playing,
            title = meta?.getString(android.media.MediaMetadata.METADATA_KEY_TITLE),
            artist = meta?.getString(android.media.MediaMetadata.METADATA_KEY_ARTIST),
        )
    }

    private fun controllerKey(controller: MediaController): String {
        val token = runCatching { controller.sessionToken.hashCode() }.getOrDefault(0)
        return "${controller.packageName.orEmpty().lowercase()}|$token"
    }

    private fun screenSize(): Pair<Int, Int> {
        val wm = context.getSystemService(WindowManager::class.java) ?: return 1080 to 2400
        return if (Build.VERSION.SDK_INT >= 30) {
            val b = wm.currentWindowMetrics.bounds
            b.width() to b.height()
        } else {
            @Suppress("DEPRECATION")
            val d = wm.defaultDisplay
            val p = android.graphics.Point()
            @Suppress("DEPRECATION")
            d.getRealSize(p)
            p.x to p.y
        }
    }

    companion object {
        private const val TAG = "AndroidMediaCleanup"

        fun isListenerEnabled(context: Context): Boolean =
            NotificationManagerCompat.getEnabledListenerPackages(context)
                .contains(context.packageName)

        /** Flat enabled_notification_listeners check without depending on Compat. */
        fun isListenerEnabledRaw(context: Context): Boolean {
            val flat = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners",
            ).orEmpty()
            val cn = ComponentName(context, VoxMediaNotificationListener::class.java).flattenToString()
            return flat.split(':').any { it.equals(cn, ignoreCase = true) }
        }
    }
}
