package ru.vox.core.data.storage

import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class StorageDispatchersTest {

    @Test
    fun nestedBlockingIo_whileHoldingReentrantLock_doesNotDeadlock() {
        val storage = StorageDispatchers()
        val lock = ReentrantLock()
        var innerSaw = 0

        val result = storage.blockingIo {
            lock.withLock {
                // Re-enter the same I/O path (mirrors PlanRepository.onDisk → add).
                storage.blockingIo {
                    lock.withLock {
                        innerSaw = 1
                        42
                    }
                }
            }
        }

        assertEquals(42, result)
        assertEquals(1, innerSaw)
    }

    @Test
    fun nestedOnIo_runsInlineWithoutDeadlock() = runBlocking {
        val storage = StorageDispatchers()
        val value = storage.onIo {
            storage.blockingIo { 7 }
        }
        assertEquals(7, value)
    }
}
