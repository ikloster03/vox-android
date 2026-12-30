package ru.vox.assistant.data.scenarios

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.assistant.data.scenarios.profile.DeviceRomProfile

class ScenarioBatchSummaryFormatterTest {

    @Test
    fun formatRedacted_scrubsSecrets() {
        val summary = ScenarioBatchSummary(
            batchStatus = ScenarioBatchStatus.COMPLETED,
            results = listOf(
                ScenarioResult(
                    scenarioId = "clocks.alarm.create",
                    categoryId = "clocks",
                    packageName = "com.android.deskclock",
                    appLabel = "Clock",
                    status = ScenarioRunStatus.PASSED,
                    error = "token=sk-secret-12345 bearer=abc",
                    verifierDetail = "Сообщение от Мамы",
                    steps = listOf(ScenarioStepResult("open", ScenarioRunStatus.PASSED)),
                ),
            ),
            startedAtMs = 1L,
            finishedAtMs = 2L,
        )
        val text = ScenarioBatchSummaryFormatter.formatRedacted(summary, localeIsRu = true)
        assertTrue(text.contains("clocks.alarm.create"))
        assertFalse(text.contains("sk-secret-12345"))
        assertFalse(text.contains("Мамы"))
        assertFalse(text.contains("Clock"))
        assertTrue(text.contains("steps=open:PASSED"))
    }

    @Test
    fun format_includesProfileStrategyAndAppsLeftOpen() {
        val summary = ScenarioBatchSummary(
            batchStatus = ScenarioBatchStatus.COMPLETED_WITH_ERRORS,
            results = listOf(
                ScenarioResult(
                    scenarioId = "player.notification_controls",
                    categoryId = "media",
                    packageName = "ru.yandex.music",
                    appLabel = "Music",
                    status = ScenarioRunStatus.FAILED,
                    profile = DeviceRomProfile.VERIFIED_HYPER_OS,
                    strategy = "oem_verified",
                    needsCalibration = false,
                ),
            ),
            startedAtMs = 0L,
            finishedAtMs = 1L,
            deviceProfile = DeviceRomProfile.VERIFIED_HYPER_OS,
            appsLeftOpen = listOf("ru.yandex.music"),
            clockLeftovers = listOf("alarm_enabled", "timer"),
        )
        val text = ScenarioBatchSummaryFormatter.format(summary, localeIsRu = false)
        assertTrue(text.contains("device_profile=${DeviceRomProfile.VERIFIED_HYPER_OS}"))
        assertTrue(text.contains("verified_profile=${DeviceRomProfile.VERIFIED_HYPER_OS}"))
        assertTrue(text.contains(" profile=${DeviceRomProfile.VERIFIED_HYPER_OS}"))
        assertTrue(text.contains(" strategy=oem_verified"))
        assertTrue(text.contains("needs_calibration=false"))
        assertTrue(text.contains("apps_left_open=[ru.yandex.music]"))
        assertTrue(text.contains("clock_leftovers=[alarm_enabled,timer]"))
    }
}
