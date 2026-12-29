package ru.vox.assistant.data.explorer

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.tts.TextToSpeech
import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicReference
import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.vox.assistant.MainActivity
import ru.vox.assistant.data.actionmemory.AppPackageVersions
import ru.vox.assistant.data.mediacleanup.AndroidMediaCleanupDevice
import ru.vox.assistant.data.mediacleanup.MediaCleanupCopy
import ru.vox.assistant.data.mediacleanup.MediaCleanupRunner
import ru.vox.assistant.data.mediacleanup.MediaCleanupSnapshot
import ru.vox.assistant.device.AppLauncher
import ru.vox.assistant.ui.navigation.VoxNavigation
import ru.vox.core.debug.VoxDebugLog
import ru.vox.feature.a11y.OverlayHighlightState
import ru.vox.feature.a11y.VoxAccessibilityService
import ru.vox.feature.a11y.explorer.AppExplorerEngine
import ru.vox.feature.a11y.explorer.AppUiMapDraft
import ru.vox.feature.a11y.explorer.ExplorationStatus
import ru.vox.feature.a11y.explorer.ExplorerActionGuard
import ru.vox.feature.a11y.explorer.ExplorerConfig
import ru.vox.feature.a11y.explorer.ExplorerProgress
import ru.vox.feature.a11y.explorer.ExplorerTreeDriver

/**
 * Coordinates launching an app and running a cancellable read-only exploration.
 * Owns explorer overlay lifecycle and return-to-Vox completion handoff.
 */
