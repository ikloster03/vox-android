package ru.vox.core.data.storage

import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.core.data.notes.InMemoryVoxNotesStore
import ru.vox.core.data.notes.SyncVoxNotesAccess
import ru.vox.core.data.tasks.InMemoryVoxTasksStore
import ru.vox.core.data.tasks.SyncVoxTasksAccess

class StorageDispatchersMainGuardTest {

    @Test
    fun blockingIo_onMain_invokesGuardCallback() {
        val seen = AtomicReference<String?>(null)
        val storage = StorageDispatchers(
            isMainThread = { true },
            warnOnMainThread = true,
            onMainThreadBridge = { api, _ -> seen.set(api) },
        )
        val value = storage.blockingIo { 11 }
        assertEquals(11, value)
        assertEquals("blockingIo", seen.get())
    }

    @Test
    fun blockingIoSerialized_onMain_invokesGuardCallback() {
        val seen = AtomicReference<String?>(null)
        val storage = StorageDispatchers(
            isMainThread = { true },
            warnOnMainThread = true,
            onMainThreadBridge = { api, _ -> seen.set(api) },
        )
        assertEquals(3, storage.blockingIoSerialized { 3 })
        assertEquals("blockingIoSerialized", seen.get())
    }

    @Test
    fun blockingIo_offMain_doesNotWarn() {
        val seen = AtomicReference<String?>(null)
        val storage = StorageDispatchers(
            isMainThread = { false },
            warnOnMainThread = true,
            onMainThreadBridge = { api, _ -> seen.set(api) },
        )
        storage.blockingIo { 1 }
        storage.blockingIoSerialized { 2 }
        assertNull(seen.get())
    }

    @Test
    fun syncVoxAccess_onMain_warns_andStillWorksOffMain() = runBlocking {
        val seen = AtomicReference<String?>(null)
        val storage = StorageDispatchers(
            isMainThread = { true },
            warnOnMainThread = true,
            onMainThreadBridge = { api, _ -> seen.set(api) },
        )
        val notes = SyncVoxNotesAccess(InMemoryVoxNotesStore(), storage)
        notes.createNote("t", "b")
        assertTrue(seen.get()!!.startsWith("SyncVoxNotesAccess."))

        seen.set(null)
        val offMain = StorageDispatchers(
            isMainThread = { false },
            warnOnMainThread = true,
            onMainThreadBridge = { api, _ -> seen.set(api) },
        )
        val store = InMemoryVoxTasksStore()
        store.load()
        val tasks = SyncVoxTasksAccess(store, offMain)
        val created = tasks.createTask("x")
        assertNull(seen.get())
        assertEquals("x", created.title)
    }
}
