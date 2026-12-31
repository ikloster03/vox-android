package ru.vox.assistant.data.scenarios

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.assistant.data.mediacleanup.FakeMediaCleanupDevice
import ru.vox.assistant.data.mediacleanup.MediaNotificationControlsRunner
import ru.vox.assistant.data.mediacleanup.MediaShadeFixtures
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

    @Test
    fun format_keepsRealRunnerNotificationAccessReason() {
        val target = "com.android.chrome"
        val device = FakeMediaCleanupDevice(target).apply {
            sessionAccess = false
            shade = MediaShadeFixtures.youtubeShade(playing = true)
        }
        val runner = MediaNotificationControlsRunner(device).run(target)
        val summary = ScenarioBatchSummary(
            batchStatus = ScenarioBatchStatus.COMPLETED_WITH_ERRORS,
            results = listOf(
                ScenarioResult(
                    scenarioId = "local_video.notification_controls",
                    categoryId = "local_video",
                    packageName = target,
                    appLabel = "Chrome",
                    status = ScenarioRunStatus.UNSUPPORTED,
                    error = runner.reason,
                    verifierDetail = runner.reason,
                    leftover = "media",
                    cleanupDetail = "notification_controls=unsupported,${runner.reason},closed_via=none",
                    steps = runner.steps.map {
                        ScenarioStepResult(it.id, ScenarioRunStatus.UNSUPPORTED, it.reason.ifBlank { null })
                    },
                ),
            ),
            startedAtMs = 0L,
            finishedAtMs = 1L,
            clockLeftovers = listOf("stopwatch"),
        )
        val plain = ScenarioBatchSummaryFormatter.format(summary, localeIsRu = true)
        val redacted = ScenarioBatchSummaryFormatter.formatRedacted(summary, localeIsRu = true)
        for (text in listOf(plain, redacted)) {
            assertTrue(text.contains("notification_access_off"))
            assertTrue(text.contains("package_notification_unmatched"))
            assertTrue(text.contains("error=${runner.reason}"))
            assertTrue(text.contains("verifier=${runner.reason}"))
            assertFalse(text.contains("error=redacted"))
        }
    }

    @Test
    fun format_keepsCompoundNotificationAccessReason() {
        val summary = ScenarioBatchSummary(
            batchStatus = ScenarioBatchStatus.COMPLETED_WITH_ERRORS,
            results = listOf(
                ScenarioResult(
                    scenarioId = "local_video.notification_controls",
                    categoryId = "local_video",
                    packageName = "org.videolan.vlc",
                    appLabel = "VLC",
                    status = ScenarioRunStatus.UNSUPPORTED,
                    error = "notification_access_off;package_notification_unmatched",
                    verifierDetail = "notification_access_off;package_notification_unmatched",
                    leftover = "media",
                    cleanupDetail = "notification_controls=unsupported,notification_access_off;package_notification_unmatched,closed_via=none",
                    steps = listOf(
                        ScenarioStepResult("shade", ScenarioRunStatus.UNSUPPORTED, "notification_access_off;package_notification_unmatched"),
                    ),
                ),
            ),
            startedAtMs = 0L,
            finishedAtMs = 1L,
            clockLeftovers = listOf("stopwatch"),
        )
        val plain = ScenarioBatchSummaryFormatter.format(summary, localeIsRu = true)
        val redacted = ScenarioBatchSummaryFormatter.formatRedacted(summary, localeIsRu = true)
        for (text in listOf(plain, redacted)) {
            assertTrue(text.contains("error=notification_access_off;package_notification_unmatched"))
            assertTrue(text.contains("verifier=notification_access_off;package_notification_unmatched"))
            assertTrue(text.contains("leftover=media"))
            assertTrue(text.contains("notification_access_off;package_notification_unmatched"))
            assertFalse(text.contains("error=redacted"))
        }
    }

    @Test
    fun format_redactsPersonalPartOfCompoundCode() {
        val summary = ScenarioBatchSummary(
            batchStatus = ScenarioBatchStatus.COMPLETED_WITH_ERRORS,
            results = listOf(
                ScenarioResult(
                    scenarioId = "local_video.notification_controls",
                    categoryId = "local_video",
                    packageName = "org.videolan.vlc",
                    appLabel = "VLC",
                    status = ScenarioRunStatus.UNSUPPORTED,
                    error = "notification_access_off;Мария Иванова",
                    verifierDetail = "hello world",
                ),
            ),
            startedAtMs = 0L,
            finishedAtMs = 1L,
        )
        val text = ScenarioBatchSummaryFormatter.formatRedacted(summary, localeIsRu = true)
        assertTrue(text.contains("error=notification_access_off;redacted"))
        assertFalse(text.contains("Мария"))
        assertFalse(text.contains("Иванова"))
        assertTrue(text.contains("verifier=redacted"))
        assertFalse(text.contains("hello world"))
    }

    @Test
    fun exportedDiagnosticsRejectFreeTextAndUnknownFields() {
        val summary = ScenarioBatchSummary(
            batchStatus = ScenarioBatchStatus.COMPLETED_WITH_ERRORS,
            results = listOf(
                ScenarioResult(
                    scenarioId = "clocks.world", categoryId = "clocks",
                    packageName = "com.android.deskclock", appLabel = "Clock",
                    status = ScenarioRunStatus.FAILED,
                    cleanupDetail = "cards=3,cleanup_reason=Мария Иванова,process=unknown,contact=alice",
                    diag = "tabs=4;city=London;name=Alice;ids=foo@example.com;listener=no;cls=ImageButton",
                ),
            ),
            startedAtMs = 0L,
            finishedAtMs = 1L,
        )
        for (report in listOf(
            ScenarioBatchSummaryFormatter.format(summary),
            ScenarioBatchSummaryFormatter.formatRedacted(summary),
        )) {
            for (privateText in listOf("Мария", "Иванова", "London", "alice", "example.com")) {
                assertFalse(privateText, report.contains(privateText, ignoreCase = true))
            }
            assertTrue(report.contains("cards=3"))
            assertTrue(report.contains("process=unknown"))
            assertTrue(report.contains("listener=no"))
            assertTrue(report.contains("cls=ImageButton"))
        }
    }

    @Test
    fun clipDetail_neverCutsMidCode() {
        val long = "notification_access_off;package_notification_unmatched," +
            "cards=3,scan_end=yes,process=unknown,not_in_recents_unverified,closed_via=none"
        val clipped = ScenarioBatchSummaryFormatter.clipDetail(long, 120)
        assertTrue(clipped.contains("notification_access_off;package_notification_unmatched"))
        assertTrue(clipped.contains("not_in_recents_unverified"))
        assertTrue(clipped.contains("closed_via=none"))
        assertFalse(clipped.endsWith("not_in_recents_unv"))
        clipped.split(',').forEach { token ->
            assertTrue(token.isNotBlank())
            assertFalse(token.endsWith("_") && token.length < 8)
        }
    }
}
