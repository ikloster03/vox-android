package ru.vox.assistant.ui.assistant

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.core.audio.SttEngine
import ru.vox.core.audio.SttListener

class AssistantOwnerTest {
    private class Microphone : SttEngine {
        override val id = "test"
        var starts = 0
        var releases = 0
        lateinit var callback: SttListener

        override suspend fun startListening(listener: SttListener) {
            callback = listener
            starts++
        }

        override fun stopListening() = Unit

        override fun destroy() {
            releases++
        }
    }

    @Test
    fun reconnectRejectsLateCallbacksAndDuplicateUnbind() = runBlocking {
        val owner = AssistantOwner()
        val first = owner.attach {}
        val microphone = Microphone()
        val speech = first.resources.own(microphone)
        val received = mutableListOf<String>()
        speech.startListening(object : SttListener {
            override fun onPartialResult(text: String) = Unit
            override fun onFinalResult(text: String) {
                received.add(text)
            }

            override fun onError(message: String) = Unit
        })
        microphone.callback.onFinalResult("first")
        val ttsDone = first.resources.guard<String> { received.add(it) }
        ttsDone("finished")
        var overlayClosures = 0
        first.resources.attach { overlayClosures++ }
        owner.close(first)
        val second = owner.attach {}
        owner.close(first)
        speech.destroy()
        microphone.callback.onFinalResult("stale")
        ttsDone("stale speech")
        assertEquals(listOf("first", "finished"), received)
        assertEquals(1, microphone.releases)
        assertEquals(1, overlayClosures)
        assertTrue(second.resources.generation > first.resources.generation)
        assertSame(second, owner.session)
        assertFalse(second.resources.closed)
    }

    @Test
    fun recreatedHostObservesOneExecutionWithoutRestartingSpeech() {
        val owner = AssistantOwner()
        val microphone = Microphone()
        var executions = 0
        val first = owner.attach {
            it.resources.own(microphone)
            executions++
        }
        var detachedCalls = 0
        val detach = first.resources.attach { detachedCalls++ }
        detach()
        val replacement = owner.attach { executions++ }
        assertSame(first, replacement)
        assertEquals(1, executions)
        assertEquals(0, microphone.starts)
        assertEquals(0, microphone.releases)
        owner.close(replacement)
        assertEquals(1, microphone.releases)
        assertEquals(0, detachedCalls)
        assertNotSame(first, AssistantOwner().attach {})
    }
}