class AppExplorerSession(
    private val store: AppUiMapStore,
    private val scope: CoroutineScope,
    private val openApp: (String) -> AppLauncher.LaunchResult,
    private val driverFactory: (targetPackage: String) -> ExplorerTreeDriver,
    private val setOverlay: (OverlayHighlightState) -> Unit,
    private val hideOverlay: () -> Unit,
    private val speakCompletion: (String) -> Unit,
    private val returnToExplorerList: (banner: String) -> Unit,
    private val versionCodeOf: (String) -> Long = { 0L },
    private val versionNameOf: (String) -> String = { "" },
    private val localeIsRu: () -> Boolean = {
        Locale.getDefault().language.startsWith("ru", ignoreCase = true)
    },
    private val launchDispatcher: CoroutineContext = Dispatchers.Main,
    private val exploreDispatcher: CoroutineContext = Dispatchers.IO,
    private val explorerConfig: () -> ExplorerConfig = { ExplorerConfig() },
    private val mediaCleanup: MediaCleanupRunner? = null,
) {
    constructor(
        appContext: Context,
        store: AppUiMapStore,
        scope: CoroutineScope,
    ) : this(
        store = store,
        scope = scope,
        openApp = { pkg -> AppLauncher.open(appContext, pkg) },
        driverFactory = { pkg ->
            AccessibilityExplorerDriver(appContext = appContext, targetPackage = pkg)
        },
        setOverlay = { state ->
            VoxAccessibilityService.instance?.updateHighlight(state)
        },
        hideOverlay = {
            VoxAccessibilityService.instance?.hideHighlightImmediate()
        },
        speakCompletion = { text -> speakOneShot(appContext, text) },
        returnToExplorerList = { banner -> launchExplorerList(appContext, banner) },
        versionCodeOf = { pkg -> AppPackageVersions.versionCode(appContext, pkg) },
        versionNameOf = { pkg -> AppPackageVersions.versionName(appContext, pkg) },
        explorerConfig = {
            val steps = ExplorerStepBudgetStore(appContext).getMaxSteps()
            ExplorerConfig(maxSteps = steps)
        },
        mediaCleanup = MediaCleanupRunner(AndroidMediaCleanupDevice(appContext)),
    )

    data class State(
        val running: Boolean = false,
        val packageName: String? = null,
        val appLabel: String? = null,
        val progress: ExplorerProgress? = null,
        val lastResult: AppUiMap? = null,
        val error: String? = null,
        val completionBanner: String? = null,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val engineRef = AtomicReference<AppExplorerEngine?>(null)
    private val runGeneration = AtomicInteger(0)
    private var job: Job? = null

    fun isRunning(): Boolean = _state.value.running

    fun clearCompletionBanner() {
        _state.value = _state.value.copy(completionBanner = null)
    }

    fun start(packageName: String, appLabel: String) {
        val pkg = packageName.trim()
        if (pkg.isEmpty()) return
        val blocked = ExplorerActionGuard.canExplorePackage(pkg)
        if (blocked is ExplorerActionGuard.Decision.Block) {
            _state.value = State(
                running = false,
                packageName = pkg,
                appLabel = appLabel,
                error = blocked.reason,
            )
            return
        }
        val myRun = runGeneration.incrementAndGet()
        stopInternal(reason = "restart", hide = false)
        job = scope.launch {
            val ru = localeIsRu()
            val exploring = ExplorerCompletionCopy.exploringLabel(appLabel, ru)
            _state.value = State(
                running = true,
                packageName = pkg,
                appLabel = appLabel,
                progress = ExplorerProgress(0, 0, appLabel, "launching"),
            )
            setOverlay(
                OverlayHighlightState(
                    visible = true,
                    paused = false,
                    label = exploring,
                ),
            )
            var draft: AppUiMapDraft? = null
            var saved: AppUiMap? = null
            var cleanupFailed = false
            val before = mediaCleanup?.snapshotBefore() ?: MediaCleanupSnapshot.EMPTY
            try {
                val launch = withContext(launchDispatcher) { openApp(pkg) }
                if (!launch.ok) {
                    _state.value = State(
                        running = false,
                        packageName = pkg,
                        appLabel = appLabel,
                        error = launch.message,
                    )
                    return@launch
                }
                val versionCode = versionCodeOf(pkg)
                val versionName = versionNameOf(pkg)
                val driver = driverFactory(pkg)
                val engine = AppExplorerEngine(
                    driver = driver,
                    config = explorerConfig(),
                )
                engineRef.set(engine)
                draft = withContext(exploreDispatcher) {
                    engine.explore(
                        packageName = pkg,
                        appLabel = appLabel.ifBlank { launch.packageName ?: pkg },
                        appVersionCode = versionCode,
                        appVersionName = versionName,
                        onProgress = { progress ->
                            if (myRun != runGeneration.get()) return@explore
                            _state.value = _state.value.copy(
                                running = true,
                                progress = progress,
                            )
                            setOverlay(
                                OverlayHighlightState(
                                    visible = true,
                                    paused = false,
                                    label = exploring,
                                    left = progress.highlightLeft,
                                    top = progress.highlightTop,
                                    right = progress.highlightRight,
                                    bottom = progress.highlightBottom,
                                ),
                            )
                        },
                    )
                }
                engineRef.compareAndSet(engine, null)
                saved = store.upsert(AppUiMap.fromDraft(draft))
                VoxDebugLog.i(
                    TAG,
                    "explore done pkg=$pkg status=${saved.status} screens=${saved.screens.size} " +
                        "steps=${saved.stepsTaken}",
                )
                _state.value = State(
                    running = false,
                    packageName = pkg,
                    appLabel = saved.appLabel,
                    progress = ExplorerProgress(
                        stepsTaken = saved.stepsTaken,
                        screensFound = saved.screens.size,
                        currentTitle = saved.appLabel,
                        message = saved.status,
                    ),
                    lastResult = saved,
                    error = draft.cancelReason?.takeIf { saved.screens.isEmpty() },
                )
            } catch (t: Throwable) {
                if (t is kotlinx.coroutines.CancellationException) throw t
                VoxDebugLog.e(TAG, "explore failed: ${t.message}")
                engineRef.getAndSet(null)?.cancel("error")
                _state.value = State(
                    running = false,
                    packageName = pkg,
                    appLabel = appLabel,
                    error = t.message ?: "explore_error",
                )
            } finally {
                val quick = draft?.cancelReason == "user_stop" ||
                    _state.value.progress?.message == "user_stop"
                runCatching {
                    mediaCleanup?.cleanup(pkg, before, quick = quick, appLabel = appLabel)?.also {
                        cleanupFailed = it.failed
                        VoxDebugLog.i(TAG, "media cleanup detail=${it.detail} failed=${it.failed}")
                    }
                }.onFailure {
                    cleanupFailed = true
                    VoxDebugLog.e(TAG, "media cleanup threw: ${it.message}")
                }
                if (myRun != runGeneration.get()) {
                    hideOverlay()
                    return@launch
                }
                hideOverlay()
                val result = saved
                val status = result?.explorationStatus()
                    ?: draft?.status
                    ?: ExplorationStatus.FAILED
                val screens = result?.screens?.size ?: draft?.screens?.size ?: 0
                val label = result?.appLabel ?: appLabel
                val cancelled = draft?.cancelReason == "user_stop" ||
                    _state.value.progress?.message == "user_stop"
                val banner = ExplorerCompletionCopy.banner(
                    appLabel = label,
                    status = status,
                    screenCount = screens,
                    localeIsRu = ru,
                    cancelled = cancelled,
                )
                val spoken = ExplorerCompletionCopy.tts(
                    appLabel = label,
                    status = status,
                    screenCount = screens,
                    localeIsRu = ru,
                    cancelled = cancelled,
                )
                _state.value = _state.value.copy(
                    running = false,
                    completionBanner = banner,
                )
                runCatching { returnToExplorerList(banner) }
                runCatching { speakCompletion(spoken) }
                if (cleanupFailed) {
                    runCatching { speakCompletion(MediaCleanupCopy.cleanupFailedWarning(ru)) }
                }
            }
        }
    }

    fun stop(reason: String = "user_stop") {
        stopInternal(reason = reason, hide = true)
    }

    private fun stopInternal(reason: String, hide: Boolean) {
        engineRef.get()?.cancel(reason)
        job?.cancel()
        job = null
        if (hide) hideOverlay()
        if (_state.value.running) {
            _state.value = _state.value.copy(
                running = false,
                progress = _state.value.progress?.copy(message = reason),
            )
        }
    }

    companion object {
        private const val TAG = "AppExplorerSession"

        fun launchExplorerList(context: Context, banner: String) {
            val intent = Intent(context, MainActivity::class.java).apply {
                addFlags(
                    Intent.FLAG_ACTIVITY_NEW_TASK or
                        Intent.FLAG_ACTIVITY_SINGLE_TOP or
                        Intent.FLAG_ACTIVITY_CLEAR_TOP,
                )
                putExtra(MainActivity.EXTRA_OPEN_ROUTE, VoxNavigation.APP_EXPLORER)
                putExtra(MainActivity.EXTRA_EXPLORER_COMPLETION_BANNER, banner)
            }
            context.startActivity(intent)
        }

        private fun speakOneShot(context: Context, text: String) {
            if (text.isBlank()) return
            val main = Handler(Looper.getMainLooper())
            main.post {
                val holder = arrayOfNulls<TextToSpeech>(1)
                holder[0] = TextToSpeech(context.applicationContext) { code ->
                    val engine = holder[0] ?: return@TextToSpeech
                    if (code == TextToSpeech.SUCCESS) {
                        val locale = if (
                            Locale.getDefault().language.startsWith("ru", ignoreCase = true)
                        ) {
                            Locale.forLanguageTag("ru-RU")
                        } else {
                            Locale.getDefault()
                        }
                        engine.language = locale
                        engine.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), "explorer_done")
                    }
                    main.postDelayed({
                        runCatching { engine.stop() }
                        runCatching { engine.shutdown() }
                    }, 4_000L)
                }
            }
        }
    }
}
