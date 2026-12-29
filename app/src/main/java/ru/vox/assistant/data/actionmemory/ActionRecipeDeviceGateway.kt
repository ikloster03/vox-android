package ru.vox.assistant.data.actionmemory

import ru.vox.feature.a11y.ScreenDistiller

/**
 * Device I/O boundary for [ActionRecipeReplayer] (mockable in unit tests).
 */
interface ActionRecipeDeviceGateway {
    suspend fun openApp(packageName: String): Boolean

    suspend fun awaitScreenReady()

    fun currentNodes(): List<ScreenDistiller.DistilledNode>

    fun currentPackage(): String?

    fun appVersionCode(packageName: String): Long

    fun performClick(nodeId: Int, left: Int?, top: Int?, right: Int?, bottom: Int?): Boolean

    fun performToggleClick(nodeId: Int, label: String): Boolean = performClick(nodeId, null, null, null, null)

    fun performSetText(nodeId: Int, text: String): Boolean

    fun performScroll(nodeId: Int): Boolean

    fun performBack(): Boolean

    fun noteStep(type: String, humanLabel: String)

    fun isExecutionActive(): Boolean
}
