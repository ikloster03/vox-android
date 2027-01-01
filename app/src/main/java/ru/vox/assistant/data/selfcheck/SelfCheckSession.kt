package ru.vox.assistant.data.selfcheck

import kotlin.coroutines.CoroutineContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import ru.vox.core.debug.SelfCheckItem
import ru.vox.core.debug.SelfCheckSummary
import ru.vox.core.debug.VoxDebugLog

/**
 * Owns Self-Check run lifecycle for the Settings UI (mirrors AppExplorerSession style).
 */
class SelfCheckSession(
    private val scope: CoroutineScope,
    private val runnerFactory: () -> SelfCheckRunner,
    /**
     * Self-check probes hit SQLite/file stores; never run the runner on Main
     * (Settings starts the session from UI, but work must stay off the looper).
     */
    private val launchDispatcher: CoroutineContext = Dispatchers.Default,
) {
    data class UiState(
        val running: Boolean = false,
        val finished: Boolean = false,
        val cancelled: Boolean = false,
        val items: List<SelfCheckItem> = SelfCheckRunner.catalog(),
        val lastError: String? = null,
    ) {
        val summary: SelfCheckSummary get() = SelfCheckSummary.from(items)
    }

    private val _state = MutableStateFlow(UiState())
    val state: StateFlow<UiState> = _state.asStateFlow()

    private var job: Job? = null
    private var activeRunner: SelfCheckRunner? = null

    fun start() {
        if (_state.value.running) return
        val runner = runnerFactory()
        activeRunner = runner
        _state.value = UiState(running = true, items = SelfCheckRunner.catalog())
        job = scope.launch(launchDispatcher) {
            try {
                // Collect runner updates on IO-friendly loop via polling state.
                val collectJob = launch(Dispatchers.Default) {
                    runner.state.collect { snap ->
                        _state.value = UiState(
                            running = snap.running || !snap.finished,
                            finished = snap.finished,
                            cancelled = snap.cancelled,
                            items = snap.items,
                        )
                    }
                }
                val result = runner.run()
                collectJob.cancel()
                _state.value = UiState(
                    running = false,
                    finished = true,
                    cancelled = result.cancelled,
                    items = result.items,
                )
            } catch (t: Throwable) {
                VoxDebugLog.e(TAG, "session failed: ${t.javaClass.simpleName}")
                _state.value = _state.value.copy(
                    running = false,
                    finished = true,
                    lastError = t.javaClass.simpleName,
                )
            } finally {
                activeRunner = null
                job = null
            }
        }
    }

    fun stop() {
        activeRunner?.cancel()
        VoxDebugLog.i(TAG, "stop")
    }

    companion object {
        private const val TAG = "SelfCheckSession"
    }
}
