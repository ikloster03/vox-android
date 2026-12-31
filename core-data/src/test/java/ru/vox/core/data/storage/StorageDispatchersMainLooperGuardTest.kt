package ru.vox.core.data.storage

import android.os.Looper
import java.util.concurrent.atomic.AtomicReference
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [31])
class StorageDispatchersMainLooperGuardTest {

    @Test
    fun mainLooperWarnsAndSuspendCallsUseIo() = runBlocking {
        val main = Looper.getMainLooper().thread
        assertTrue(main === Thread.currentThread())
        val seen = AtomicReference<String?>(null)
        val storage = StorageDispatchers(
            warnOnMainThread = true,
            onMainThreadBridge = { api, _ -> seen.set(api) },
        )
        storage.warnIfMain("legacy")
        assertEquals("legacy", seen.get())
        seen.set(null)
        storage.onIo {
            assertTrue(main !== Thread.currentThread())
            storage.warnIfMain("read")
        }
        storage.onIoSerialized {
            assertTrue(main !== Thread.currentThread())
            storage.warnIfMain("write")
        }
        assertNull(seen.get())
    }
}
