package ru.vox.assistant.data.scenarios

import ru.vox.core.data.scenarios.ScenarioLeftoverStore

class InMemoryScenarioLeftoverStore : ScenarioLeftoverStore {
    private val rows = linkedSetOf<Triple<String, String, String>>()

    @Synchronized
    override fun list(packageName: String, kind: String): List<String> =
        rows.filter { it.first == packageName.lowercase() && it.second == kind }.map { it.third }

    @Synchronized
    override fun put(packageName: String, kind: String, label: String, createdAtMs: Long) {
        rows += Triple(packageName.lowercase(), kind, label)
    }

    @Synchronized
    override fun remove(packageName: String, kind: String, label: String) {
        rows -= Triple(packageName.lowercase(), kind, label)
    }
}
