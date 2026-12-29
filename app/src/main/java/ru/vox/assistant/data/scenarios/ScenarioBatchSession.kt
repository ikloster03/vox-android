package ru.vox.assistant.data.scenarios

import java.io.File
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import ru.vox.assistant.data.mediacleanup.MediaCleanupCopy
import ru.vox.assistant.data.mediacleanup.MediaCleanupReport
import ru.vox.assistant.data.mediacleanup.MediaCleanupRunner
import ru.vox.assistant.data.mediacleanup.MediaCleanupSnapshot
import ru.vox.assistant.data.mediacleanup.MediaTriState
import ru.vox.assistant.data.mediacleanup.RecentsDismissPolicy
import ru.vox.assistant.data.defaultapps.VoxBuiltInApps
import ru.vox.assistant.data.scenarios.profile.DeviceRomProfile
import ru.vox.assistant.data.scenarios.profile.ScenarioProfileReport
import ru.vox.core.debug.VoxDebugLog

/**
 * Sequential scenario runner with the same lifecycle as the explorer batch:
 * Home between apps, overlay Stop, continue on failure, no auto-resume.
 */
class ScenarioBatchSession(
    private val scope: CoroutineScope,
    private val buildQueue: () -> ScenarioQueueBuilder.Result,
    private val executeScenario: suspend (ScenarioQueueBuilder.QueueItem, RunContext) -> ScenarioResult,
    private val writeSummaryFile: (ScenarioBatchSummary) -> File?,
    private val speak: (String) -> Unit = {},
    private val returnToList: () -> Unit = {},
    private val goHome: () -> Unit = {},
    private val showOverlay: (String) -> Unit = {},
    private val hideOverlay: () -> Unit = {},
    private val releaseSpeech: (Long) -> Unit = {},
    private val isA11yAlive: () -> Boolean = { true },
    private val canStart: () -> Boolean = { true },
    private val localeIsRu: () -> Boolean = { true },
    private val launchDispatcher: CoroutineContext = Dispatchers.Main,
    private val workDispatcher: CoroutineContext = Dispatchers.IO,
    private val betweenDelayMs: Long = 600L,
    private val scenarioTimeoutMs: Long = 240_000L,
    private val cleanupTimeoutMs: Long = 45_000L,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val resolveCleanup: (String) -> ScenarioDefinition? = BuiltinScenarioPacks::byId,
    private val mediaCleanup: MediaCleanupRunner? = null,
    private val deviceProfile: DeviceRomProfile = DeviceRomProfile.EMPTY,
) {
    data class State(
        val running: Boolean = false,
        val cleaningUp: Boolean = false,
        val batchStatus: ScenarioBatchStatus = ScenarioBatchStatus.IDLE,
        val queue: List<ScenarioQueueBuilder.QueueItem> = emptyList(),
        val currentIndex: Int = 0,
        val total: Int = 0,
        val currentLabel: String? = null,
        val results: List<ScenarioResult> = emptyList(),
        val summary: ScenarioBatchSummary? = null,
        val summaryFile: File? = null,
        val estimatedDurationMs: Long = 0L,
        val completionBanner: String? = null,
        val pendingConfirmation: ScenarioDeleteSafety.ArtifactPlan? = null,
        val agentConfirmation: String? = null,
        val focusRequested: Boolean = false,
    )

    class RunContext(
        val artifacts: ScenarioArtifactLedger,
        val isStopRequested: () -> Boolean,
        val localeIsRu: Boolean,
        val isCleanup: Boolean = false,
        /** Shows an agent confirmation to the user and waits for the answer. */
        val askUser: suspend (String) -> Boolean = { false },
        /** Artifact kinds whose deletion the user confirmed for this batch. */
        val confirmedKinds: Set<ScenarioArtifactKind> = emptySet(),
    ) {
        val cleanLeftovers: Boolean get() = confirmedKinds.isNotEmpty()
    }

    private class PendingCleanup(
        val owner: ScenarioQueueBuilder.QueueItem,
        val cleanup: ScenarioDefinition,
        val kind: ScenarioArtifactKind,
        val resultIndex: Int,
    )

    private class Run(
        val queue: ScenarioQueueBuilder.Result,
        val startedAt: Long,
        val localeIsRu: Boolean,
        val confirmedKinds: Set<ScenarioArtifactKind>,
    ) {
        val results = mutableListOf<ScenarioResult>()
        val artifacts = ScenarioArtifactLedger()
        val pending = mutableListOf<PendingCleanup>()
        val stopSignal = CompletableDeferred<Unit>()

        @Volatile var stopStatus: ScenarioBatchStatus? = null
        @Volatile var stopReason: String? = null
        @Volatile var cleanupAborted = false
        @Volatile var current: Deferred<*>? = null
        @Volatile var cleaning = false
        @Volatile var answer: CompletableDeferred<Boolean>? = null
        @Volatile var overlayLabel: String? = null
        @Volatile var lastMediaCleanup: MediaCleanupReport? = null
        /** Result indexes whose package has not been closed yet. */
        val openApps = mutableListOf<Int>()
        var appsLeftOpen: List<String> = emptyList()
    }

    private val lock = Any()
    private var active: Run? = null

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    fun isRunning(): Boolean = _state.value.running

    fun previewQueue(): ScenarioQueueBuilder.Result = buildQueue()

    fun consumeFocusRequest() {
        update { it.copy(focusRequested = false) }
    }

    fun clearCompletionBanner() {
        update { it.copy(completionBanner = null) }
    }

    /**
     * If the queue needs delete confirmation, sets [State.pendingConfirmation] and returns false.
     * Call again with [userConfirmedDeletes]=true after the user accepts.
     */
    fun start(
        confirmedQueue: ScenarioQueueBuilder.Result? = null,
        userConfirmedDeletes: Boolean = false,
    ): Boolean {
        val queue = confirmedQueue ?: buildQueue()
        if (queue.items.isEmpty() || !canStart()) return false
        val ru = localeIsRu()
        val plan = ScenarioDeleteSafety.artifactPlan(queue.items.map { it.scenario.definition }, ru)
        if (!plan.isEmpty() && !userConfirmedDeletes) {
            update { it.copy(pendingConfirmation = plan) }
            return false
        }
        val run: Run
        synchronized(lock) {
            if (active != null) {
                VoxDebugLog.w(TAG, "start ignored — scenarios already running")
                return false
            }
            val confirmed = if (userConfirmedDeletes) plan.artifacts.map { it.kind }.toSet() else emptySet()
            run = Run(queue, clockMs(), ru, confirmed)
            active = run
            _state.value = State(
                running = true,
                batchStatus = ScenarioBatchStatus.RUNNING,
                queue = queue.items,
                total = queue.items.size,
                estimatedDurationMs = queue.estimatedDurationMs,
                focusRequested = true,
            )
        }
        for (skip in queue.skips) {
            VoxDebugLog.i(TAG, "skip id=${skip.scenarioId} reason=${skip.reason}")
        }
        scope.launch(workDispatcher) { execute(run) }
        return true
    }

    fun stop(reason: String = "stop") = requestStop(ScenarioBatchStatus.CANCELLED, reason)

    fun interrupt(reason: String = "interrupt") =
        requestStop(ScenarioBatchStatus.INTERRUPTED, reason)

    /** Re-shows the Stop overlay if something else hid it mid-run. */
    fun keepOverlay() {
        synchronized(lock) {
            val run = active ?: return
            val label = run.overlayLabel ?: return
            if (run.stopStatus == null && run.answer == null) showOverlay(label)
        }
    }

    fun answerAgentConfirmation(confirmed: Boolean) {
        synchronized(lock) { active }?.answer?.complete(confirmed)
    }

    private fun requestStop(status: ScenarioBatchStatus, reason: String) {
        synchronized(lock) {
            val run = active ?: return
            if (run.stopStatus != null) {
                // A second explicit Stop abandons the cleanup that followed the first.
                if (run.cleaning && reason != "user_intervention") run.cleanupAborted = true
                if (reason == "user_intervention" || status == ScenarioBatchStatus.INTERRUPTED) {
                    run.cleanupAborted = true
                }
                if (run.cleanupAborted) run.current?.cancel()
                return
            }
            run.stopReason = reason
            run.stopStatus = status
            if (status == ScenarioBatchStatus.INTERRUPTED || reason == "user_intervention") {
                run.cleanupAborted = true
            }
            run.stopSignal.complete(Unit)
            run.answer?.complete(false)
            if (!run.cleaning || run.cleanupAborted) run.current?.cancel()
            hideOverlay()
            releaseSpeech(0L)
            _state.value = _state.value.copy(
                batchStatus = status,
                agentConfirmation = null,
                cleaningUp = !run.cleanupAborted && run.pending.isNotEmpty(),
            )
            VoxDebugLog.i(TAG, "stop status=$status reason=$reason")
        }
    }

    private suspend fun execute(run: Run) {
        guarded("window_tracking") { mediaCleanup?.startWindowTracking() }
        try {
            var previousPackage: String? = null
            val items = run.queue.items
            for ((index, item) in items.withIndex()) {
                if (checkStop(run)) break
                val title = item.scenario.definition.title(run.localeIsRu)
                val label = ScenarioBatchCopy.progress(index + 1, items.size, title, run.localeIsRu)
                if (previousPackage != null && previousPackage != item.packageName) {
                    withContext(launchDispatcher) { if (run.stopStatus == null) goHome() }
                    if (betweenDelayMs > 0) {
                        withTimeoutOrNull(betweenDelayMs) { run.stopSignal.await() }
                    }
                    if (checkStop(run)) break
                }
                previousPackage = item.packageName
                synchronized(lock) {
                    if (run.stopStatus == null) {
                        _state.value = _state.value.copy(currentIndex = index + 1, currentLabel = title)
                        run.overlayLabel = label
                        showOverlay(label)
                        speak(label)
                    }
                }

                val result = runOne(run, item)
                record(run, item, result)
                cleanupFinishedGroups(run, index)
                val next = items.getOrNull(index + 1)
                if (next == null || !next.packageName.equals(item.packageName, ignoreCase = true)) {
                    closeOpenApps(run, final = false)
                }
            }
        } catch (t: Throwable) {
            if (t !is CancellationException) {
                VoxDebugLog.e(TAG, "batch failed: ${t.stackTraceToString()}")
            }
            interrupt("batch_error")
        } finally {
            withContext(NonCancellable) {
                try {
                    for (pending in run.pending.toList()) cleanup(run, pending)
                    closeOpenApps(run, final = true)
                    run.appsLeftOpen = finalSweep(run)
                } catch (t: Throwable) {
                    VoxDebugLog.e(TAG, "final cleanup failed: ${t.stackTraceToString()}")
                } finally {
                    finish(run)
                }
            }
        }
    }

    private fun checkStop(run: Run): Boolean {
        if (run.stopStatus == null && !isA11yAlive()) interrupt("a11y_dead")
        return run.stopStatus != null
    }

    private suspend fun runOne(run: Run, item: ScenarioQueueBuilder.QueueItem): ScenarioResult {
        val started = clockMs()
        val before = mediaCleanup?.snapshotBefore() ?: MediaCleanupSnapshot.EMPTY
        val ctx = RunContext(
            artifacts = run.artifacts,
            isStopRequested = { run.stopStatus != null },
            localeIsRu = run.localeIsRu,
            askUser = { summary -> askUser(run, summary) },
            confirmedKinds = run.confirmedKinds,
        )
        prerequisiteSkip(run, item)?.let { return it }
        val result = try {
            guardedRun(run, item, ctx, scenarioTimeoutMs)
        } finally {
            // Media cleanup always runs for the tested package (any category).
            val pkg = item.packageName
            val runner = mediaCleanup
            if (pkg.isNotBlank() && runner != null) {
                val quick = run.stopStatus != null
                // Scenario already exercised shade controls — skip opportunistic re-run.
                val alreadyControls = item.scenario.id.endsWith(".notification_controls")
                val report = runCatching {
                    runner.cleanup(
                        pkg,
                        before,
                        quick = quick,
                        runNotificationControls = !alreadyControls,
                        closeApp = false,
                    )
                }.getOrElse {
                    VoxDebugLog.e(TAG, "media cleanup threw: ${it.stackTraceToString()}")
                    MediaCleanupReport(detail = "cleanup_exception", failed = true)
                }
                // Attach fields after guardedRun returns — see applyMediaCleanup below.
                run.lastMediaCleanup = report
            }
        }
        val withMedia = applyMediaCleanup(result, run.lastMediaCleanup.also { run.lastMediaCleanup = null })
        return withMedia.copy(durationMs = (clockMs() - started).coerceAtLeast(0L))
    }

    /**
     * Dependent scenarios (stop after start, edit after create) must not false-pass
     * when the prerequisite failed — SKIP with [PREREQUISITE_FAILED].
     */
    private fun prerequisiteSkip(
        run: Run,
        item: ScenarioQueueBuilder.QueueItem,
    ): ScenarioResult? {
        val required = item.scenario.definition.requiresScenarioId ?: return null
        val prior = run.results.lastOrNull {
            it.scenarioId == required &&
                it.packageName.equals(item.packageName, ignoreCase = true)
        } ?: return null
        if (prior.status == ScenarioRunStatus.PASSED) return null
        return ScenarioResult(
            scenarioId = item.scenario.id,
            categoryId = item.categoryId,
            packageName = item.packageName,
            appLabel = item.appLabel,
            status = ScenarioRunStatus.SKIPPED,
            error = PREREQUISITE_FAILED,
        )
    }

    private fun applyMediaCleanup(
        result: ScenarioResult,
        report: MediaCleanupReport?,
    ): ScenarioResult {
        if (report == null) return result
        return result.copy(
            mediaPaused = report.mediaPaused.wire,
            appClosed = report.appClosed.wire,
            pipLeft = report.pipLeft.wire,
            mediaNotification = report.mediaNotification.wire,
            closedVia = report.closedVia,
            cleanupDetail = report.wireDetail(),
            mediaCleanupFailed = report.failed,
        )
    }

    private suspend fun guardedRun(
        run: Run,
        item: ScenarioQueueBuilder.QueueItem,
        ctx: RunContext,
        timeoutMs: Long,
    ): ScenarioResult = coroutineScope {
        fun outcome(status: ScenarioRunStatus, error: String) = ScenarioResult(
            scenarioId = item.scenario.id,
            categoryId = item.categoryId,
            packageName = item.packageName,
            appLabel = item.appLabel,
            status = status,
            error = error,
        )
        val job = async {
            withTimeoutOrNull(timeoutMs) { executeScenario(item, ctx) }
                ?: outcome(ScenarioRunStatus.FAILED, "timeout")
        }
        run.current = job
        if (ctx.isStopRequested()) job.cancel()
        try {
            val result = job.await()
            if (!ctx.isCleanup && run.stopStatus != null && result.status != ScenarioRunStatus.PASSED) {
                result.copy(status = ScenarioRunStatus.SKIPPED, error = run.stopReason ?: "stopped")
            } else {
                result
            }
        } catch (ce: CancellationException) {
            if (ctx.isStopRequested()) {
                outcome(ScenarioRunStatus.SKIPPED, run.stopReason ?: "stopped")
            } else {
                throw ce
            }
        } catch (t: Throwable) {
            VoxDebugLog.e(TAG, "scenario ${item.scenario.id} failed: ${t.stackTraceToString()}")
            outcome(ScenarioRunStatus.FAILED, "executor_error")
        } finally {
            run.current = null
        }
    }

    private suspend fun askUser(run: Run, summary: String): Boolean {
        val answer = CompletableDeferred<Boolean>()
        synchronized(lock) {
            if (run.stopStatus != null) return false
            run.answer = answer
            _state.value = _state.value.copy(agentConfirmation = summary, focusRequested = true)
            hideOverlay()
        }
        guarded("confirm_return") { returnToList() }
        return try {
            withTimeoutOrNull(CONFIRM_TIMEOUT_MS) { answer.await() } ?: false
        } finally {
            run.answer = null
            update { it.copy(agentConfirmation = null) }
            keepOverlay()
        }
    }

    private fun record(run: Run, item: ScenarioQueueBuilder.QueueItem, result: ScenarioResult) {
        val def = item.scenario.definition
        val index = run.results.size
        var stored = result
        val kind = def.artifact
        if (kind != null) {
            val existing = run.pending.firstOrNull {
                it.kind == kind && it.owner.packageName.equals(item.packageName, ignoreCase = true)
            }
            val retryClockStop = existing != null && existing.cleanup.id == def.id &&
                def.id in CLOCK_STOPS && result.status != ScenarioRunStatus.PASSED
            if (existing != null && existing.cleanup.id == def.id && result.error != PREREQUISITE_FAILED &&
                !retryClockStop
            ) {
                // The queued cleanup step itself ran; do not run it twice.
                run.pending.remove(existing)
                applyCleanup(run, existing, result)
            } else if (existing == null) {
                val cleanupDef = def.cleanupScenarioId?.let(resolveCleanup)
                if (cleanupDef != null && run.artifacts.get(item.packageName, kind) != null) {
                    run.pending += PendingCleanup(item, cleanupDef, kind, index)
                    stored = result.copy(cleanupStatus = ScenarioCleanupStatus.PENDING)
                }
            }
        }
        run.results += ScenarioProfileReport.stamp(stored, deviceProfile)
        if (mediaCleanup != null && item.packageName.isNotBlank() && result.error != PREREQUISITE_FAILED) {
            run.openApps += index
        }
        update { it.copy(results = run.results.toList()) }
    }

    /** Closes each tested package once, after its artifact cleanup reopened it. */
    private fun closeOpenApps(run: Run, final: Boolean) {
        val runner = mediaCleanup ?: return
        val groups = run.openApps.groupBy { run.results[it].packageName.orEmpty().lowercase() }
        for ((pkg, indexes) in groups) {
            if (!final && run.pending.any { it.owner.packageName.equals(pkg, ignoreCase = true) }) continue
            run.openApps.removeAll(indexes.toSet())
            val owner = run.results[indexes.first()]
            val report = if (VoxBuiltInApps.isVoxPackage(owner.packageName)) {
                MediaCleanupReport.skipped(RecentsDismissPolicy.REASON_VOX_SKIPPED)
            } else if (run.cleanupAborted || !isA11yAlive()) {
                MediaCleanupReport(
                    appClosed = MediaTriState.NO,
                    detail = "close_aborted",
                    failed = true,
                )
            } else {
                run.cleaning = true
                try {
                    runner.closeApp(owner.packageName.orEmpty(), owner.appLabel, quick = run.stopStatus != null)
                } catch (t: Throwable) {
                    VoxDebugLog.e(TAG, "app close threw: ${t.stackTraceToString()}")
                    MediaCleanupReport(appClosed = MediaTriState.NO, detail = "close_exception", failed = true)
                } finally {
                    run.cleaning = false
                }
            }
            for (i in indexes) {
                val r = run.results[i]
                val closeDetail = report.detail.split(',').filter { it.isNotBlank() }
                val earlier = r.cleanupDetail.orEmpty().split(',')
                    .filter { it.isNotBlank() && !it.startsWith("closed_via=") }
                run.results[i] = r.copy(
                    appClosed = report.appClosed.wire,
                    closedVia = report.closedVia,
                    cleanupDetail = (closeDetail + earlier).distinct().joinToString(",").take(120),
                    mediaCleanupFailed = r.mediaCleanupFailed || report.failed,
                )
            }
        }
        update { it.copy(results = run.results.toList()) }
    }

    private suspend fun cleanupFinishedGroups(run: Run, index: Int) {
        val remaining = run.queue.items.drop(index + 1)
        for (pending in run.pending.toList()) {
            val usedLater = remaining.any {
                it.packageName.equals(pending.owner.packageName, ignoreCase = true) &&
                    it.scenario.definition.artifact == pending.kind
            }
            if (!usedLater || run.stopStatus != null) cleanup(run, pending)
        }
    }

    private suspend fun cleanup(run: Run, pending: PendingCleanup) {
        run.pending.remove(pending)
        if (run.artifacts.get(pending.owner.packageName, pending.kind) == null) {
            setCleanup(run, pending, ScenarioCleanupStatus.PASSED, null)
            return
        }
        if (run.cleanupAborted || !isA11yAlive()) {
            setCleanup(run, pending, ScenarioCleanupStatus.SKIPPED, pending.kind.wire)
            return
        }
        run.cleaning = true
        update { it.copy(cleaningUp = true) }
        val item = pending.owner.copy(scenario = Scenario(pending.cleanup, enabled = true))
        val ctx = RunContext(
            artifacts = run.artifacts,
            isStopRequested = { run.cleanupAborted },
            localeIsRu = run.localeIsRu,
            isCleanup = true,
        )
        val result = try {
            guardedRun(run, item, ctx, cleanupTimeoutMs)
        } finally {
            run.cleaning = false
            update { it.copy(cleaningUp = false) }
        }
        applyCleanup(run, pending, result)
    }

    private fun applyCleanup(run: Run, pending: PendingCleanup, result: ScenarioResult) {
        val status = when (result.status) {
            ScenarioRunStatus.PASSED -> ScenarioCleanupStatus.PASSED
            ScenarioRunStatus.FAILED -> ScenarioCleanupStatus.FAILED
            ScenarioRunStatus.SKIPPED, ScenarioRunStatus.UNSUPPORTED -> ScenarioCleanupStatus.SKIPPED
        }
        if (status == ScenarioCleanupStatus.PASSED) {
            run.artifacts.remove(pending.owner.packageName, pending.kind)
            setCleanup(run, pending, status, null)
        } else {
            setCleanup(run, pending, status, pending.kind.wire)
        }
    }

    private fun setCleanup(
        run: Run,
        pending: PendingCleanup,
        status: ScenarioCleanupStatus,
        leftover: String?,
    ) {
        val owner = run.results[pending.resultIndex]
        run.results[pending.resultIndex] = owner.copy(cleanupStatus = status, leftover = leftover)
        update { it.copy(results = run.results.toList()) }
    }

    private fun finish(run: Run) {
        hideOverlay()
        val summary = ScenarioBatchSummary(
            batchStatus = run.stopStatus ?: ScenarioBatchSummary.aggregateStatus(run.results, run.appsLeftOpen),
            results = run.results.toList(),
            startedAtMs = run.startedAt,
            finishedAtMs = clockMs(),
            skipped = run.queue.skips.map {
                ScenarioBatchSkipped(
                    scenarioId = it.scenarioId,
                    categoryId = it.categoryId,
                    packageName = it.packageName,
                    reason = it.reason.name.lowercase(),
                )
            },
            deviceProfile = deviceProfile.wire,
            appsLeftOpen = run.appsLeftOpen,
        )
        val file = try {
            writeSummaryFile(summary)
        } catch (t: Throwable) {
            VoxDebugLog.e(TAG, "summary export failed: ${t.stackTraceToString()}")
            null
        }
        val banner = ScenarioBatchCopy.doneBanner(summary, run.localeIsRu)
        synchronized(lock) {
            if (active === run) active = null
            _state.value = State(
                running = false,
                batchStatus = summary.batchStatus,
                queue = run.queue.items,
                currentIndex = run.results.size,
                total = run.queue.items.size,
                results = run.results.toList(),
                summary = summary,
                summaryFile = file,
                completionBanner = banner,
                focusRequested = true,
            )
        }
        VoxDebugLog.i(TAG, "finished status=${summary.batchStatus} results=${run.results.size}")
        if (summary.batchStatus == ScenarioBatchStatus.INTERRUPTED ||
            run.stopReason == "user_intervention"
        ) {
            releaseSpeech(0L)
            return
        }
        guarded("return") { returnToList() }
        val mediaWarn = summary.results.any { it.mediaCleanupFailed }
        if (run.stopReason != "overlay_stop" || summary.results.any { it.leftover != null }) {
            guarded("speak") { speak(banner) }
            if (mediaWarn) {
                guarded("speak_media") {
                    speak(MediaCleanupCopy.cleanupFailedWarning(run.localeIsRu))
                }
            }
            releaseSpeech(FINAL_SPEECH_MS)
        } else {
            if (mediaWarn) {
                guarded("speak_media") {
                    speak(MediaCleanupCopy.cleanupFailedWarning(run.localeIsRu))
                }
            }
            releaseSpeech(0L)
        }
    }

    private inline fun update(block: (State) -> State) {
        synchronized(lock) { _state.value = block(_state.value) }
    }

    private inline fun guarded(what: String, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            VoxDebugLog.e(TAG, "$what failed: ${t.stackTraceToString()}")
        }
    }

    /** Dismisses Recents cards of every package this batch opened. */
    private fun finalSweep(run: Run): List<String> {
        val runner = mediaCleanup ?: return emptyList()
        val seen = runner.stopWindowTracking()
        val unclosed = run.results.filter { it.appClosed == MediaTriState.NO.wire }
            .mapNotNull { it.packageName }.distinct()
        if (run.cleanupAborted || !isA11yAlive()) return unclosed
        val packages = linkedMapOf<String, String?>()
        for (r in run.results) {
            val pkg = r.packageName?.takeIf { it.isNotBlank() } ?: continue
            packages.putIfAbsent(pkg, r.appLabel)
        }
        for (pkg in seen) packages.putIfAbsent(pkg, null)
        packages.keys.removeAll { VoxBuiltInApps.isVoxPackage(it) }
        run.cleaning = true
        val left = try {
            runner.sweep(packages)
        } catch (t: Throwable) {
            VoxDebugLog.e(TAG, "final sweep failed: ${t.stackTraceToString()}")
            null
        } finally {
            run.cleaning = false
        }
        return left ?: unclosed
    }

    companion object {
        private const val TAG = "ScenarioBatch"
        private const val CONFIRM_TIMEOUT_MS = 90_000L
        private const val FINAL_SPEECH_MS = 12_000L
        const val PREREQUISITE_FAILED = "prerequisite_failed"
        private val CLOCK_STOPS = setOf(
            "clocks.timer.stop",
            "clocks.stopwatch.stop",
        )
    }
}
