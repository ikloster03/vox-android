package ru.vox.core.data.storage

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class StorageDispatchersTest {

    @Test
    fun onIo_offMain_runsWithoutHop() = runBlocking {
        val storage = StorageDispatchers(isMainThread = { false })
        val result = storage.onIo { 42 }
        assertEquals(42, result)
    }

    @Test
    fun onIoSerialized_offMain_runs() = runBlocking {
        val storage = StorageDispatchers(isMainThread = { false })
        val value = storage.onIoSerialized { 7 }
        assertEquals(7, value)
    }

    @Test
    fun warnIfMain_invokesBridgeOnlyOnMain() {
        val hits = mutableListOf<String>()
        val onMain = StorageDispatchers(
            isMainThread = { true },
            warnOnMainThread = true,
            onMainThreadBridge = { api, _ -> hits.add(api) },
        )
        onMain.warnIfMain("testApi")
        assertEquals(listOf("testApi"), hits)

        val hitsOff = mutableListOf<String>()
        val offMain = StorageDispatchers(
            isMainThread = { false },
            warnOnMainThread = true,
            onMainThreadBridge = { api, _ -> hitsOff.add(api) },
        )
        offMain.warnIfMain("testApi")
        assertFalse(hitsOff.isNotEmpty())
    }
}
