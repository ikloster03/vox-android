package ru.vox.assistant.data.scenarios.profile

import ru.vox.assistant.data.scenarios.ScenarioResult
import ru.vox.assistant.data.scenarios.ScenarioRunStatus

/** Stamps scenario results with the device profile and the strategy tier used. */
object ScenarioProfileReport {

    fun tierFor(profile: DeviceRomProfile, result: ScenarioResult): ScenarioStrategyTier = when {
        result.scenarioId.startsWith("clocks.") ->
            ScenarioStrategySelector.tierFor(profile, StrategyDomain.CLOCK, result.packageName)
        result.scenarioId.endsWith(".notification_controls") ->
            ScenarioStrategySelector.tierFor(profile, StrategyDomain.MEDIA_CONTROLS)
        else -> ScenarioStrategySelector.tierFor(profile, StrategyDomain.DEVICE)
    }

    fun stamp(result: ScenarioResult, profile: DeviceRomProfile): ScenarioResult {
        val tier = tierFor(profile, result)
        return result.copy(
            profile = profile.wire,
            strategy = tier.wire,
            needsCalibration = result.status == ScenarioRunStatus.FAILED &&
                ScenarioStrategySelector.needsCalibrationOnFailure(tier),
        )
    }
}
