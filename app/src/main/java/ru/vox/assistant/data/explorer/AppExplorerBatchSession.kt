package ru.vox.assistant.data.explorer

import android.content.Context
import java.io.File
import java.util.Locale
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
import ru.vox.assistant.VoxApp
import ru.vox.assistant.data.DeviceDestinations
import ru.vox.assistant.data.actionmemory.AppPackageVersions
import ru.vox.assistant.data.defaultapps.DefaultAppCategory
import ru.vox.assistant.data.defaultapps.DefaultAppSelection
import ru.vox.assistant.data.defaultapps.DefaultAppsStore
import ru.vox.assistant.data.mediacleanup.MediaCleanupCopy
import ru.vox.assistant.data.mediacleanup.MediaCleanupReport
import ru.vox.assistant.data.mediacleanup.MediaCleanupRunner
import ru.vox.assistant.data.mediacleanup.MediaCleanupSnapshot
import ru.vox.assistant.device.AppLauncher
import ru.vox.assistant.device.InstalledAppsCatalog
import ru.vox.assistant.i18n.AppLocaleController
import ru.vox.assistant.i18n.EffectiveAppLanguage
import ru.vox.core.debug.VoxDebugLog
import ru.vox.feature.a11y.OverlayHighlightState
import ru.vox.feature.a11y.VoxAccessibilityService
import ru.vox.feature.a11y.VoxActionMarker
import ru.vox.feature.a11y.explorer.AppExplorerEngine
import ru.vox.feature.a11y.explorer.AppUiMapDraft
import ru.vox.feature.a11y.explorer.ExplorationStatus
import ru.vox.feature.a11y.explorer.ExplorerConfig
import ru.vox.feature.a11y.explorer.ExplorerProgress
import ru.vox.feature.a11y.explorer.ExplorerStatusClassifier
import ru.vox.feature.a11y.explorer.ExplorerTreeDriver

/**
 * Sequential read-only exploration of all eligible Vox default apps.
 * Never auto-resumes after cancel / Accessibility death / process kill.
 */
