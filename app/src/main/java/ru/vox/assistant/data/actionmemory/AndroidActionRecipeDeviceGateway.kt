package ru.vox.assistant.data.actionmemory

import android.content.Context
import kotlinx.coroutines.delay
import ru.vox.assistant.device.AppLauncher
import ru.vox.assistant.device.NavigationToolSupport
import ru.vox.assistant.device.ScreenSnapshotWaiter
import ru.vox.assistant.ui.assistant.ActionTransparencyCoordinator
import ru.vox.core.agent.ActionStepSpeechFormatter
import ru.vox.feature.a11y.ScreenDistiller
import ru.vox.feature.a11y.VoxAccessibilityService

class AndroidActionRecipeDeviceGateway(
    private val context: Context,
    private val transparency: () -> ActionTransparencyCoordinator?,
) : ActionRecipeDeviceGateway {
    override suspend fun openApp(packageName: String): Boolean {
        val result = AppLauncher.open(context, packageName)
        if (result.ok) {
            delay(700)
        }
        return result.ok
    }

    override suspend fun awaitScreenReady() {
        ScreenSnapshotWaiter.awaitNonEmpty(
            read = {
                VoxAccessibilityService.instance?.currentScreenJson() ?: "[]"
            },
        )
    }

    override fun currentNodes(): List<ScreenDistiller.DistilledNode> =
        VoxAccessibilityService.instance?.currentDistilledNodes().orEmpty()

    override fun currentPackage(): String? =
        VoxAccessibilityService.instance?.lastSnapshotPackage()

    override fun appVersionCode(packageName: String): Long =
        AppPackageVersions.versionCode(context, packageName)

    override fun performClick(
        nodeId: Int,
        left: Int?,
        top: Int?,
        right: Int?,
        bottom: Int?,
    ): Boolean {
        val service = VoxAccessibilityService.instance ?: return false
        return service.performSemanticClick(
            nodeId = nodeId,
            fallbackLeft = left,
            fallbackTop = top,
            fallbackRight = right,
            fallbackBottom = bottom,
        )
    }

    override fun performSetText(nodeId: Int, text: String): Boolean {
        val service = VoxAccessibilityService.instance ?: return false
        return service.performSetText(nodeId, text)
    }

    override suspend fun performScroll(nodeId: Int): Boolean {
        val service = VoxAccessibilityService.instance ?: return false
        // Older recipes may point at a tab pager; the guard redirects to the vertical list.
        return NavigationToolSupport.scrollVertically(
            service,
            backward = false,
            preferredId = nodeId,
            tracker = transparency()?.tracker,
        ).ok
    }

    override fun performBack(): Boolean {
        val service = VoxAccessibilityService.instance ?: return false
        return service.performGlobalBack()
    }

    override fun noteStep(type: String, humanLabel: String) {
        val tracker = transparency()?.tracker ?: return
        if (!tracker.isRunning()) return
        val phrase = ActionStepSpeechFormatter.forSpeech(humanLabel).ifBlank {
            ActionStepSpeechFormatter.forSpeech(type)
        }
        val step = tracker.beginStep(type = type, humanDescription = phrase)
        tracker.completeStep(step)
    }

    override fun isExecutionActive(): Boolean =
        transparency()?.tracker?.isRunning() == true
}
