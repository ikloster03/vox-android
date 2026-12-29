package ru.vox.core.audio

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import ru.vox.core.debug.VoxDebugLog

/**
 * Stable [SttEngine] handle for screens that keep their engine for a long time: the configured
 * engine is re-resolved on every [startListening] and replaced only when the choice changed.
 *
 * @param select returns the engine choice valid right now
 * @param create builds a delegate; the delegate calls `fallBack` when it cannot start and the
 *   same listen request should go to [createFallback]'s engine
 * @param fallbackScope scope for starting the fallback engine, bound to the callback thread
 */
class SwitchingSttEngine<K : Any>(
    private val select: () -> K,
    private val create: (choice: K, fallBack: (SttListener) -> Unit) -> SttEngine,
    private val createFallback: () -> SttEngine,
    private val fallbackScope: CoroutineScope,
) : SttEngine {

    private var choice: K = select()
    private var delegate: SttEngine = create(choice, ::fallBack)
    private var fallback: SttEngine? = null
    private var fallbackJob: Job? = null
    private var pendingFallback: SttListener? = null

    private val current: SttEngine
        get() = fallback ?: delegate

    override val id: String
        get() = current.id

    override val isListening: Boolean
        get() = pendingFallback != null || current.isListening

    override suspend fun startListening(listener: SttListener) {
        endFallback()
        val next = select()
        if (next != choice) {
            delegate.destroy()
            choice = next
            delegate = create(next, ::fallBack)
            VoxDebugLog.i(TAG, "switched engine=${delegate.id}")
        }
        delegate.startListening(listener)
    }

    override fun stopListening() {
        cancelPendingFallback()
        current.stopListening()
    }

    override fun hardReset(reason: String) {
        cancelPendingFallback()
        current.hardReset(reason)
    }

    override fun destroy() {
        endFallback()
        delegate.destroy()
    }

    private fun fallBack(listener: SttListener) {
        VoxDebugLog.w(TAG, "engine=${delegate.id} could not start; falling back")
        val target = createFallback()
        fallback = target
        pendingFallback = listener
        fallbackJob = fallbackScope.launch {
            if (pendingFallback !== listener) return@launch
            pendingFallback = null
            target.startListening(listener)
        }
    }

    private fun cancelPendingFallback() {
        pendingFallback = null
        fallbackJob?.cancel()
        fallbackJob = null
    }

    private fun endFallback() {
        cancelPendingFallback()
        fallback?.destroy()
        fallback = null
    }

    private companion object {
        const val TAG = "SttSwitch"
    }
}