class AppExplorerBatchSession(
    private val store: AppUiMapStore,
    private val scope: CoroutineScope,
    private val buildQueue: () -> ExplorerBatchQueueBuilder.Result,
    private val openApp: (String) -> AppLauncher.LaunchResult,
    private val goHome: () -> Boolean,
    private val isA11yAlive: () -> Boolean,
    private val driverFactory: (targetPackage: String) -> ExplorerTreeDriver,
    private val setOverlay: (OverlayHighlightState) -> Unit,
    private val hideOverlay: () -> Unit,
    private val speak: (String) -> Unit,
    private val returnToExplorerList: (banner: String) -> Unit,
    private val writeSummaryFile: (ExplorerBatchSummary) -> File?,
    private val versionCodeOf: (String) -> Long = { 0L },
    private val versionNameOf: (String) -> String = { "" },
    private val localeIsRu: () -> Boolean = {
        Locale.getDefault().language.startsWith("ru", ignoreCase = true)
    },
    private val launchDispatcher: CoroutineContext = Dispatchers.Main,
    private val exploreDispatcher: CoroutineContext = Dispatchers.IO,
    private val explorerConfig: () -> ExplorerConfig = { ExplorerConfig() },
    private val betweenAppDelayMs: Long = 600L,
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val releaseSpeech: (afterMs: Long) -> Unit = {},
    private val summaryStore: ExplorerBatchSummaryStore? = null,
    private val mediaCleanup: MediaCleanupRunner? = null,
) {
    data class State(
        val running: Boolean = false,
        val batchStatus: ExplorerBatchStatus = ExplorerBatchStatus.IDLE,
        val queue: List<ExplorerBatchQueueBuilder.QueueItem> = emptyList(),
        val currentIndex: Int = 0,
        val total: Int = 0,
        val currentLabel: String? = null,
        val progress: ExplorerProgress? = null,
        val results: List<ExplorerBatchAppResult> = emptyList(),
        val summary: ExplorerBatchSummary? = null,
        val summaryFile: File? = null,
        val estimatedDurationMs: Long = 0L,
        val error: String? = null,
        val completionBanner: String? = null,
    )

    private class Run(val queue: ExplorerBatchQueueBuilder.Result, val startedAt: Long) {
        val results = mutableListOf<ExplorerBatchAppResult>()
        val stopSignal = CompletableDeferred<Unit>()

        @Volatile var stopStatus: ExplorerBatchStatus? = null

        @Volatile var stopReason: String? = null

        @Volatile var engine: AppExplorerEngine? = null
        var current: ExplorerBatchQueueBuilder.QueueItem? = null
        var currentStartedAt: Long = 0L
        var currentProgress: ExplorerProgress? = null
    }

    private val lock = Any()
    private var active: Run? = null

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    init {
        summaryStore?.recover()?.let { recovered ->
            _state.value = State(
                batchStatus = recovered.batchStatus,
                currentIndex = recovered.exploredCount,
                total = recovered.totalApps,
                results = recovered.results,
                summary = recovered,
                summaryFile = export(recovered),
                completionBanner = if (recovered.batchStatus == ExplorerBatchStatus.INTERRUPTED) {
                    ExplorerBatchCopy.batchDoneTts(recovered, localeIsRu())
                } else {
                    null
                },
            )
        }
    }

    fun isRunning(): Boolean = _state.value.running

    fun previewQueue(): ExplorerBatchQueueBuilder.Result = buildQueue().also { queue ->
        if (queue.items.isEmpty()) logSkips(queue)
    }

    private fun logSkips(queue: ExplorerBatchQueueBuilder.Result) {
        for (skip in queue.skips) {
            VoxDebugLog.i(
                TAG,
                "batch skip category=${skip.categoryId} pkg=${skip.packageName} " +
                    "reason=${skip.reason} detail=${skip.detail}",
            )
        }
    }

    fun clearCompletionBanner() {
        synchronized(lock) { _state.value = _state.value.copy(completionBanner = null) }
    }

    fun start(confirmed: ExplorerBatchQueueBuilder.Result? = null) {
        val queue = confirmed ?: buildQueue()
        logSkips(queue)
        val run: Run
        synchronized(lock) {
            if (active != null) {
                VoxDebugLog.w(TAG, "start ignored — batch already running")
                return
            }
            if (queue.items.isEmpty()) {
                _state.value = _state.value.copy(
                    error = ExplorerBatchCopy.emptyQueueMessage(localeIsRu()),
                )
                return
            }
            run = Run(queue, clockMs())
            active = run
            _state.value = State(
                running = true,
                batchStatus = ExplorerBatchStatus.RUNNING,
                queue = queue.items,
                total = queue.count,
                estimatedDurationMs = queue.estimatedDurationMs,
            )
            summaryStore?.save(snapshot(run, ExplorerBatchStatus.RUNNING))
        }
        scope.launch { execute(run) }
    }

    fun stop(reason: String = "user_stop") = requestStop(ExplorerBatchStatus.CANCELLED, reason)

    /** Accessibility death / process teardown — no auto-resume. */
    fun interrupt(reason: String = "a11y_dead") =
        requestStop(ExplorerBatchStatus.INTERRUPTED, reason)

    private fun requestStop(status: ExplorerBatchStatus, reason: String) {
        synchronized(lock) {
            val run = active ?: return
            if (run.stopStatus != null) return
            run.stopReason = reason
            run.stopStatus = status
            run.engine?.cancel(reason)
            run.stopSignal.complete(Unit)
            hideOverlay()
            releaseSpeech(0L)
            // Persist right away so a kill during wind-down still leaves the partial summary.
            val partial = snapshot(run, status)
            summaryStore?.save(partial)
            _state.value = _state.value.copy(
                running = false,
                batchStatus = status,
                results = partial.results,
                summary = partial,
                summaryFile = export(partial),
                progress = _state.value.progress?.copy(message = reason),
            )
            VoxDebugLog.i(TAG, "batch stop status=$status reason=$reason")
        }
    }

    private suspend fun execute(run: Run) {
        val ru = localeIsRu()
        try {
            for ((index, item) in run.queue.items.withIndex()) {
                if (checkStop(run)) break
                val indexOne = index + 1
                val overlayLabel = ExplorerBatchCopy.overlayLabel(
                    indexOneBased = indexOne,
                    total = run.queue.count,
                    appLabel = item.appLabel,
                    localeIsRu = ru,
                )
                // Neutral state before every app.
                withContext(launchDispatcher) {
                    if (run.stopStatus == null) goHome()
                }
                if (betweenAppDelayMs > 0L) {
                    withTimeoutOrNull(betweenAppDelayMs) { run.stopSignal.await() }
                }
                if (checkStop(run)) break
                if (!beginApp(run, item, indexOne, overlayLabel)) break
                synchronized(lock) {
                    if (run.stopStatus == null) {
                        speak(
                            ExplorerBatchCopy.progressTts(
                                indexOneBased = indexOne,
                                total = run.queue.count,
                                appLabel = item.appLabel,
                                localeIsRu = ru,
                            ),
                        )
                    }
                }

                val result = exploreOne(run, item, overlayLabel)
                synchronized(lock) {
                    val duration = (clockMs() - run.currentStartedAt).coerceAtLeast(0L)
                    run.results += result.copy(durationMs = duration)
                    run.current = null
                    run.currentProgress = null
                    if (run.stopStatus == null) {
                        summaryStore?.save(snapshot(run, ExplorerBatchStatus.RUNNING))
                        _state.value = _state.value.copy(results = run.results.toList())
                    }
                }
                if (checkStop(run)) break
            }
        } catch (t: Throwable) {
            if (t !is CancellationException) {
                VoxDebugLog.e(TAG, "batch failed: ${t.stackTraceToString()}")
            }
            requestStop(ExplorerBatchStatus.INTERRUPTED, "batch_error")
        } finally {
            finish(run, ru)
        }
    }

    private fun checkStop(run: Run): Boolean {
        if (run.stopStatus == null && !isA11yAlive()) {
            interrupt("a11y_dead")
        }
        return run.stopStatus != null
    }

    private fun beginApp(
        run: Run,
        item: ExplorerBatchQueueBuilder.QueueItem,
        indexOne: Int,
        overlayLabel: String,
    ): Boolean = synchronized(lock) {
        if (run.stopStatus != null) return false
        val progress = ExplorerProgress(0, 0, item.appLabel, "launching")
        run.current = item
        run.currentStartedAt = clockMs()
        run.currentProgress = progress
        _state.value = _state.value.copy(
            currentIndex = indexOne,
            currentLabel = item.appLabel,
            progress = progress,
        )
        summaryStore?.save(snapshot(run, ExplorerBatchStatus.RUNNING))
        setOverlay(OverlayHighlightState(visible = true, paused = false, label = overlayLabel))
        true
    }

    private fun finish(run: Run, ru: Boolean) {
        val summary: ExplorerBatchSummary
        val banner: String
        val stopReason: String?
        synchronized(lock) {
            run.engine = null
            hideOverlay()
            stopReason = run.stopReason
            summary = snapshot(run, run.stopStatus ?: ExplorerBatchStatus.COMPLETED)
            summaryStore?.save(summary)
            banner = ExplorerBatchCopy.batchDoneTts(summary, ru)
            _state.value = State(
                running = false,
                batchStatus = summary.batchStatus,
                queue = run.queue.items,
                currentIndex = summary.exploredCount,
                total = run.queue.count,
                results = summary.results,
                summary = summary,
                summaryFile = export(summary),
                estimatedDurationMs = run.queue.estimatedDurationMs,
                completionBanner = banner,
            )
            active = null
        }
        VoxDebugLog.i(
            TAG,
            "batch done status=${summary.batchStatus} explored=${summary.exploredCount}/${run.queue.count}",
        )
        // Leave the user where they are after a takeover or Accessibility loss.
        if (summary.batchStatus == ExplorerBatchStatus.INTERRUPTED ||
            stopReason == "user_intervention"
        ) {
            releaseSpeech(0L)
            return
        }
        guarded("return") { returnToExplorerList(banner) }
        val cleanupWarn = summary.results.any { it.cleanupFailed }
        if (stopReason == "overlay_stop") {
            // The overlay Stop path already speaks «Остановлено».
            if (cleanupWarn) {
                guarded("speak_cleanup") {
                    speak(MediaCleanupCopy.cleanupFailedWarning(localeIsRu()))
                }
            }
            releaseSpeech(0L)
        } else {
            guarded("speak") { speak(banner) }
            if (cleanupWarn) {
                guarded("speak_cleanup") {
                    speak(MediaCleanupCopy.cleanupFailedWarning(localeIsRu()))
                }
            }
            releaseSpeech(FINAL_SPEECH_MS)
        }
    }

    private fun snapshot(run: Run, status: ExplorerBatchStatus): ExplorerBatchSummary {
        val results = run.results.toMutableList()
        run.current?.let { item ->
            val interrupted = status == ExplorerBatchStatus.INTERRUPTED ||
                status == ExplorerBatchStatus.RUNNING
            results += ExplorerBatchAppResult(
                packageName = item.packageName,
                appLabel = item.appLabel,
                categoryId = item.categoryId,
                status = if (interrupted) {
                    ExplorerBatchAppStatus.INTERRUPTED
                } else {
                    ExplorerBatchAppStatus.CANCELLED
                },
                stepsTaken = run.currentProgress?.stepsTaken ?: 0,
                screensFound = run.currentProgress?.screensFound ?: 0,
                durationMs = (clockMs() - run.currentStartedAt).coerceAtLeast(0L),
                detail = run.stopReason ?: "process_killed",
            )
        }
        val resolvedStatus = when (status) {
            ExplorerBatchStatus.RUNNING,
            ExplorerBatchStatus.CANCELLED,
            ExplorerBatchStatus.INTERRUPTED,
            ExplorerBatchStatus.IDLE,
            -> status
            ExplorerBatchStatus.COMPLETED,
            ExplorerBatchStatus.COMPLETED_WITH_ERRORS,
            -> ExplorerBatchSummary.aggregateStatus(results)
        }
        val skipped = run.queue.skips.map { skip ->
            ExplorerBatchSkippedApp(
                categoryId = skip.categoryId,
                packageName = skip.packageName,
                reason = ExplorerBatchSummary.skipReasonWire(skip.reason),
            )
        }
        return ExplorerBatchSummary(
            batchStatus = resolvedStatus,
            results = results,
            startedAtMs = run.startedAt,
            finishedAtMs = clockMs(),
            skippedCount = skipped.size,
            totalApps = run.queue.count,
            skipped = skipped,
            statusCounts = ExplorerBatchSummary.countStatuses(results),
        )
    }

    private suspend fun exploreOne(
        run: Run,
        item: ExplorerBatchQueueBuilder.QueueItem,
        overlayLabel: String,
    ): ExplorerBatchAppResult {
        fun failed(detail: String, cleanup: MediaCleanupReport? = null) = ExplorerBatchAppResult(
            packageName = item.packageName,
            appLabel = item.appLabel,
            categoryId = item.categoryId,
            status = when (run.stopStatus) {
                ExplorerBatchStatus.CANCELLED -> ExplorerBatchAppStatus.CANCELLED
                ExplorerBatchStatus.INTERRUPTED -> ExplorerBatchAppStatus.INTERRUPTED
                else -> ExplorerBatchAppStatus.FAILED
            },
            detail = run.stopReason ?: detail,
        ).withCleanup(cleanup)

        val before = mediaCleanup?.snapshotBefore() ?: MediaCleanupSnapshot.EMPTY
        val launch = withContext(launchDispatcher) {
            if (run.stopStatus != null) {
                AppLauncher.LaunchResult(false, "stopped")
            } else {
                openApp(item.packageName)
            }
        }
        if (checkStop(run)) {
            return failed(
                "stopped",
                runMediaCleanup(item.packageName, before, quick = true, appLabel = item.appLabel),
            )
        }
        if (!launch.ok) {
            VoxDebugLog.w(TAG, "batch launch failed pkg=${item.packageName}: ${launch.message}")
            return failed(
                "launch_failed",
                runMediaCleanup(item.packageName, before, quick = true, closeApp = false),
            )
        }
        val versionCode = versionCodeOf(item.packageName)
        val versionName = versionNameOf(item.packageName)
        val driver = ExplorerBatchDriver(
            delegate = driverFactory(item.packageName),
            stopReason = {
                if (run.stopStatus == null && !isA11yAlive()) interrupt("a11y_dead")
                run.stopReason
            },
        )
        val config = explorerConfig()
        val engine = AppExplorerEngine(driver = driver, config = config, clockMs = clockMs)
        driver.engine = engine
        run.engine = engine
        val engineStartedAt = clockMs()
        var draft: AppUiMapDraft? = null
        var exploreError: String? = null
        try {
            draft = withContext(exploreDispatcher) {
                engine.explore(
                    packageName = item.packageName,
                    appLabel = item.appLabel.ifBlank { launch.packageName ?: item.packageName },
                    appVersionCode = versionCode,
                    appVersionName = versionName,
                    onProgress = { progress ->
                        synchronized(lock) {
                            if (run.stopStatus != null) {
                                engine.cancel(run.stopReason ?: "user_stop")
                                return@explore
                            }
                            run.currentProgress = progress
                            _state.value = _state.value.copy(progress = progress)
                            setOverlay(
                                OverlayHighlightState(
                                    visible = true,
                                    paused = false,
                                    label = overlayLabel,
                                    left = progress.highlightLeft,
                                    top = progress.highlightTop,
                                    right = progress.highlightRight,
                                    bottom = progress.highlightBottom,
                                ),
                            )
                        }
                    },
                )
            }
        } catch (t: Throwable) {
            if (t is CancellationException) throw t
            VoxDebugLog.e(
                TAG,
                "batch explore error pkg=${item.packageName}: ${t.stackTraceToString()}",
            )
            exploreError = "explore_error"
        } finally {
            run.engine = null
        }
        val quick = run.stopStatus != null
        val cleanup =
            runMediaCleanup(item.packageName, before, quick = quick, appLabel = item.appLabel)
        if (exploreError != null) return failed(exploreError, cleanup)
        val explored = draft ?: return failed("explore_error", cleanup)
        checkStop(run)
        val timedOut = explored.cancelReason == ExplorerStatusClassifier.REASON_TIME_BUDGET ||
            (
                explored.status == ExplorationStatus.BUDGET_REACHED &&
                    clockMs() - engineStartedAt >= config.timeoutMs
                )
        val stalled = driver.stall != null ||
            explored.cancelReason == ExplorerBatchDriver.STALL_REASON
        val status = mapAppStatus(explored, run.stopStatus, timedOut, stalled)
        // A stopped run with no screens must not wipe an earlier map of this app.
        if (run.stopStatus == null || explored.screens.isNotEmpty()) {
            store.upsert(AppUiMap.fromDraft(explored))
        }
        return ExplorerBatchAppResult(
            packageName = explored.packageName,
            appLabel = explored.appLabel,
            categoryId = item.categoryId,
            status = status,
            stepsTaken = explored.stepsTaken,
            recoverySteps = explored.recoverySteps,
            screensFound = explored.screens.size,
            recipesFound = explored.screens.sumOf { it.transitions.size },
            detail = when {
                run.stopReason != null -> run.stopReason
                stalled -> ExplorerBatchDriver.STALL_REASON
                timedOut -> ExplorerStatusClassifier.REASON_TIME_BUDGET
                else -> explored.cancelReason
            },
            settleAvgMs = explored.settleAvgMs,
            recoveries = explored.recoveries,
        ).withCleanup(cleanup)
    }

    private fun runMediaCleanup(
        packageName: String,
        before: MediaCleanupSnapshot,
        quick: Boolean,
        appLabel: String? = null,
        closeApp: Boolean = true,
    ): MediaCleanupReport? {
        val runner = mediaCleanup ?: return null
        return try {
            runner.cleanup(
                packageName,
                before,
                quick = quick,
                closeApp = closeApp,
                appLabel = appLabel,
            )
        } catch (t: Throwable) {
            VoxDebugLog.e(TAG, "media cleanup failed: ${t.stackTraceToString()}")
            MediaCleanupReport(
                detail = "cleanup_exception",
                failed = true,
            )
        }
    }

    private fun ExplorerBatchAppResult.withCleanup(
        cleanup: MediaCleanupReport?,
    ): ExplorerBatchAppResult {
        if (cleanup == null) return this
        return copy(
            mediaPaused = cleanup.mediaPaused.wire,
            appClosed = cleanup.appClosed.wire,
            pipLeft = cleanup.pipLeft.wire,
            mediaNotification = cleanup.mediaNotification.wire,
            closedVia = cleanup.closedVia,
            cleanupDetail = cleanup.wireDetail(),
            cleanupFailed = cleanup.failed,
        )
    }

    private fun mapAppStatus(
        draft: AppUiMapDraft,
        stopStatus: ExplorerBatchStatus?,
        timedOut: Boolean,
        stalled: Boolean,
    ): ExplorerBatchAppStatus = when {
        stopStatus == ExplorerBatchStatus.CANCELLED -> ExplorerBatchAppStatus.CANCELLED
        stopStatus == ExplorerBatchStatus.INTERRUPTED -> ExplorerBatchAppStatus.INTERRUPTED
        stalled -> ExplorerBatchAppStatus.FAILED
        timedOut -> ExplorerBatchAppStatus.BUDGET_REACHED
        draft.status == ExplorationStatus.COMPLETED -> ExplorerBatchAppStatus.COMPLETED
        draft.status == ExplorationStatus.BUDGET_REACHED -> ExplorerBatchAppStatus.BUDGET_REACHED
        draft.status == ExplorationStatus.LOST_APP -> ExplorerBatchAppStatus.LOST_APP
        draft.status == ExplorationStatus.NOTHING_TO_EXPLORE ->
            ExplorerBatchAppStatus.NOTHING_TO_EXPLORE
        @Suppress("DEPRECATION")
        draft.status
            == ExplorationStatus.PARTIAL -> ExplorerBatchAppStatus.BUDGET_REACHED
        else -> ExplorerBatchAppStatus.FAILED
    }

    private fun export(summary: ExplorerBatchSummary): File? = try {
        writeSummaryFile(summary)
    } catch (t: Throwable) {
        VoxDebugLog.e(TAG, "summary export failed: ${t.stackTraceToString()}")
        null
    }

    private inline fun guarded(what: String, block: () -> Unit) {
        try {
            block()
        } catch (t: Throwable) {
            VoxDebugLog.e(TAG, "$what failed: ${t.stackTraceToString()}")
        }
    }

    companion object {
        private const val TAG = "AppExplorerBatch"
        private const val FINAL_SPEECH_MS = 6_000L
        private const val LAUNCH_GRACE_MS = 3_000L

        private fun buildDeviceQueue(
            appContext: Context,
            defaultAppsStore: DefaultAppsStore,
        ): ExplorerBatchQueueBuilder.Result {
            val launchable = InstalledAppsCatalog.fromContext(appContext)
                .installedPackageNames()
            val selections = linkedMapOf<DefaultAppCategory, DefaultAppSelection?>()
            for (category in DefaultAppCategory.entries) {
                selections[category] = defaultAppsStore.get(category)
            }
            return ExplorerBatchQueueBuilder.build(
                selections = selections,
                isInstalled = { pkg ->
                    pkg.lowercase(Locale.US) in launchable ||
                        AppPackageVersions.installedVersionCodeOrNull(appContext, pkg) !=
                        null
                },
                isLaunchable = { pkg -> pkg.lowercase(Locale.US) in launchable },
            )
        }

        fun create(
            appContext: Context,
            destinations: DeviceDestinations,
            store: AppUiMapStore,
            defaultAppsStore: DefaultAppsStore,
            scope: CoroutineScope,
        ): AppExplorerBatchSession {
            val localeIsRu = {
                val app = appContext.applicationContext as? VoxApp
                if (app != null && app.hasLanguagePreferences()) {
                    AppLocaleController.resolveEffective(
                        app.languagePreferences.load(),
                        AppLocaleController.deviceLocale(appContext),
                    ) == EffectiveAppLanguage.RU
                } else {
                    Locale.getDefault().language.startsWith("ru", ignoreCase = true)
                }
            }
            val speaker = ExplorerBatchSpeaker(appContext, localeIsRu)
            val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())
            return AppExplorerBatchSession(
                store = store,
                scope = scope,
                buildQueue = { buildDeviceQueue(appContext, defaultAppsStore) },
                openApp = { pkg ->
                    val result = AppLauncher.open(appContext, pkg)
                    // Cold starts can emit text-change events well after the launch call.
                    VoxActionMarker.markVoxAction(durationMs = LAUNCH_GRACE_MS)
                    result
                },
                goHome = { VoxAccessibilityService.instance?.performGlobalHome() ?: false },
                isA11yAlive = { VoxAccessibilityService.instance != null },
                driverFactory = { pkg ->
                    AccessibilityExplorerDriver(appContext = appContext, targetPackage = pkg)
                },
                setOverlay = { state -> VoxAccessibilityService.instance?.updateHighlight(state) },
                hideOverlay = {
                    VoxAccessibilityService.instance?.hideHighlightImmediate()
                    // Highlight renders are queued, so hide again behind any already posted.
                    mainHandler.post { VoxAccessibilityService.instance?.hideHighlightImmediate() }
                },
                speak = speaker::speak,
                returnToExplorerList = { banner ->
                    destinations.explorer(banner)
                },
                writeSummaryFile = { summary ->
                    ExplorerBatchReportExporter.write(
                        appContext.cacheDir,
                        summary,
                        localeIsRu = localeIsRu(),
                    )
                },
                versionCodeOf = { pkg -> AppPackageVersions.versionCode(appContext, pkg) },
                versionNameOf = { pkg -> AppPackageVersions.versionName(appContext, pkg) },
                localeIsRu = localeIsRu,
                releaseSpeech = speaker::release,
                summaryStore = ExplorerBatchSummaryStore(
                    File(appContext.filesDir, ExplorerBatchSummaryStore.FILE_NAME),
                ),
                explorerConfig = {
                    val steps = ExplorerStepBudgetStore(appContext).getMaxSteps()
                    ExplorerConfig(maxSteps = steps)
                },
                mediaCleanup = MediaCleanupRunner.forDevice(appContext),
            )
        }
    }
}
