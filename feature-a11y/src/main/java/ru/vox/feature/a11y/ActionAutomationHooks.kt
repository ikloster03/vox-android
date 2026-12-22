package ru.vox.feature.a11y

/**
 * Bridge between the accessibility service (auto-pause / overlay) and the app-layer
 * [ru.vox.core.agent.ActionExecutionTracker]. Wired from [ru.vox.assistant.VoxApp].
 */
object ActionAutomationHooks {
    @Volatile
    var isExecutionRunning: () -> Boolean = { false }

    @Volatile
    var onUserIntervention: () -> Unit = {}
}
