package ru.vox.assistant.data.selfcheck

import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.core.debug.SelfCheckStatus

class SelfCheckRunnerTest {

    @Test
    fun fullRun_allPass_withAccurateStatuses() = runBlocking {
        val deps = FakeDeps()
        val runner = SelfCheckRunner(deps, clockMs = tickingClock())
        val state = runner.run()
        assertTrue(state.finished)
        assertFalse(state.cancelled)
        assertEquals(0, state.summary.fail)
        assertEquals(0, state.summary.warn)
        assertEquals(0, state.summary.skip)
        assertEquals(SelfCheckRunner.catalog().size, state.summary.pass)
        assertTrue(deps.tasksCleaned.get())
        assertTrue(deps.notesCleaned.get())
        assertTrue(deps.hideCount.get() > 0)
    }

    @Test
    fun finally_cleansTasksNotesAndHidesOverlay_whenStepThrows() = runBlocking {
        val deps = FakeDeps(throwOnOverlay = true)
        val runner = SelfCheckRunner(deps, clockMs = tickingClock())
        val state = runner.run()
        val overlay = state.items.first { it.id == SelfCheckRunner.ID_OVERLAY }
        assertEquals(SelfCheckStatus.FAIL, overlay.status)
        assertTrue(deps.tasksCleaned.get())
        assertTrue(deps.notesCleaned.get())
        assertTrue(deps.hideCount.get() >= 1)
        assertTrue(deps.returnToVoxCount.get() >= 1)
    }

    @Test
    fun cancel_marksRemainingSkipped() = runBlocking {
        val deps = FakeDeps(slowNav = true, cancelAfterPermissions = true)
        val runner = SelfCheckRunner(deps, clockMs = tickingClock())
        // Cancel from permissions probe via deps hook.
        deps.onPermissions = { runner.cancel() }
        val state = runner.run()
        assertTrue(state.cancelled || state.items.any { it.status == SelfCheckStatus.SKIP })
        assertTrue(state.items.any { it.status == SelfCheckStatus.SKIP })
        assertTrue(deps.hideCount.get() >= 1)
    }

    @Test
    fun overlayInactive_recordsFailNotActive() = runBlocking {
        val deps = FakeDeps(a11yActive = false)
        val runner = SelfCheckRunner(deps, clockMs = tickingClock())
        val state = runner.run()
        val overlay = state.items.first { it.id == SelfCheckRunner.ID_OVERLAY }
        assertEquals(SelfCheckStatus.FAIL, overlay.status)
        assertTrue(overlay.note.contains("NOT_ACTIVE"))
        val nav = state.items.first { it.id == SelfCheckRunner.ID_NAV }
        assertEquals(SelfCheckStatus.FAIL, nav.status)
    }

    @Test
    fun syntheticTitle_usesPrefix() {
        val title = SelfCheckRunner.syntheticTitle("abcd1234")
        assertTrue(title.startsWith(SelfCheckRunner.SYNTHETIC_PREFIX))
        assertTrue(title.endsWith("__"))
    }

    @Test
    fun voice_sessionTts_reportsOkWithSourceSession() = runBlocking {
        val deps = FakeDeps(voice = sessionVoice())
        val runner = SelfCheckRunner(deps, clockMs = tickingClock())
        val state = runner.run()
        val voice = state.items.first { it.id == SelfCheckRunner.ID_VOICE }
        assertEquals(SelfCheckStatus.PASS, voice.status)
        assertTrue(voice.note.contains("tts=ok"))
        assertTrue(voice.note.contains("source=session"))
    }

    @Test
    fun safeNav_systemuiOnly_isWarnNotPass() = runBlocking {
        val deps = FakeDeps(
            nav = NavProbeResult(
                ok = false,
                metrics = ScreenReadMetrics(
                    targetPkg = "com.android.systemui",
                    windowsCount = 3,
                    nodesCount = 23,
                    settleMs = 13,
                    settled = false,
                ),
                note = "target=ignored_systemui_or_own",
            ),
        )
        val runner = SelfCheckRunner(deps, clockMs = tickingClock())
        val state = runner.run()
        val nav = state.items.first { it.id == SelfCheckRunner.ID_NAV }
        assertEquals(SelfCheckStatus.WARN, nav.status)
        assertTrue(nav.note.contains("com.android.systemui"))
        assertFalse(nav.status == SelfCheckStatus.PASS)
    }

