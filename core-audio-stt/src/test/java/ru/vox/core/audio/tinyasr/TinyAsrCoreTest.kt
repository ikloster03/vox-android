package ru.vox.core.audio.tinyasr

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import ru.vox.core.audio.tinyasr.TinyAsrEventParser.Event

class TinyAsrCoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    private fun parse(json: String) = TinyAsrEventParser.parse(json)

    private fun files() = TinyAsrModelFiles(
        tmp.newFile("en-ru-uk.tzf").apply { writeText("a") },
        tmp.newFile("v.onnx").apply { writeText("v") },
    )

    @Test
    fun parsesAllEventTypes() {
        val events = parse(
            """[{"type":"eou","at":2.92,"p":0.905},
            {"type":"partial","open":[{"text":"Привет,","start":1.0,"end":1.2}],"tail":[{"text":"мир"}]},
            {"type":"commit","words":[{"text":"кто"},{"text":"-то","join":true}]},
            {"type":"replace","words":[]},{"type":"future"}]""",
        )
        assertEquals(Event.EndOfTurn(0.905), events[0])
        assertEquals("Привет, мир", TinyAsrEventParser.toText((events[1] as Event.Partial).words))
        assertEquals("кто-то", TinyAsrEventParser.toText((events[2] as Event.Commit).words))
        assertEquals(Event.Replace(emptyList()), events[3])
        assertEquals(Event.Unknown("future"), events[4])
    }

    @Test
    fun malformedEventsFailWithoutLeakingText() {
        for (bad in listOf("[секрет", """[{"type":"commit","words":"секрет"}]""", "{}")) {
            val e = assertThrows(TinyAsrException::class.java) { parse(bad) }
            assertEquals("bad_events", e.code)
            assertFalse(e.message!!.contains("секрет"))
        }
        val missing = assertThrows(TinyAsrException::class.java) { TinyAsrEventParser.parse(null) }
        assertEquals("decode_failed", missing.code)
    }

    @Test
    fun provisionalEndOfTurnDoesNotStop() {
        val utterance = TinyAsrUtterance()
        assertNull(utterance.accept(parse(partialEvent("и", "так")), 80))
        assertNull(utterance.accept(parse(eouEvent(0.95)), 80))
        assertEquals(0.95, utterance.lastEndOfTurnProbability!!, 0.001)
        assertEquals(TinyAsrUtterance.End.TURN, utterance.accept(parse(commitEvent("Итак.")), 80))
    }

    @Test
    fun commitWithoutEndOfTurnStops() {
        val utterance = TinyAsrUtterance()
        val only = """[{"type":"commit","words":[{"text":"Да."}]}]"""
        assertEquals(TinyAsrUtterance.End.TURN, utterance.accept(parse(only), 80))
    }

    @Test
    fun midUtteranceCommitContinues() {
        val utterance = TinyAsrUtterance()
        val mid = """[{"type":"commit","words":[{"text":"Раз."}]},
            {"type":"partial","open":[{"text":"два"}],"tail":[]}]"""
        assertNull(utterance.accept(parse(mid), 80))
        assertEquals("Раз. два", utterance.text)
        utterance.accept(parse(commitEvent("Два?")), 80)
        assertEquals("Раз. Два?", utterance.finish(emptyList()))
    }

    @Test
    fun limitsBoundEveryUtterance() {
        assertEquals(TinyAsrUtterance.End.NO_SPEECH, TinyAsrUtterance().accept(emptyList(), 8_000))
        val capped = TinyAsrUtterance(TinyAsrUtterance.Limits(maxMs = 1_000))
        assertEquals(TinyAsrUtterance.End.MAX_LENGTH, capped.accept(parse(partialEvent("долго")), 1_000))
    }

    @Test
    fun holderCachesAndFreesAfterLastLease() {
        val backend = FakeTinyAsrBackend()
        val holder = TinyAsrModelHolder(backend, 1)
        val files = files()
        holder.acquire(files).close()
        val lease = holder.acquire(files)
        assertEquals(1, backend.loads)
        assertTrue(holder.isLoaded)
        holder.evict()
        assertFalse(holder.isLoaded)
        assertEquals(1, backend.openModels)
        lease.close()
        lease.close()
        assertEquals(0, backend.openModels)
    }

    @Test
    fun evictDuringLoadIsNotCached() {
        val backend = FakeTinyAsrBackend()
        val holder = TinyAsrModelHolder(backend, 1)
        backend.onLoad = holder::evict
        val lease = holder.acquire(files())
        assertFalse(holder.isLoaded)
        lease.close()
        assertEquals(0, backend.openModels)
    }

    @Test
    fun probeRunsPipelineAndUnloadsOwnModel() {
        val backend = FakeTinyAsrBackend()
        val holder = TinyAsrModelHolder(backend, 1)
        TinyAsrProbe.run(holder, files())
        assertTrue(backend.pcm.size >= 8_000)
        assertEquals(0, backend.openSessions)
        assertEquals(0, backend.openModels)
    }

    @Test
    fun nativeLibraryMissingReportsUnavailable() {
        assertFalse(TinyAsrNative.isAvailable())
        assertTrue(TinyAsrNative.unavailableReason!!.contains("UnsatisfiedLinkError"))
        assertThrows(TinyAsrException::class.java) { TinyAsrNative.load("a", "b", 1) }
    }
}
