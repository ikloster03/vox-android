package ru.vox.assistant.data.scenarios

import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.withLock
import ru.vox.core.data.scenarios.ScenarioLeftoverStore

class InMemoryScenarioLeftoverStore : ScenarioLeftoverStore {
    private val lock = ReentrantLock()
    private val rows = linkedSetOf<Triple<String, String, String>>()

    override suspend fun list(packageName: String, kind: String): List<String> = lock.withLock {
        rows.filter { it.first == packageName.lowercase() && it.second == kind }.map { it.third }
    }

    override suspend fun put(packageName: String, kind: String, label: String, createdAtMs: Long) {
        lock.withLock {
            rows += Triple(packageName.lowercase(), kind, label)
        }
    }

    override suspend fun remove(packageName: String, kind: String, label: String) {
        lock.withLock {
            rows -= Triple(packageName.lowercase(), kind, label)
        }
    }
}
