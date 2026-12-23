package ru.vox.assistant.data.explorer

import android.content.Context
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.vox.assistant.data.actionmemory.AppPackageVersions
import ru.vox.assistant.device.AppLauncher
import ru.vox.core.debug.VoxDebugLog
import ru.vox.feature.a11y.explorer.AppExplorerEngine
import ru.vox.feature.a11y.explorer.AppUiMapDraft
import ru.vox.feature.a11y.explorer.ExplorerActionGuard
import ru.vox.feature.a11y.explorer.ExplorerConfig
import ru.vox.feature.a11y.explorer.ExplorerProgress
import ru.vox.feature.a11y.explorer.ExplorerTreeDriver

/**
 * Coordinates launching an app and running a cancellable read-only exploration.
 */
class AppExplorerSession(
    private val appContext: Context,
    private val store: AppUiMapStore,
    private val scope: CoroutineScope,
    private val driverFactory: () -> ExplorerTreeDriver = { AccessibilityExplorerDriver() },
    private val openApp: (Context, String) -> AppLauncher.LaunchResult = { ctx, pkg ->
        AppLauncher.open(ctx, pkg)
    },
) {
    data class State(
        val running: Boolean = false,
        val packageName: String? = null,
        val appLabel: String? = null,
        val progress: ExplorerProgress? = null,
        val lastResult: AppUiMap? = null,
        val error: String? = null,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val engineRef = AtomicReference<AppExplorerEngine?>(null)
    private var job: Job? = null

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
        stop(reason = "restart")
        job = scope.launch {
            _state.value = State(
                running = true,
                packageName = pkg,
                appLabel = appLabel,
                progress = ExplorerProgress(0, 0, appLabel, "launching"),
            )
            val launch = withContext(Dispatchers.Main) { openApp(appContext, pkg) }
            if (!launch.ok) {
                _state.value = State(
                    running = false,
                    packageName = pkg,
                    appLabel = appLabel,
                    error = launch.message,
                )
                return@launch
            }
            // Allow the app window to appear before the first snapshot.
            withContext(Dispatchers.IO) {
                try {
                    Thread.sleep(900L)
                } catch (_: InterruptedException) {
                    Thread.currentThread().interrupt()
                }
            }
            val versionCode = AppPackageVersions.versionCode(appContext, pkg)
            val versionName = AppPackageVersions.versionName(appContext, pkg)
            val driver = driverFactory()
            val engine = AppExplorerEngine(driver = driver, config = ExplorerConfig())
            engineRef.set(engine)
            val draft: AppUiMapDraft = withContext(Dispatchers.IO) {
                engine.explore(
                    packageName = pkg,
                    appLabel = appLabel.ifBlank { launch.packageName ?: pkg },
                    appVersionCode = versionCode,
                    appVersionName = versionName,
                    onProgress = { progress ->
                        _state.value = _state.value.copy(
                            running = true,
                            progress = progress,
                        )
                    },
                )
            }
            engineRef.compareAndSet(engine, null)
            val saved = store.upsert(AppUiMap.fromDraft(draft))
            VoxDebugLog.i(
                TAG,
                "explore done pkg=$pkg status=${saved.status} screens=${saved.screens.size} steps=${saved.stepsTaken}",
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
        }
    }

    fun stop(reason: String = "user_stop") {
        engineRef.get()?.cancel(reason)
        job?.cancel()
        job = null
        if (_state.value.running) {
            _state.value = _state.value.copy(
                running = false,
                progress = _state.value.progress?.copy(message = reason),
            )
        }
    }

    companion object {
        private const val TAG = "AppExplorerSession"
    }
}
