package ru.vox.assistant.data.selfcheck

import java.util.concurrent.atomic.AtomicBoolean
import kotlin.coroutines.coroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import ru.vox.core.debug.SelfCheckItem
import ru.vox.core.debug.SelfCheckStatus
import ru.vox.core.debug.SelfCheckSummary
import ru.vox.core.debug.VoxDebugLog

/**
 * Runs the on-device Self-Check suite with cancellation and guaranteed cleanup.
 */
class SelfCheckRunner(
    private val deps: SelfCheckDeps,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
) {
    data class State(
        val running: Boolean = false,
        val items: List<SelfCheckItem> = catalog(),
        val finished: Boolean = false,
        val cancelled: Boolean = false,
        val error: String? = null,
    ) {
        val summary: SelfCheckSummary get() = SelfCheckSummary.from(items)
    }

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val cancelRequested = AtomicBoolean(false)

    fun cancel() {
        cancelRequested.set(true)
        VoxDebugLog.i(TAG, "cancel requested")
    }

    suspend fun run(): State {
        cancelRequested.set(false)
        val started = catalog()
        _state.value = State(running = true, items = started, finished = false, cancelled = false)
        VoxDebugLog.i(TAG, "run start checks=${started.size}")

        try {
            for (index in started.indices) {
                coroutineContext.ensureActive()
                if (cancelRequested.get()) {
                    markRemainingSkipped(fromIndex = index, reason = "cancelled")
                    break
                }
                val id = started[index].id
                setStatus(id, SelfCheckStatus.RUNNING, durationMs = null, note = "")
                val t0 = clockMs()
                val result = try {
                    execute(id)
                } catch (t: Throwable) {
                    VoxDebugLog.e(TAG, "check $id threw: ${t.javaClass.simpleName}: ${t.message}")
                    CheckOutcome(SelfCheckStatus.FAIL, "exception=${t.javaClass.simpleName}")
                } finally {
                    // Overlay must never linger between checks or after a throw.
                    runCatching { deps.hideOverlay() }
                }
                val dt = (clockMs() - t0).coerceAtLeast(0L)
                if (cancelRequested.get() && result.status == SelfCheckStatus.RUNNING) {
                    setStatus(id, SelfCheckStatus.SKIP, dt, "cancelled")
                } else {
                    setStatus(id, result.status, dt, result.note)
                }
            }
        } finally {
            runCatching { deps.hideOverlay() }
            runCatching { deps.returnToVox() }
            val cancelled = cancelRequested.get()
            _state.value = _state.value.copy(
                running = false,
                finished = true,
                cancelled = cancelled,
            )
            VoxDebugLog.i(
                TAG,
                "run finish cancelled=$cancelled summary=${_state.value.summary}",
            )
        }
        return _state.value
    }

    private data class CheckOutcome(val status: SelfCheckStatus, val note: String)

    private suspend fun execute(id: String): CheckOutcome = when (id) {
        ID_PERMISSIONS -> checkPermissions()
        ID_DEFAULT_APPS -> checkDefaultApps()
        ID_OVERLAY -> checkOverlay()
        ID_TASKS -> checkTasks()
        ID_NOTES -> checkNotes()
        ID_PLAN -> checkPlan()
        ID_MEMORY -> checkMemory()
        ID_VOICE -> checkVoice()
        ID_LLM -> checkLlm()
        ID_ON_DEVICE_LLM -> checkOnDeviceLlm()
        ID_LOCAL_STT -> checkLocalStt()
        ID_NAV -> checkNav()
        ID_MEDIA_SESSIONS -> checkMediaSessions()
        else -> CheckOutcome(SelfCheckStatus.FAIL, "unknown_check")
    }

    private fun checkMediaSessions(): CheckOutcome {
        val probe = deps.probeMediaSessions()
        val status = if (probe.listenerEnabled) SelfCheckStatus.PASS else SelfCheckStatus.WARN
        return CheckOutcome(
            status,
            probe.note.ifBlank {
                if (probe.listenerEnabled) "listener=yes" else "listener=no session_pause_limited"
            },
        )
    }

    private fun checkDefaultApps(): CheckOutcome {
        val probe = deps.probeDefaultApps()
        val status = if (probe.missing.isEmpty() && probe.uninstalled.isEmpty()) {
            SelfCheckStatus.PASS
        } else {
            SelfCheckStatus.WARN
        }
        val note = probe.note.ifBlank {
            buildString {
                append("assigned=").append(probe.assigned).append('/').append(probe.total)
                append(" missing=")
                    .append(SelfCheckDefaultAppsPolicy.formatList(probe.missing))
                append(" uninstalled=")
                    .append(SelfCheckDefaultAppsPolicy.formatList(probe.uninstalled))
            }
        }
        return CheckOutcome(status, note)
    }

    private fun checkPermissions(): CheckOutcome {
        val p = deps.permissions()
        val bits = buildString {
            append("mic=").append(yn(p.mic))
            append(" notifications=").append(yn(p.notifications))
            append(" contacts=").append(yn(p.contacts))
            append(" calls=").append(yn(p.calls))
            append(" sms=").append(yn(p.sms))
            append(" calendar=").append(yn(p.calendar))
            append(" a11ySettings=").append(yn(p.a11ySettingsEnabled))
            append(" service=").append(if (p.a11yServiceActive) "active" else "NOT_ACTIVE")
            append(" assistant=").append(if (p.digitalAssistantConfigured) "yes" else "no")
            append(" ").append(p.systemApisNote)
            append(" ").append(p.appFunctionsNote)
        }
        val status = when {
            !p.mic || !p.a11ySettingsEnabled -> SelfCheckStatus.FAIL
            !p.a11yServiceActive -> SelfCheckStatus.WARN
            else -> SelfCheckStatus.PASS
        }
        return CheckOutcome(status, bits)
    }

    private fun checkOverlay(): CheckOutcome {
        val a11yActive = deps.permissions().a11yServiceActive
        if (!a11yActive) {
            return CheckOutcome(SelfCheckStatus.FAIL, "service=NOT_ACTIVE")
        }
        return try {
            val probe = deps.probeOverlay()
            val status = if (probe.ok) SelfCheckStatus.PASS else SelfCheckStatus.FAIL
            CheckOutcome(status, probe.note)
        } finally {
            deps.hideOverlay()
        }
    }

    private suspend fun checkTasks(): CheckOutcome {
        val result = deps.probeTasks()
        return CheckOutcome(
            if (result.ok) SelfCheckStatus.PASS else SelfCheckStatus.FAIL,
            result.note,
        )
    }

    private suspend fun checkNotes(): CheckOutcome {
        val result = deps.probeNotes()
        return CheckOutcome(
            if (result.ok) SelfCheckStatus.PASS else SelfCheckStatus.FAIL,
            result.note,
        )
    }

    private fun checkPlan(): CheckOutcome {
        val p = deps.probePlan()
        val status = when {
            p.orphanInProgressCount > 0 -> SelfCheckStatus.WARN
            !p.timeOk -> SelfCheckStatus.FAIL
            else -> SelfCheckStatus.PASS
        }
        return CheckOutcome(status, p.note)
    }

    private fun checkMemory(): CheckOutcome {
        val m = deps.probeMemory()
        return CheckOutcome(
            SelfCheckStatus.PASS,
            "facts=${m.factCount} recipes=${m.recipeCount}",
        )
    }

    private suspend fun checkVoice(): CheckOutcome {
        val v = deps.probeVoice()
        val sttOk = !v.sttResolvedPackage.isNullOrBlank() && !v.sttIsSelfPackage
        val status = when {
            !v.ttsOk && !sttOk -> SelfCheckStatus.FAIL
            !v.ttsOk || !sttOk -> SelfCheckStatus.WARN
            else -> SelfCheckStatus.PASS
        }
        val note = buildString {
            append("tts=").append(if (v.ttsOk) "ok" else "fail")
            append(" locale=").append(v.ttsLocale)
            append(" sttPkg=").append(v.sttResolvedPackage ?: "none")
            append(" self=").append(v.sttIsSelfPackage)
            if (v.ttsNote.isNotBlank()) append(" ").append(v.ttsNote)
            if (v.sttNote.isNotBlank()) append(" ").append(v.sttNote)
        }
        return CheckOutcome(status, note)
    }

    private fun checkLlm(): CheckOutcome {
        val l = deps.probeLlm()
        val note = buildString {
            append("provider=").append(l.provider)
            append(" model=").append(l.model)
            append(" configured=").append(if (l.apiKeyConfigured) "yes" else "no")
            append(" onDeviceMode=").append(l.onDeviceMode)
            append(" engine=").append(l.onDeviceEngine)
            append(" activeModel=").append(l.onDeviceActiveModel)
            append(" downloaded=").append(l.downloadedCount)
            append(" lastError=").append(l.lastError?.take(80) ?: "none")
            l.connectivity?.let { append(" connectivity=").append(it) }
        }
        val status = when {
            l.provider.isBlank() -> SelfCheckStatus.FAIL
            !l.apiKeyConfigured && l.downloadedCount == 0 -> SelfCheckStatus.WARN
            else -> SelfCheckStatus.PASS
        }
        return CheckOutcome(status, note)
    }

    private suspend fun checkOnDeviceLlm(): CheckOutcome {
        val smoke = deps.probeOnDeviceLlmSmoke()
        if (smoke.skipped || smoke.downloadedCount <= 0) {
            val outcome = SelfCheckOnDeviceLlmPolicy.notDownloaded()
            return CheckOutcome(outcome.status, smoke.note.ifBlank { outcome.note })
        }
        val outcome = when {
            smoke.ok && (smoke.responseLen > 0) -> SelfCheckOnDeviceLlmPolicy.success(
                modelSlug = smoke.modelSlug,
                engineId = smoke.engineId,
                latencyMs = smoke.latencyMs ?: 0L,
                responseLen = smoke.responseLen,
            )
            smoke.errorClass == "file_missing" -> SelfCheckOnDeviceLlmPolicy.fileMissing(
                modelSlug = smoke.modelSlug,
                engineId = smoke.engineId,
            )
            else -> SelfCheckOnDeviceLlmPolicy.failure(
                modelSlug = smoke.modelSlug,
                engineId = smoke.engineId,
                errorClass = smoke.errorClass ?: "unknown",
                timedOut = smoke.timedOut,
            )
        }
        return CheckOutcome(outcome.status, smoke.note.ifBlank { outcome.note })
    }

    private suspend fun checkLocalStt(): CheckOutcome {
        val probe = deps.probeLocalStt()
        if (probe.skipped || probe.downloadedCount <= 0) {
            val outcome = SelfCheckLocalSttPolicy.notDownloaded(probe.activeStt)
            return CheckOutcome(outcome.status, probe.note.ifBlank { outcome.note })
        }
        val outcome = when {
            probe.ok -> SelfCheckLocalSttPolicy.success(
                modelSlug = probe.modelSlug,
                engineId = probe.engineId,
                initMs = probe.initMs ?: 0L,
            )
            probe.warnRuntimeNotReady -> SelfCheckLocalSttPolicy.runtimeNotReady(
                modelSlug = probe.modelSlug,
                engineId = probe.engineId,
                initMs = probe.initMs ?: 0L,
            )
            probe.errorClass == "file_invalid" || probe.errorClass == "file_missing" ->
                SelfCheckLocalSttPolicy.fileInvalid(
                    modelSlug = probe.modelSlug,
                    engineId = probe.engineId,
                    errorClass = probe.errorClass ?: "file_invalid",
                )
            else -> SelfCheckLocalSttPolicy.initFailed(
                modelSlug = probe.modelSlug,
                engineId = probe.engineId,
                errorClass = probe.errorClass ?: "init_failed",
            )
        }
        return CheckOutcome(outcome.status, probe.note.ifBlank { outcome.note })
    }

    private suspend fun checkNav(): CheckOutcome {
        if (!deps.permissions().a11yServiceActive) {
            return CheckOutcome(SelfCheckStatus.FAIL, "service=NOT_ACTIVE")
        }
        return try {
            val nav = deps.probeSafeNavigation()
            if (nav.skipped) {
                return CheckOutcome(SelfCheckStatus.SKIP, nav.note)
            }
            val m = nav.metrics
            val note = if (m != null) {
                "targetPkg=${m.targetPkg} windowsCount=${m.windowsCount} " +
                    "nodesCount=${m.nodesCount} settleMs=${m.settleMs} settled=${m.settled}"
            } else {
                nav.note
            }
            val realTarget = m != null &&
                m.settled &&
                m.nodesCount > 0 &&
                !SelfCheckSafeNavPolicy.isIgnoredSettlePackage(m.targetPkg)
            val status = when {
                nav.ok && realTarget -> SelfCheckStatus.PASS
                m != null && SelfCheckSafeNavPolicy.isIgnoredSettlePackage(m.targetPkg) ->
                    SelfCheckStatus.WARN
                nav.ok -> SelfCheckStatus.WARN
                else -> SelfCheckStatus.FAIL
            }
            CheckOutcome(status, note)
        } finally {
            deps.hideOverlay()
            deps.returnToVox()
        }
    }

    private fun setStatus(id: String, status: SelfCheckStatus, durationMs: Long?, note: String) {
        val items = _state.value.items.map { item ->
            if (item.id == id) {
                item.copy(status = status, durationMs = durationMs, note = note)
            } else {
                item
            }
        }
        _state.value = _state.value.copy(items = items)
    }

    private fun markRemainingSkipped(fromIndex: Int, reason: String) {
        val items = _state.value.items.mapIndexed { index, item ->
            if (index >= fromIndex &&
                (item.status == SelfCheckStatus.PENDING || item.status == SelfCheckStatus.RUNNING)
            ) {
                item.copy(
                    status = SelfCheckStatus.SKIP,
                    note = reason,
                    durationMs =
                    item.durationMs ?: 0L,
                )
            } else {
                item
            }
        }
        _state.value = _state.value.copy(items = items, cancelled = true)
    }

    companion object {
        private const val TAG = "SelfCheck"

        const val ID_PERMISSIONS = "permissions"
        const val ID_DEFAULT_APPS = "default_apps"
        const val ID_OVERLAY = "overlay"
        const val ID_TASKS = "tasks"
        const val ID_NOTES = "notes"
        const val ID_PLAN = "plan"
        const val ID_MEMORY = "memory"
        const val ID_VOICE = "voice"
        const val ID_LLM = "llm"
        const val ID_ON_DEVICE_LLM = "on_device_llm"
        const val ID_LOCAL_STT = "local_stt"
        const val ID_NAV = "safe_nav"
        const val ID_MEDIA_SESSIONS = "media_sessions"

        const val SYNTHETIC_PREFIX = "__vox_self_check_"

        fun catalog(): List<SelfCheckItem> = listOf(
            SelfCheckItem(ID_PERMISSIONS, "Permissions & readiness"),
            SelfCheckItem(ID_DEFAULT_APPS, "Default apps"),
            SelfCheckItem(ID_OVERLAY, "Action highlight overlay"),
            SelfCheckItem(ID_TASKS, "Tasks CRUD"),
            SelfCheckItem(ID_NOTES, "Notes CRUD"),
            SelfCheckItem(ID_PLAN, "Plan & time"),
            SelfCheckItem(ID_MEMORY, "Memory counts"),
            SelfCheckItem(ID_VOICE, "Voice STT/TTS"),
            SelfCheckItem(ID_LLM, "LLM stack"),
            SelfCheckItem(ID_ON_DEVICE_LLM, "On-device LLM"),
            SelfCheckItem(ID_LOCAL_STT, "Local STT"),
            SelfCheckItem(ID_NAV, "Safe nav & screen read"),
            SelfCheckItem(ID_MEDIA_SESSIONS, "Media sessions / notification listener"),
        )

        fun syntheticTitle(uuid: String): String = "$SYNTHETIC_PREFIX${uuid}__"

        private fun yn(v: Boolean): String = if (v) "yes" else "no"
    }
}
