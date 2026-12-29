package ru.vox.assistant.data.mediacleanup

import android.app.ActivityManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.media.AudioManager
import android.media.session.MediaController
import android.media.session.MediaSessionManager
import android.media.session.PlaybackState
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.view.WindowManager
import android.view.accessibility.AccessibilityNodeInfo
import androidx.core.app.NotificationManagerCompat
import ru.vox.core.debug.VoxDebugLog
import ru.vox.feature.a11y.AccessibilityWindowPicker
import ru.vox.feature.a11y.RecentsHosts
import ru.vox.feature.a11y.RecentsNode
import ru.vox.feature.a11y.RecentsSnapshot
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

    override fun clickShadeNode(node: DistilledNode, packageName: String): Boolean =
        service()?.clickWindowNode(node, packageName) == true

    override fun dismissCloseControls(packageName: String): Boolean {
        val nodes = windowNodes(packageName)
        val close = nodes.firstOrNull { MediaNotificationControls.isCloseControl(it) } ?: return false
        return clickNode(close, packageName)
    }

    override fun back(): Boolean = service()?.performGlobalBack() == true

    override fun home(): Boolean = service()?.performGlobalHome() == true

    override fun openRecents(): Boolean = service()?.performGlobalRecents() == true

    override fun recentsSnapshot(): RecentsSnapshot =
        service()?.recentsSnapshot(defaultHome()) ?: RecentsSnapshot.EMPTY

    override fun performRecentsAction(node: RecentsNode, actionId: Int): Boolean =
        service()?.performRecentsAction(node, actionId) == true

    override fun clickRecentsNode(node: RecentsNode): Boolean =
        service()?.performRecentsAction(node, AccessibilityNodeInfo.ACTION_CLICK) == true

    override fun swipeRecents(swipe: RecentsDismissPolicy.Swipe): Boolean =
        service()?.performRecentsSwipe(swipe.startX, swipe.startY, swipe.endX, swipe.endY) == true

    override fun scrollRecents(container: RecentsNode, forward: Boolean): Boolean {
        val svc = service() ?: return false
        val action = if (forward) AccessibilityNodeInfo.ACTION_SCROLL_FORWARD else AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD
        return svc.performRecentsAction(container, action)
    }

    override fun installedAppLabels(): Map<String, String> {
        val pm = context.packageManager
        val launcher = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return pm.queryIntentActivities(launcher, 0).associate { info ->
            info.activityInfo.packageName to info.loadLabel(pm).toString()
        }
    }

    override fun startWindowTracking() {
        service()?.startWindowTracking()
    }

    override fun stopWindowTracking(): Set<String> {
        val seen = service()?.stopWindowTracking().orEmpty()
        val home = defaultHome()
        val launchable = installedAppLabels().keys
        return seen.filter { pkg ->
            pkg in launchable && !RecentsHosts.isHost(pkg, home) &&
                !RecentsDismissPolicy.isVoxPackage(pkg, ownPackageName())
        }.toSet()
    }

    override fun appLabel(packageName: String): String? = try {
        val pm = context.packageManager
        pm.getApplicationLabel(pm.getApplicationInfo(packageName, 0)).toString()
    } catch (e: PackageManager.NameNotFoundException) {
        VoxDebugLog.w(TAG, "app label unavailable for $packageName: ${e.message}")
        null
    }

    override fun killBackgroundProcess(packageName: String): Boolean {
        if (RecentsDismissPolicy.isVoxPackage(packageName, ownPackageName())) return false
        return try {
            val am = context.getSystemService(ActivityManager::class.java) ?: return false
            am.killBackgroundProcesses(packageName)
            true
        } catch (t: RuntimeException) {
            VoxDebugLog.e(TAG, "killBackgroundProcesses failed: ${t.stackTraceToString()}")
            false
        }
    }

    override fun isProcessRunning(packageName: String): Boolean? {
        val am = context.getSystemService(ActivityManager::class.java) ?: return null
        val running = am.runningAppProcesses.orEmpty()
        // Modern Android only reports the caller's own processes.
        if (running.none { it.processName != context.packageName && !it.processName.startsWith(context.packageName + ":") }) {
            return null
        }
        return running.any { info -> info.pkgList.orEmpty().any { it.equals(packageName, ignoreCase = true) } }
    }

    private fun defaultHome(): String? {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return context.packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName
    }

    override fun ownPackageName(): String = context.packageName

    override fun foregroundPackage(): String? = service()?.foregroundApplicationPackage()

    override fun openNotificationShade(): Boolean =
        service()?.performGlobalNotifications() == true

    override fun dismissNotificationShade(): Boolean =
        service()?.dismissNotificationShade() == true

    override fun shadeNodes(): List<DistilledNode> =
        service()?.distillPackageOrShadeNodes(systemShade = true).orEmpty()

    override fun openQuickSettings(): Boolean =
        service()?.performGlobalQuickSettings() == true

    override fun openControlCenterGesture(): Boolean =
        service()?.performControlCenterGesture() == true

    override fun controlCenterNodes(): List<DistilledNode> =
        service()?.distillControlCenterNodes().orEmpty()

    override fun clickControlCenterNode(node: DistilledNode): Boolean =
        service()?.clickControlCenterNode(node) == true

    override fun isDeviceLocked(): Boolean {
        val km = context.getSystemService(android.app.KeyguardManager::class.java)
        return km?.isKeyguardLocked == true
    }

    override fun settle(ms: Long) {
        if (ms <= 0L) return
        VoxActionMarker.markVoxAction(durationMs = ms + 1_000L)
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
