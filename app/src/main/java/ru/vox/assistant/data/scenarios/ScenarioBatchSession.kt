package ru.vox.assistant.data.scenarios

import java.io.File
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import ru.vox.core.debug.VoxDebugLog

/**
 * Sequential scenario runner. Inject [executeScenario] for tests / agent bridge.
 */
class ScenarioBatchSession(
    private val scope: CoroutineScope,
    private val buildQueue: () -> ScenarioQueueBuilder.Result,
    private val executeScenario: suspend (ScenarioQueueBuilder.QueueItem, RunContext) -> ScenarioResult,
    private val writeSummaryFile: (ScenarioBatchSummary) -> File?,
    private val speak: (String) -> Unit = {},
    private val returnToList: (banner: String) -> Unit = {},
    private val localeIsRu: () -> Boolean = { true },
    private val launchDispatcher: CoroutineContext = Dispatchers.Main,
    private val workDispatcher: CoroutineContext = Dispatchers.IO,
    private val betweenDelayMs: Long = 400L,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val resolveCleanup: (String) -> ScenarioDefinition? = { id ->
        BuiltinScenarioPacks.all().firstOrNull { it.id == id }
    },
) {
    data class State(
        val running: Boolean = false,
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
    )

    data class RunContext(
        val trackedArtifacts: MutableSet<String>,
        val isStopRequested: () -> Boolean,
        val localeIsRu: Boolean,
    )

    private class Run(
        val queue: ScenarioQueueBuilder.Result,
        val startedAt: Long,
    ) {
        val results = mutableListOf<ScenarioResult>()
        val trackedArtifacts = mutableSetOf<String>()
        val stopSignal = CompletableDeferred<Unit>()

        @Volatile var stopStatus: ScenarioBatchStatus? = null
        @Volatile var stopReason: String? = null
    }

    private val lock = Any()
    private var active: Run? = null

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    fun isRunning(): Boolean = _state.value.running

    fun previewQueue(): ScenarioQueueBuilder.Result = buildQueue()

    fun clearCompletionBanner() {
        synchronized(lock) { _state.value = _state.value.copy(completionBanner = null) }
    }

    /**
     * If the queue needs delete confirmation, sets [State.pendingConfirmation] and returns false.
     * Call again with [confirmed]=true after the user accepts.
     */
    fun start(
        confirmedQueue: ScenarioQueueBuilder.Result? = null,
        userConfirmedDeletes: Boolean = false,
    ): Boolean {
        val queue = confirmedQueue ?: buildQueue()
        val defs = queue.items.map { it.scenario.definition }
        val plan = ScenarioDeleteSafety.artifactPlan(defs)
        if (ScenarioDeleteSafety.requiresConfirmation(defs) && !userConfirmedDeletes) {
            synchronized(lock) {
                _state.value = _state.value.copy(pendingConfirmation = plan)
            }
            return false
        }
        val run: Run
        synchronized(lock) {
            if (active != null) {
                VoxDebugLog.w(TAG, "start ignored — scenarios already running")
                return false
            }
            run = Run(queue, clockMs())
            active = run
            _state.value = State(
                running = true,
                batchStatus = ScenarioBatchStatus.RUNNING,
                queue = queue.items,
                total = queue.items.size,
                estimatedDurationMs = queue.estimatedDurationMs,
                pendingConfirmation = null,
            )
        }
        scope.launch(launchDispatcher) {
            try {
                withContext(workDispatcher) { runQueue(run) }
            } catch (ce: CancellationException) {
                finish(run, ScenarioBatchStatus.CANCELLED, "cancelled")
                throw ce
            } catch (t: Throwable) {
                VoxDebugLog.e(TAG, "batch crash: ${t.stackTraceToString()}")
                finish(run, ScenarioBatchStatus.INTERRUPTED, t.message ?: "crash")
            }
        }
        return true
    }

    fun stop(reason: String = "stop") {
        val run = synchronized(lock) { active } ?: return
        run.stopStatus = ScenarioBatchStatus.CANCELLED
        run.stopReason = reason
        if (!run.stopSignal.isCompleted) run.stopSignal.complete(Unit)
    }

    fun interrupt(reason: String = "interrupt") {
        val run = synchronized(lock) { active } ?: return
        run.stopStatus = ScenarioBatchStatus.INTERRUPTED
        run.stopReason = reason
        if (!run.stopSignal.isCompleted) run.stopSignal.complete(Unit)
    }

    private suspend fun runQueue(run: Run) {
        val localeRu = localeIsRu()
        for ((index, item) in run.queue.items.withIndex()) {
            if (run.stopStatus != null) break
            synchronized(lock) {
                _state.value = _state.value.copy(
                    currentIndex = index + 1,
                    currentLabel = item.scenario.definition.title(localeRu),
                )
            }
            speak(
                if (localeRu) {
                    "Сценарий ${index + 1} из ${run.queue.items.size}: " +
                        item.scenario.definition.titleRu
                } else {
                    "Scenario ${index + 1} of ${run.queue.items.size}: " +
                        item.scenario.definition.titleEn
                },
            )
            val started = clockMs()
            val ctx = RunContext(
                trackedArtifacts = run.trackedArtifacts,
                isStopRequested = { run.stopStatus != null },
                localeIsRu = localeRu,
            )
            val result = try {
                withTimeoutOrNull(180_000L) {
                    executeScenario(item, ctx)
                } ?: ScenarioResult(
                    scenarioId = item.scenario.id,
                    categoryId = item.categoryId,
                    packageName = item.packageName,
                    appLabel = item.appLabel,
                    status = ScenarioRunStatus.FAILED,
                    durationMs = clockMs() - started,
                    error = "timeout",
                )
            } catch (ce: CancellationException) {
                throw ce
            } catch (t: Throwable) {
                ScenarioResult(
                    scenarioId = item.scenario.id,
                    categoryId = item.categoryId,
                    packageName = item.packageName,
                    appLabel = item.appLabel,
                    status = ScenarioRunStatus.FAILED,
                    durationMs = clockMs() - started,
                    error = t.message,
                )
            }

            ScenarioDeleteSafety.trackCreated(
                run.trackedArtifacts,
                item.scenario.definition.createsArtifactLabel,
            )

            val withCleanup = maybeCleanup(item, result, run, ctx)
            run.results += withCleanup
            synchronized(lock) {
                _state.value = _state.value.copy(results = run.results.toList())
            }
            if (run.stopStatus != null) break
            if (betweenDelayMs > 0) {
                withTimeoutOrNull(betweenDelayMs) { run.stopSignal.await() }
            }
        }
        val status = run.stopStatus ?: ScenarioBatchSummary.aggregateStatus(run.results)
        finish(run, status, run.stopReason)
    }

    private suspend fun maybeCleanup(
        item: ScenarioQueueBuilder.QueueItem,
        result: ScenarioResult,
        run: Run,
        ctx: RunContext,
    ): ScenarioResult {
        val cleanupId = item.scenario.definition.cleanupScenarioId ?: return result.copy(
            cleanupStatus = ScenarioCleanupStatus.NOT_NEEDED,
        )
        // Skip cleanup when the main scenario already was the cleanup id or passed cleanly
        // without mutation need — still always attempt after failure / cancel when possible.
        val shouldCleanup = result.status == ScenarioRunStatus.FAILED ||
            result.status == ScenarioRunStatus.PASSED ||
            run.stopStatus != null
        if (!shouldCleanup) {
            return result.copy(cleanupStatus = ScenarioCleanupStatus.NOT_NEEDED)
        }
        val cleanupDef = resolveCleanup(cleanupId) ?: return result.copy(
            cleanupStatus = ScenarioCleanupStatus.SKIPPED,
            error = listOfNotNull(result.error, "cleanup_missing:$cleanupId").joinToString("; "),
        )
        if (run.stopStatus == ScenarioBatchStatus.INTERRUPTED) {
            return result.copy(cleanupStatus = ScenarioCleanupStatus.SKIPPED)
        }
        val deleteLabel = cleanupDef.deletesArtifactLabel
        val decision = ScenarioDeleteSafety.canDeleteArtifact(
            label = deleteLabel,
            trackedLabels = run.trackedArtifacts,
            positivelyIdentified = deleteLabel != null && deleteLabel in run.trackedArtifacts,
        )
        if (decision != ScenarioDeleteSafety.DeleteDecision.ALLOW) {
            return result.copy(
                cleanupStatus = when (decision) {
                    ScenarioDeleteSafety.DeleteDecision.SKIP_UNIDENTIFIED ->
                        ScenarioCleanupStatus.SKIPPED
                    else -> ScenarioCleanupStatus.FAILED
                },
            )
        }
        val cleanupItem = item.copy(
            scenario = Scenario(definition = cleanupDef, enabled = true),
        )
        return try {
            val cleanupResult = executeScenario(cleanupItem, ctx)
            result.copy(
                cleanupStatus = when (cleanupResult.status) {
                    ScenarioRunStatus.PASSED -> ScenarioCleanupStatus.PASSED
                    ScenarioRunStatus.SKIPPED, ScenarioRunStatus.UNSUPPORTED ->
                        ScenarioCleanupStatus.SKIPPED
                    ScenarioRunStatus.FAILED -> ScenarioCleanupStatus.FAILED
                },
            )
        } catch (t: Throwable) {
            VoxDebugLog.e(TAG, "cleanup failed: ${t.stackTraceToString()}")
            result.copy(cleanupStatus = ScenarioCleanupStatus.FAILED)
        }
    }

    private fun finish(run: Run, status: ScenarioBatchStatus, reason: String?) {
        val finishedAt = clockMs()
        val summary = ScenarioBatchSummary(
            batchStatus = status,
            results = run.results.toList(),
            startedAtMs = run.startedAt,
            finishedAtMs = finishedAt,
            skipped = run.queue.skips.map {
                ScenarioBatchSkipped(
                    scenarioId = it.scenarioId,
                    categoryId = it.categoryId,
                    packageName = it.packageName,
                    reason = it.reason.name,
                )
            },
        )
        val file = writeSummaryFile(summary)
        val banner = ScenarioBatchCopy.doneBanner(summary, localeIsRu())
        synchronized(lock) {
            if (active === run) active = null
            _state.value = State(
                running = false,
                batchStatus = status,
                queue = run.queue.items,
                currentIndex = run.results.size,
                total = run.queue.items.size,
                results = run.results.toList(),
                summary = summary,
                summaryFile = file,
                completionBanner = banner,
            )
        }
        VoxDebugLog.i(TAG, "finished status=$status reason=$reason results=${run.results.size}")
        speak(banner)
        returnToList(banner)
    }

    companion object {
        private const val TAG = "ScenarioBatch"
    }
}
