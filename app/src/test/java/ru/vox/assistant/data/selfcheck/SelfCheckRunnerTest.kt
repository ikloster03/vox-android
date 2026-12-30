package ru.vox.assistant.data.selfcheck

import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.core.debug.SelfCheckRedactor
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

    @Test
    fun defaultApps_allAssigned_pass() = runBlocking {
        val deps = FakeDeps(
            defaultApps = DefaultAppsProbeResult(
                total = 4,
                assigned = 4,
                missing = emptyList(),
                uninstalled = emptyList(),
                note = "assigned=4/4 missing=[] uninstalled=[]",
            ),
        )
        val runner = SelfCheckRunner(deps, clockMs = tickingClock())
        val state = runner.run()
        val item = state.items.first { it.id == SelfCheckRunner.ID_DEFAULT_APPS }
        assertEquals(SelfCheckStatus.PASS, item.status)
        assertTrue(item.note.contains("assigned=4/4"))
    }

    @Test
    fun defaultApps_missingCategories_warnWithSlugs() = runBlocking {
        val deps = FakeDeps(
            defaultApps = DefaultAppsProbeResult(
                total = 5,
                assigned = 3,
                missing = listOf("mail", "sms"),
                uninstalled = listOf("messenger"),
                note = "assigned=3/5 missing=[mail,sms] uninstalled=[messenger]",
            ),
        )
        val runner = SelfCheckRunner(deps, clockMs = tickingClock())
        val state = runner.run()
        val item = state.items.first { it.id == SelfCheckRunner.ID_DEFAULT_APPS }
        assertEquals(SelfCheckStatus.WARN, item.status)
        assertTrue(item.note.contains("mail"))
        assertTrue(item.note.contains("sms"))
        assertTrue(item.note.contains("messenger"))
        assertFalse(item.note.contains("@"))
    }

    @Test
    fun onDeviceLlm_notDownloaded_skip() = runBlocking {
        val deps = FakeDeps(
            onDeviceLlm = OnDeviceLlmSmokeProbeResult(
                downloadedCount = 0,
                skipped = true,
                note = "reason=not_downloaded downloaded=0",
            ),
        )
        val runner = SelfCheckRunner(deps, clockMs = tickingClock())
        val state = runner.run()
        val item = state.items.first { it.id == SelfCheckRunner.ID_ON_DEVICE_LLM }
        assertEquals(SelfCheckStatus.SKIP, item.status)
        assertTrue(item.note.contains("not_downloaded"))
    }

    @Test
    fun onDeviceLlm_smokeSuccess_pass() = runBlocking {
        val deps = FakeDeps(
            onDeviceLlm = OnDeviceLlmSmokeProbeResult(
                downloadedCount = 1,
                ok = true,
                modelSlug = "qwen25-1.5b-instruct-q8",
                engineId = "mediapipe-tasks-genai",
                latencyMs = 250,
                responseLen = 3,
                note = "model=qwen25-1.5b-instruct-q8 engine=mediapipe-tasks-genai latencyMs=250 responseLen=3",
            ),
        )
        val runner = SelfCheckRunner(deps, clockMs = tickingClock())
        val state = runner.run()
        val item = state.items.first { it.id == SelfCheckRunner.ID_ON_DEVICE_LLM }
        assertEquals(SelfCheckStatus.PASS, item.status)
        assertTrue(item.note.contains("latencyMs=250"))
        assertFalse(item.note.contains("Reply with OK"))
    }

    @Test
    fun onDeviceLlm_smokeThrows_failWithoutCrashingRunner() = runBlocking {
        val deps = FakeDeps(
            onDeviceLlm = OnDeviceLlmSmokeProbeResult(
                downloadedCount = 1,
                ok = false,
                modelSlug = "qwen25-1.5b-instruct-q8",
                engineId = "mediapipe-tasks-genai",
                timedOut = true,
                errorClass = "timeout",
                note = "reason=timeout error=timeout model=qwen25-1.5b-instruct-q8 engine=mediapipe-tasks-genai",
            ),
            throwOnOnDeviceLlm = true,
        )
        val runner = SelfCheckRunner(deps, clockMs = tickingClock())
        val state = runner.run()
        val item = state.items.first { it.id == SelfCheckRunner.ID_ON_DEVICE_LLM }
        assertEquals(SelfCheckStatus.FAIL, item.status)
        assertTrue(state.finished)
        assertTrue(state.items.any { it.id == SelfCheckRunner.ID_NAV })
    }

    @Test
    fun localStt_notDownloaded_skip() = runBlocking {
        val deps = FakeDeps(
            localStt = LocalSttProbeResult(
                downloadedCount = 0,
                skipped = true,
                activeStt = "android-speech-recognizer",
                note = "reason=not_downloaded activeStt=android-speech-recognizer",
            ),
        )
        val runner = SelfCheckRunner(deps, clockMs = tickingClock())
        val state = runner.run()
        val item = state.items.first { it.id == SelfCheckRunner.ID_LOCAL_STT }
        assertEquals(SelfCheckStatus.SKIP, item.status)
        val voice = state.items.first { it.id == SelfCheckRunner.ID_VOICE }
        assertTrue(voice.note.contains("com.google.android.tts") || voice.status == SelfCheckStatus.PASS)
    }

    @Test
    fun localStt_initOk_passAndReleased() = runBlocking {
        val deps = FakeDeps(
            localStt = LocalSttProbeResult(
                downloadedCount = 1,
                ok = true,
                modelSlug = "whisper-small-int8",
                engineId = "sherpa-onnx",
                initMs = 12,
                released = true,
                note = "engine=sherpa-onnx model=whisper-small-int8 initMs=12",
            ),
        )
        val runner = SelfCheckRunner(deps, clockMs = tickingClock())
        val state = runner.run()
        val item = state.items.first { it.id == SelfCheckRunner.ID_LOCAL_STT }
        assertEquals(SelfCheckStatus.PASS, item.status)
        assertTrue(deps.localSttReleased.get())
    }

    @Test
    fun localStt_corrupt_fail() = runBlocking {
        val deps = FakeDeps(
            localStt = LocalSttProbeResult(
                downloadedCount = 1,
                ok = false,
                modelSlug = "whisper-small-int8",
                engineId = "sherpa-onnx",
                errorClass = "file_invalid",
                released = true,
                note = "reason=file_invalid error=file_invalid model=whisper-small-int8 engine=sherpa-onnx",
            ),
        )
        val runner = SelfCheckRunner(deps, clockMs = tickingClock())
        val state = runner.run()
        val item = state.items.first { it.id == SelfCheckRunner.ID_LOCAL_STT }
        assertEquals(SelfCheckStatus.FAIL, item.status)
        assertTrue(item.note.contains("file_invalid"))
    }

    @Test
    fun newCheckNotes_leakNoPiiAfterRedactor() = runBlocking {
        val deps = FakeDeps(
            defaultApps = DefaultAppsProbeResult(
                total = 2,
                assigned = 1,
                missing = listOf("mail"),
                uninstalled = emptyList(),
                note = "assigned=1/2 missing=[mail] uninstalled=[]",
            ),
            onDeviceLlm = OnDeviceLlmSmokeProbeResult(
                downloadedCount = 1,
                ok = true,
                modelSlug = "qwen25-1.5b-instruct-q8",
                engineId = "mediapipe-tasks-genai",
                latencyMs = 100,
                responseLen = 2,
                note = "model=qwen25-1.5b-instruct-q8 engine=mediapipe-tasks-genai latencyMs=100 responseLen=2",
            ),
        )
        val runner = SelfCheckRunner(deps, clockMs = tickingClock())
        val state = runner.run()
        val dump = state.items.joinToString("\n") { "${it.id} ${it.note}" }
        val dirty = dump + "\nuser: call +7 916 123-45-67 sk-live-abcSECRET"
        val redacted = SelfCheckRedactor.redact(dirty)
        assertFalse(redacted.contains("916 123"))
        assertFalse(redacted.contains("sk-live-abcSECRET"))
        assertTrue(redacted.contains("mail") || redacted.contains("qwen25"))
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
        private val throwOnOnDeviceLlm: Boolean = false,
        private val slowNav: Boolean = false,
        private val cancelAfterPermissions: Boolean = false,
        private val voice: VoiceProbeResult? = null,
        private val llm: LlmProbeResult? = null,
        private val defaultApps: DefaultAppsProbeResult? = null,
        private val onDeviceLlm: OnDeviceLlmSmokeProbeResult? = null,
        private val localStt: LocalSttProbeResult? = null,
        private val nav: NavProbeResult? = null,
    ) : SelfCheckDeps {
        val hideCount = AtomicInteger(0)
        val returnToVoxCount = AtomicInteger(0)
        val tasksCleaned = AtomicBoolean(false)
        val notesCleaned = AtomicBoolean(false)
        val localSttReleased = AtomicBoolean(false)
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

        override fun probeDefaultApps(): DefaultAppsProbeResult =
            defaultApps ?: DefaultAppsProbeResult(
                total = 3,
                assigned = 3,
                missing = emptyList(),
                uninstalled = emptyList(),
                note = "assigned=3/3 missing=[] uninstalled=[]",
            )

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

        override suspend fun probeOnDeviceLlmSmoke(): OnDeviceLlmSmokeProbeResult {
            if (throwOnOnDeviceLlm) error("llm_boom")
            return onDeviceLlm ?: OnDeviceLlmSmokeProbeResult(
                downloadedCount = 1,
                ok = true,
                modelSlug = "qwen25-1.5b-instruct-q8",
                engineId = "mediapipe-tasks-genai",
                latencyMs = 100,
                responseLen = 2,
                note = "model=qwen25-1.5b-instruct-q8 engine=mediapipe-tasks-genai latencyMs=100 responseLen=2",
            )
        }

        override suspend fun probeLocalStt(): LocalSttProbeResult {
            return try {
                localStt ?: LocalSttProbeResult(
                    downloadedCount = 1,
                    ok = true,
                    modelSlug = "whisper-small-int8",
                    engineId = "sherpa-onnx",
                    initMs = 8,
                    released = true,
                    note = "engine=sherpa-onnx model=whisper-small-int8 initMs=8",
                )
            } finally {
                localSttReleased.set(true)
            }
        }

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

        override fun probeMediaSessions(): MediaSessionProbeResult =
            MediaSessionProbeResult(listenerEnabled = true, note = "listener=yes")

        override fun returnToVox() {
            returnToVoxCount.incrementAndGet()
        }
    }
}
