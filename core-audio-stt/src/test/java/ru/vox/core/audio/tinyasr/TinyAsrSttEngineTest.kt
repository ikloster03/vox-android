package ru.vox.core.audio.tinyasr

import java.util.concurrent.Executor
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ru.vox.core.audio.SttListener
import ru.vox.core.debug.VoxDebugLog

class TinyAsrSttEngineTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private val backend = FakeTinyAsrBackend()
    private val holder = TinyAsrModelHolder(backend, threads = 1)
    private lateinit var files: TinyAsrModelFiles
    private val captures = mutableListOf<FakeCapture>()
    private val queue = ArrayDeque<() -> Unit>()
    private var deferCallbacks = false
    private var focusHeld = false
    private var openError: Exception? = null
    private var readResult = TINYASR_CHUNK_SAMPLES
    private var onRead: (FakeCapture) -> Unit = {}
    private val listener = Recorder()

    @Before
    fun setUp() {
        files = TinyAsrModelFiles(
            tmp.newFile("en-ru-uk.tzf").apply { writeText("asr") },
            tmp.newFile("silero_vad.onnx").apply { writeText("vad") },
        )
        VoxDebugLog.clear()
    }

    private inner class FakeCapture : TinyAsrCapture {
        var recording = false
        var released = false
        var reads = 0
        override fun start() {
            recording = true
        }

        override fun read(buffer: ShortArray): Int {
            reads++
            check(reads < 1000) { "capture never ends" }
            buffer.fill(16384)
            onRead(this)
            return readResult
        }

        override fun stop() {
            recording = false
        }

        override fun release() {
            recording = false
            released = true
        }
    }

    private inner class Recorder : SttListener {
        val events = mutableListOf<String>()
        var releasedAtResult = false
        var micOpenAtEnd = true
        override fun onPartialResult(text: String) { events += "partial:$text" }
        override fun onFinalResult(text: String) { terminal("final:$text") }
        override fun onError(message: String) { terminal("error:$message") }
        override fun onListeningStarted() { events += "started" }
        override fun onListeningStopped() {
            if ("stopped" !in events) micOpenAtEnd = captures.any { it.recording }
            events += "stopped"
        }

        private fun terminal(event: String) {
            releasedAtResult = allReleased()
            events += event
        }
    }

    private fun allReleased() =
        captures.all { it.released } && backend.openSessions == 0 && !focusHeld

    private fun engine(
        worker: Executor = Executor { it.run() },
        onModelUnavailable: ((SttListener) -> Unit)? = null,
    ) = TinyAsrSttEngine(
        files = files,
        language = "ru",
        holder = holder,
        focus = object : TinyAsrFocus {
            override fun request(): Boolean {
                focusHeld = true
                return true
            }

            override fun abandon() {
                focusHeld = false
            }
        },
        openCapture = {
            openError?.let { throw it }
            FakeCapture().also { captures += it }
        },
        worker = worker,
        post = { if (deferCallbacks) queue.addLast(it) else it() },
        limits = TinyAsrUtterance.Limits(noSpeechMs = 400, stallMs = 400, maxMs = 2_000),
        onModelUnavailable = onModelUnavailable,
    )

    private fun drain() {
        while (queue.isNotEmpty()) queue.removeFirst()()
    }

    @Test
    fun recognizesOneUtteranceAndReleasesEverythingBeforeResult() = runTest {
        backend.outputs += listOf(partialEvent("включи"), eouEvent(0.9), commitEvent("Включи", "свет."))
        val engine = engine()
        engine.startListening(listener)

        assertEquals(
            listOf("started", "partial:включи", "partial:Включи свет.", "stopped", "final:Включи свет", "stopped"),
            listener.events,
        )
        assertEquals(3, captures.single().reads)
        assertEquals(0.5f, backend.pcm.first(), 0.0001f)
        assertEquals("ru", backend.language)
        assertFalse(listener.micOpenAtEnd)
        assertTrue(listener.releasedAtResult)
        assertFalse(engine.isListening)
    }

    @Test
    fun logsTimingsWithoutTranscript() = runTest {
        backend.outputs += commitEvent("Секретное", "слово.")
        engine().startListening(listener)
        val log = VoxDebugLog.formatLines()
        assertTrue(log, "initMs=" in log)
        assertTrue(log, "rtf=" in log)
        assertTrue(log, "partials=1" in log)
        assertTrue(log, "partial len=" in log)
        assertFalse(log, "Секретное" in log)
    }

    @Test
    fun silenceTimesOutWithNoSpeechError() = runTest {
        engine().startListening(listener)
        assertEquals(5, captures.single().reads)
        assertTrue(listener.events.any { "ERROR_SPEECH_TIMEOUT" in it })
        assertTrue(listener.releasedAtResult)
    }

    @Test
    fun stalledSpeechFallsBackToFinishPass() = runTest {
        backend.outputs += partialEvent("позво")
        backend.finishOutput = commitEvent("Позвони", "маме...")
        engine().startListening(listener)
        assertTrue(listener.events.toString(), "final:Позвони маме" in listener.events)
    }

    private suspend fun stopsMidCapture(stop: (TinyAsrSttEngine) -> Unit) {
        backend.outputs += partialEvent("раз")
        val engine = engine()
        var checked = false
        var failure: Throwable? = null
        onRead = { capture ->
            if (capture.reads == 2) {
                failure = runCatching {
                    assertTrue(engine.isListening)
                    assertTrue(capture.recording)
                    stop(engine)
                    // Recording ends synchronously; the worker frees the rest right after.
                    assertFalse(capture.recording)
                    assertFalse(focusHeld)
                    assertFalse(engine.isListening)
                }.exceptionOrNull()
                checked = true
                backend.outputs += commitEvent("поздно")
            }
        }
        engine.startListening(listener)
        failure?.let { throw it }
        assertTrue(checked)
        assertTrue(allReleased())
        assertEquals(1, captures.size)
        assertTrue(listener.events.none { it.startsWith("final") || it.startsWith("error") })
    }

    @Test
    fun stopReleasesImmediately() = runTest {
        stopsMidCapture { it.stopListening() }
        assertEquals(listOf("started", "partial:раз", "stopped"), listener.events)
    }

    @Test
    fun destroyReleasesWithoutCallbacks() = runTest {
        stopsMidCapture { it.destroy() }
        assertEquals(listOf("started", "partial:раз"), listener.events)
    }

    @Test
    fun hardResetReleasesWithoutCallbacks() = runTest {
        stopsMidCapture { it.hardReset("listen-again") }
        assertEquals(listOf("started", "partial:раз"), listener.events)
    }

    @Test
    fun readErrorReleasesAndReportsError() = runTest {
        readResult = -6
        engine().startListening(listener)
        assertTrue(listener.events.any { "ERROR_AUDIO" in it })
        assertTrue(listener.releasedAtResult)
    }

    @Test
    fun decodeErrorReleasesAndReportsError() = runTest {
        backend.outputs += null
        engine().startListening(listener)
        assertTrue(listener.events.any { it.startsWith("error:") && "TinyASR" in it })
        assertTrue(listener.releasedAtResult)
    }

    @Test
    fun missingPermissionIsReported() = runTest {
        openError = SecurityException("denied")
        engine().startListening(listener)
        assertTrue(listener.events.first().contains("ERROR_INSUFFICIENT_PERMISSIONS"))
        assertTrue(allReleased())
    }

    @Test
    fun modelLoadFailureHandsOverToFallbackWithMicClosed() = runTest {
        backend.loadError = TinyAsrException("load_failed")
        var handedOver: SttListener? = null
        val engine = engine(onModelUnavailable = {
            assertTrue(allReleased())
            handedOver = it
        })
        engine.startListening(listener)
        assertEquals(listener, handedOver)
        assertEquals(listOf("started"), listener.events)
    }

    @Test
    fun lateResultQueuedBeforeStopIsDropped() = runTest {
        backend.outputs += commitEvent("Да.")
        deferCallbacks = true
        val engine = engine()
        engine.startListening(listener)
        engine.stopListening()
        drain()
        assertEquals(listOf("stopped"), listener.events)
    }

    @Test
    fun lateCallbacksDoNotReachNextSession() = runTest {
        backend.outputs += commitEvent("Первая.")
        deferCallbacks = true
        val engine = engine()
        engine.startListening(listener)
        val second = Recorder()
        backend.outputs += commitEvent("Вторая.")
        engine.startListening(second)
        drain()
        assertTrue(listener.events.isEmpty())
        assertTrue("final:Вторая" in second.events)
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test
    fun neverRestartsOnItsOwn() = runTest {
        val tasks = ArrayDeque<Runnable>()
        deferCallbacks = true
        val engine = engine(worker = { tasks.addLast(it) })
        backend.outputs += commitEvent("Да.")
        launch(UnconfinedTestDispatcher(testScheduler)) { engine.startListening(listener) }
        tasks.removeFirst().run()
        drain()
        engine.stopListening()
        drain()
        assertTrue(tasks.isEmpty())
        assertEquals(1, captures.size)
        assertFalse(engine.isListening)
    }

    @OptIn(kotlinx.coroutines.ExperimentalCoroutinesApi::class)
    @Test
    fun cancellingPendingStartNeverOpensMic() = runTest {
        val tasks = ArrayDeque<Runnable>()
        val engine = engine(worker = { tasks.addLast(it) })
        val job = launch(UnconfinedTestDispatcher(testScheduler)) { engine.startListening(listener) }
        assertTrue(engine.isListening)
        job.cancel()
        tasks.removeFirst().run()
        assertFalse(engine.isListening)
        assertTrue(captures.isEmpty())
        assertTrue(listener.events.isEmpty())
    }

    @Test
    fun evictDuringSessionDefersFree() = runTest {
        backend.outputs += commitEvent("Да.")
        backend.onPush = {
            holder.evict()
            assertEquals(1, backend.openModels)
        }
        engine().startListening(listener)
        assertEquals(0, backend.openModels)
        assertFalse(holder.isLoaded)
    }

    @Test
    fun mapsLocaleToSingleLanguage() {
        assertEquals("en", TinyAsrSttEngine.sessionLanguage("en-US"))
        assertEquals("ru", TinyAsrSttEngine.sessionLanguage("ru-RU"))
    }
}
