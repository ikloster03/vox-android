package ru.vox.assistant.data.scenarios

import ru.vox.feature.a11y.ClickOcclusionPolicy
import ru.vox.feature.a11y.ScreenDistiller.DistilledNode

data class ScenarioScreen(val packageName: String?, val nodes: List<DistilledNode>)

/** Device surface used by deterministic builtin scenarios. */
interface ScenarioDevice {
    suspend fun launch(packageName: String): Boolean
    suspend fun read(): ScenarioScreen
    suspend fun click(node: DistilledNode, packageName: String, selfOnly: Boolean = false): Boolean
    /** Click with a coordinate tap fallback for safe controls (tabs, start, play). */
    suspend fun tap(node: DistilledNode, packageName: String): Boolean = click(node, packageName)
    suspend fun longClick(node: DistilledNode, packageName: String): Boolean
    suspend fun longPress(node: DistilledNode, packageName: String): Boolean = longClick(node, packageName)
    /** Long-press gesture only, used when ACTION_LONG_CLICK did not enter selection mode. */
    suspend fun longPressGesture(node: DistilledNode, packageName: String): Boolean = longPress(node, packageName)
    suspend fun focus(node: DistilledNode, packageName: String): Boolean = false
    /** Uncapped browser title / omnibox evidence. */
    suspend fun pageEvidence(packageName: String): List<DistilledNode> = emptyList()
    suspend fun setText(node: DistilledNode, packageName: String, text: String): Boolean
    /** Clipboard / IME paste fallback when ACTION_SET_TEXT fails (e.g. Gmail search). */
    suspend fun pasteText(node: DistilledNode, packageName: String, text: String): Boolean =
        setText(node, packageName, text)
    suspend fun stepPicker(node: DistilledNode, packageName: String, forward: Boolean): Boolean
    suspend fun scroll(packageName: String, down: Boolean): Boolean
    suspend fun back(): Boolean
    suspend fun settle(ms: Long = 700L, ticking: Boolean = false)
    suspend fun setAlarm(packageName: String, hour: Int, minute: Int, label: String): Boolean
    suspend fun setTimer(packageName: String, seconds: Int, label: String): Boolean
    suspend fun openUrl(packageName: String, url: String): Boolean
    fun occludingWindows(): List<ClickOcclusionPolicy.Bounds> = emptyList()
    fun nowMs(): Long
    /** Minutes since local midnight. */
    fun localMinutes(): Int
}
