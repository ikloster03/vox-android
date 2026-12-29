package ru.vox.assistant.data.scenarios

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.AlarmClock
import java.util.Calendar
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import ru.vox.assistant.device.AppLauncher
import ru.vox.core.debug.VoxDebugLog
import ru.vox.feature.a11y.ClickOcclusionPolicy
import ru.vox.feature.a11y.ScreenDistiller.DistilledNode
import ru.vox.feature.a11y.ScrollTargetPolicy
import ru.vox.feature.a11y.VoxAccessibilityService
import ru.vox.feature.a11y.VoxAccessibilityService.ScenarioNodeAction
import ru.vox.feature.a11y.VoxActionMarker

class AndroidScenarioDevice(private val context: Context) : ScenarioDevice {

    private fun service() = VoxAccessibilityService.instance

    override suspend fun launch(packageName: String): Boolean = withContext(Dispatchers.Main) {
        val result = AppLauncher.open(context, packageName)
        VoxActionMarker.markVoxAction(durationMs = LAUNCH_GRACE_MS)
        result.ok && result.packageName.equals(packageName, ignoreCase = true)
    }

    override suspend fun read(): ScenarioScreen {
        val svc = service() ?: return ScenarioScreen(null, emptyList())
        if (svc.isOwnAppWindowActive()) return ScenarioScreen(context.packageName, emptyList())
        val (pkg, nodes) = svc.scenarioNodes()
        return ScenarioScreen(pkg, nodes)
    }

    override suspend fun click(node: DistilledNode, packageName: String, selfOnly: Boolean): Boolean =
        act(node, packageName, if (selfOnly) ScenarioNodeAction.CLICK_SELF else ScenarioNodeAction.CLICK)

    override suspend fun longClick(node: DistilledNode, packageName: String): Boolean =
        act(node, packageName, ScenarioNodeAction.LONG_CLICK)

    override suspend fun setText(node: DistilledNode, packageName: String, text: String): Boolean =
        act(node, packageName, ScenarioNodeAction.SET_TEXT, text)

    override suspend fun tap(node: DistilledNode, packageName: String): Boolean =
        act(node, packageName, ScenarioNodeAction.TAP)

    override suspend fun longPress(node: DistilledNode, packageName: String): Boolean =
        act(node, packageName, ScenarioNodeAction.LONG_PRESS)

    override suspend fun longPressGesture(node: DistilledNode, packageName: String): Boolean =
        act(node, packageName, ScenarioNodeAction.LONG_PRESS_GESTURE)

    override suspend fun focus(node: DistilledNode, packageName: String): Boolean =
        act(node, packageName, ScenarioNodeAction.FOCUS)

    override suspend fun pageEvidence(packageName: String): List<DistilledNode> =
        service()?.pageEvidence(packageName).orEmpty()

    override suspend fun pasteText(node: DistilledNode, packageName: String, text: String): Boolean {
        if (text.isEmpty()) return setText(node, packageName, text)
        val cm = context.getSystemService(ClipboardManager::class.java) ?: return false
        return try {
            val previous = withContext(Dispatchers.Main) {
                val old = cm.primaryClip
                cm.setPrimaryClip(ClipData.newPlainText("vox", text))
                old
            }
            try {
                val ok = act(node, packageName, ScenarioNodeAction.PASTE)
                delay(300L)
                ok
            } finally {
                withContext(Dispatchers.Main + NonCancellable) {
                    if (previous != null) {
                        cm.setPrimaryClip(previous)
                    } else if (Build.VERSION.SDK_INT >= 28) {
                        cm.clearPrimaryClip()
                    } else {
                        cm.setPrimaryClip(ClipData.newPlainText("", ""))
                    }
                }
            }
        } catch (t: RuntimeException) {
            if (t is kotlinx.coroutines.CancellationException) throw t
            VoxDebugLog.e(TAG, "paste failed: ${t.stackTraceToString()}")
            false
        }
    }

    override suspend fun stepPicker(node: DistilledNode, packageName: String, forward: Boolean): Boolean =
        act(
            node,
            packageName,
            if (forward) ScenarioNodeAction.STEP_FORWARD else ScenarioNodeAction.STEP_BACKWARD,
        )

