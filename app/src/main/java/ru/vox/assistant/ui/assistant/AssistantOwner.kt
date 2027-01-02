package ru.vox.assistant.ui.assistant

import androidx.compose.runtime.mutableStateOf
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton
import ru.vox.core.audio.SttEngine
import ru.vox.core.audio.SttListener
import ru.vox.core.debug.VoxDebugLog

/** Main-thread lifecycle. A lease belongs to exactly one runtime generation. */
@Singleton
class AssistantOwner @Inject constructor() {
    private val current = mutableStateOf<AssistRuntime?>(null)
    val attached get() = current.value != null
    val session get() = checkNotNull(current.value)
    private var generation = 0L

    fun attach(create: (AssistRuntime) -> Unit): AssistRuntime {
        current.value?.let { return it }
        val next = AssistRuntime(++generation)
        create(next)
        current.value = next
        return next
    }

    fun close(expected: AssistRuntime) {
        if (current.value !== expected) return
        current.value = null
        expected.close()
    }
}

class SessionResources(val generation: Long) {
    private val releases = mutableSetOf<() -> Unit>()

    @Volatile
    var closed = false
        private set

    @Synchronized
    fun attach(release: () -> Unit): () -> Unit {
        if (closed) release() else releases.add(release)
        return { detach(release) }
    }

    @Synchronized
    private fun detach(release: () -> Unit) {
        releases.remove(release)
    }

    fun close() {
        val pending = synchronized(this) {
            if (closed) return
            closed = true
            releases.toList().also { releases.clear() }
        }
        pending.forEach { release ->
            runCatching(release).onFailure {
                VoxDebugLog.e("AssistantOwner", "close failed: ${it.stackTraceToString()}")
            }
        }
    }

    fun <T> guard(callback: (T) -> Unit): (T) -> Unit = { value ->
        if (!closed) callback(value)
    }

    fun own(engine: SttEngine): SttEngine = SessionSpeech(engine, this)
}

private class SessionSpeech(private val engine: SttEngine, private val owner: SessionResources) :
    SttEngine by engine {
    private val destroyed = AtomicBoolean()
    private var detach: (() -> Unit)? = null

    init {
        detach = owner.attach(::destroy)
    }

    override suspend fun startListening(listener: SttListener) {
        if (!active()) return
        engine.startListening(object : SttListener {
            override fun onPartialResult(text: String) {
                if (active()) listener.onPartialResult(text)
            }

            override fun onFinalResult(text: String) {
                if (active()) listener.onFinalResult(text)
            }

            override fun onError(message: String) {
                if (active()) listener.onError(message)
            }

            override fun onListeningStarted() {
                if (active()) listener.onListeningStarted()
            }

            override fun onListeningStopped() {
                if (active()) listener.onListeningStopped()
            }
        })
    }

    private fun active() = !owner.closed && !destroyed.get()

    override fun stopListening() {
        if (active()) engine.stopListening()
    }

    override fun hardReset(reason: String) {
        if (active()) engine.hardReset(reason)
    }

    override fun destroy() {
        if (!destroyed.compareAndSet(false, true)) return
        detach?.invoke()
        engine.destroy()
    }
}
