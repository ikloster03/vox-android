package ru.vox.core.data.storage

import android.os.Looper
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import ru.vox.core.data.notes.InMemoryVoxNotesStore
import ru.vox.core.data.notes.SyncVoxNotesAccess
import ru.vox.core.data.tasks.InMemoryVoxTasksStore
import ru.vox.core.data.tasks.SyncVoxTasksAccess

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class StorageDispatchersMainLooperGuardTest {

    @Test
    fun blockingIo_onMainLooper_invokesGuard() {
        assertTrue(Looper.getMainLooper().thread === Thread.currentThread())
        val seen = AtomicReference<String?>(null)
        val storage = StorageDispatchers(
            warnOnMainThread = true,
            onMainThreadBridge = { api, stack ->
                seen.set(api)
                assertTrue(stack.contains("storage bridge on main"))
            },
        )
        assertEquals(7, storage.blockingIo { 7 })
        assertEquals("blockingIo", seen.get())
    }

    @Test
    fun blockingIoSerialized_andSyncVox_onMainLooper_invokeGuard() {
        val seen = AtomicReference<String?>(null)
        val storage = StorageDispatchers(
            warnOnMainThread = true,
            onMainThreadBridge = { api, _ -> seen.set(api) },
        )
        assertEquals(4, storage.blockingIoSerialized { 4 })
        assertEquals("blockingIoSerialized", seen.get())

        seen.set(null)
        SyncVoxNotesAccess(InMemoryVoxNotesStore(), storage).createNote("t", "b")
        assertTrue(seen.get()!!.startsWith("SyncVoxNotesAccess."))

        seen.set(null)
        val tasks = InMemoryVoxTasksStore()
        runBlocking { tasks.load() }
        SyncVoxTasksAccess(tasks, storage).createTask("x")
        assertTrue(seen.get()!!.startsWith("SyncVoxTasksAccess."))
    }

    @Test
    fun blockingIo_offMainLooper_doesNotWarn() = runBlocking {
        val seen = AtomicReference<String?>(null)
        val storage = StorageDispatchers(
            warnOnMainThread = true,
            onMainThreadBridge = { api, _ -> seen.set(api) },
        )
        withContext(Dispatchers.IO) {
            storage.blockingIo { 1 }
            storage.blockingIoSerialized { 2 }
        }
        assertNull(seen.get())
    }
}