    private fun act(node: DistilledNode, pkg: String, action: ScenarioNodeAction, text: String = ""): Boolean {
        val svc = service() ?: return false
        if (svc.isOwnAppWindowActive()) return false
        return svc.performScenarioAction(node, pkg, action, text)
    }

    override suspend fun scroll(packageName: String, down: Boolean): Boolean {
        val svc = service() ?: return false
        suspend fun nodes(): List<DistilledNode> {
            if (svc.isOwnAppWindowActive()) return emptyList()
            // Scroll targets are resolved by the default distiller's ids.
            val nodes = svc.currentDistilledNodes()
            return if (svc.lastSnapshotPackage().equals(packageName, ignoreCase = true)) nodes else emptyList()
        }
        val before = nodes()
        if (before.isEmpty()) return false
        val direction = if (down) ScrollTargetPolicy.Direction.DOWN else ScrollTargetPolicy.Direction.UP
        return ScrollTargetPolicy.scrollWithTabGuard(
            direction = direction,
            readNodes = { nodes() },
            scrollNode = { id, d ->
                val result = svc.performVerticalScroll(id, d)
                result.ok to result.method
            },
            clickNode = { id ->
                val tab = nodes().firstOrNull { it.id == id }
                tab != null && ClickOcclusionPolicy.isNavigationTab(tab) &&
                    act(tab, packageName, ScenarioNodeAction.CLICK)
            },
            settle = { delay(400L) },
            log = { VoxDebugLog.i(TAG, it) },
        ).ok
    }

    override suspend fun back(): Boolean {
        val svc = service() ?: return false
        if (svc.isOwnAppWindowActive()) return false
        VoxActionMarker.markVoxAction(durationMs = LAUNCH_GRACE_MS)
        return svc.performGlobalBack()
    }

    override suspend fun settle(ms: Long, ticking: Boolean) {
        // Ticking clocks and media players emit text changes while we wait.
        if (ticking) VoxActionMarker.markVoxAction(durationMs = ms + 1_500L)
        delay(ms)
    }

    override suspend fun setAlarm(packageName: String, hour: Int, minute: Int, label: String): Boolean =
        start(
            Intent(AlarmClock.ACTION_SET_ALARM)
                .setPackage(packageName)
                .putExtra(AlarmClock.EXTRA_HOUR, hour)
                .putExtra(AlarmClock.EXTRA_MINUTES, minute)
                .putExtra(AlarmClock.EXTRA_MESSAGE, label)
                .putExtra(AlarmClock.EXTRA_SKIP_UI, true),
        )

    override suspend fun setTimer(packageName: String, seconds: Int, label: String): Boolean =
        start(
            Intent(AlarmClock.ACTION_SET_TIMER)
                .setPackage(packageName)
                .putExtra(AlarmClock.EXTRA_LENGTH, seconds)
                .putExtra(AlarmClock.EXTRA_MESSAGE, label)
                .putExtra(AlarmClock.EXTRA_SKIP_UI, true),
        )

    override suspend fun openUrl(packageName: String, url: String): Boolean =
        start(Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(packageName))

    private suspend fun start(intent: Intent): Boolean = withContext(Dispatchers.Main) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        try {
            if (intent.resolveActivity(context.packageManager) == null) return@withContext false
            VoxActionMarker.markVoxAction(durationMs = LAUNCH_GRACE_MS)
            context.startActivity(intent)
            true
        } catch (t: Throwable) {
            VoxDebugLog.e(TAG, "intent ${intent.action} failed: ${t.stackTraceToString()}")
            false
        }
    }

    override fun occludingWindows(): List<ClickOcclusionPolicy.Bounds> =
        service()?.occludingWindowBounds().orEmpty()

    override fun nowMs(): Long = System.currentTimeMillis()

    override fun localMinutes(): Int {
        val c = Calendar.getInstance()
        return c.get(Calendar.HOUR_OF_DAY) * 60 + c.get(Calendar.MINUTE)
    }

    private companion object {
        const val TAG = "ScenarioDevice"
        const val LAUNCH_GRACE_MS = 3_000L
    }
}