    @Test
    fun llm_reportsConfiguredEngineAndActiveModelBeforeLazyLoad() = runBlocking {
        val deps = FakeDeps(
            llm = LlmProbeResult(
                provider = "deepseek",
                model = "deepseek-chat",
                apiKeyConfigured = true,
                onDeviceMode = "HYBRID_FALLBACK",
                onDeviceEngine = SelfCheckLlmPolicy.DEFAULT_ENGINE_ID,
                onDeviceActiveModel = "qwen25-1.5b-instruct-q8",
                downloadedCount = 1,
                lastError = null,
                connectivity = "skipped_offline_safe",
            ),
        )
        val runner = SelfCheckRunner(deps, clockMs = tickingClock())
        val state = runner.run()
        val llm = state.items.first { it.id == SelfCheckRunner.ID_LLM }
        assertEquals(SelfCheckStatus.PASS, llm.status)
        assertTrue(llm.note.contains("engine=mediapipe-tasks-genai"))
        assertTrue(llm.note.contains("activeModel=qwen25-1.5b-instruct-q8"))
        assertFalse(llm.note.contains("engine=none"))
    }

    private fun sessionVoice() = VoiceProbeResult(
        ttsOk = true,
        ttsLocale = "ru_RU",
        ttsNote = "source=session init=ok",
        sttResolvedPackage = "com.google.android.tts",
        sttIsSelfPackage = false,
        sttNote = "candidates=6 resolved=com.google.android.tts",
    )

    private fun tickingClock(): () -> Long {
        var t = 1_000L
        return {
            t += 5L
            t
        }
    }

    private class FakeDeps(
        private val a11yActive: Boolean = true,
        private val throwOnOverlay: Boolean = false,
        private val slowNav: Boolean = false,
        private val cancelAfterPermissions: Boolean = false,
        private val voice: VoiceProbeResult? = null,
        private val llm: LlmProbeResult? = null,
        private val nav: NavProbeResult? = null,
    ) : SelfCheckDeps {
        val hideCount = AtomicInteger(0)
        val returnToVoxCount = AtomicInteger(0)
        val tasksCleaned = AtomicBoolean(false)
        val notesCleaned = AtomicBoolean(false)
        var onPermissions: (() -> Unit)? = null

        override fun permissions(): PermissionSnapshot {
            onPermissions?.invoke()
            return PermissionSnapshot(
                mic = true,
                notifications = true,
                contacts = true,
                calls = true,
                sms = true,
                calendar = true,
                a11ySettingsEnabled = true,
                a11yServiceActive = a11yActive,
                digitalAssistantConfigured = true,
                digitalAssistantComponent = "vox",
                systemApisNote = "sys_contacts=ok",
                appFunctionsNote = "appFunctions=ok",
            )
        }

        override fun probeOverlay(): OverlayProbeResult {
            if (throwOnOverlay) error("boom")
            return OverlayProbeResult(true, true, "show_update_hide=ok")
        }

        override fun hideOverlay() {
            hideCount.incrementAndGet()
        }

        override fun probeTasks(): CrudProbeResult {
            return try {
                CrudProbeResult(true, "crud=ok")
            } finally {
                tasksCleaned.set(true)
            }
        }

        override fun probeNotes(): CrudProbeResult {
            return try {
                CrudProbeResult(true, "crud=ok")
            } finally {
                notesCleaned.set(true)
            }
        }

        override fun probePlan(): PlanProbeResult =
            PlanProbeResult(0, true, 40, "orphans_in_progress=0 timeLen=40 timeOk=true")

        override fun probeMemory(): MemoryProbeResult =
            MemoryProbeResult(factCount = 3, recipeCount = 1)

        override suspend fun probeVoice(): VoiceProbeResult =
            voice ?: VoiceProbeResult(
                ttsOk = true,
                ttsLocale = "ru_RU",
                ttsNote = "source=session init=ok",
                sttResolvedPackage = "com.google.android.tts",
                sttIsSelfPackage = false,
                sttNote = "candidates=2 resolved=com.google.android.tts",
            )

        override fun probeLlm(): LlmProbeResult =
            llm ?: LlmProbeResult(
                provider = "deepseek",
                model = "deepseek-chat",
                apiKeyConfigured = true,
                onDeviceMode = "HYBRID_FALLBACK",
                onDeviceEngine = "mediapipe-tasks-genai",
                onDeviceActiveModel = "qwen25-1.5b-instruct-q8",
                downloadedCount = 1,
                lastError = null,
                connectivity = "skipped_offline_safe",
            )

        override suspend fun probeSafeNavigation(): NavProbeResult {
            if (slowNav) delay(50)
            if (!a11yActive) {
                return NavProbeResult(ok = false, note = "service=NOT_ACTIVE")
            }
            return nav ?: NavProbeResult(
                ok = true,
                metrics = ScreenReadMetrics(
                    targetPkg = "com.android.settings",
                    windowsCount = 2,
                    nodesCount = 40,
                    settleMs = 300,
                    settled = true,
                ),
                note = "metrics_ok",
            )
        }

        override fun returnToVox() {
            returnToVoxCount.incrementAndGet()
        }
    }
}
