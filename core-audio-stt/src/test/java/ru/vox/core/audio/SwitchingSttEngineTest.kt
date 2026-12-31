package ru.vox.core.audio

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.ExperimentalCoroutinesApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class SwitchingSttEngineTest {

    private class FakeEngine(override val id: String, val fallBack: ((SttListener) -> Unit)? = null) : SttEngine {
        override var isListening = false
        var starts = 0
        var destroyed = false
        var resets = 0
        var listener: SttListener? = null
        override suspend fun startListening(listener: SttListener) {
            this.listener = listener
            starts++
            isListening = true
        }

        override fun stopListening() { isListening = false }
        override fun destroy() { destroyed = true; isListening = false }
        override fun hardReset(reason: String) { resets++; isListening = false }

        fun fail() {
            isListening = false
            fallBack!!(listener!!)
        }
    }

    private val listener = object : SttListener {
        override fun onPartialResult(text: String) = Unit
        override fun onFinalResult(text: String) = Unit
        override fun onError(message: String) = Unit
    }
    private val created = mutableListOf<FakeEngine>()
    private var choice = "tinyasr"

    private fun switching(scope: CoroutineScope) = SwitchingSttEngine(
        select = { choice },
        create = { id, fallBack -> FakeEngine(id, fallBack).also { created += it } },
        createFallback = { FakeEngine("system").also { created += it } },
        fallbackScope = scope,
    )

    @Test
    fun reusesSameEngineAndPicksUpNewChoice() = runTest {
        val engine = switching(this)
        engine.startListening(listener)
        engine.stopListening()
        engine.startListening(listener)
        assertEquals(2, created.single().starts)

        choice = "system"
        engine.startListening(listener)
        assertTrue(created[0].destroyed)
        assertEquals("system", engine.id)
        assertTrue(created[1].isListening)
    }

    @Test
    fun fallbackServesSameRequestAndObeysStop() = runTest {
        val engine = switching(CoroutineScope(UnconfinedTestDispatcher(testScheduler)))
        engine.startListening(listener)
        created[0].fail()
        val fallback = created[1]
        assertTrue(fallback.listener === listener)
        assertTrue(engine.isListening)
        engine.hardReset("again")
        assertEquals(1, fallback.resets)
        engine.stopListening()
        assertFalse(engine.isListening)

        engine.startListening(listener)
        assertTrue(fallback.destroyed)
        assertEquals("tinyasr", engine.id)
    }

    @Test
    fun stopBeforeFallbackStartsKeepsMicClosed() = runTest {
        val engine = switching(this)
        engine.startListening(listener)
        created[0].fail()
        assertTrue(engine.isListening)
        engine.stopListening()
        runCurrent()
        assertEquals(0, created[1].starts)
        assertFalse(engine.isListening)
    }
}
