package ru.vox.core.data.scenarios

/** Persists artifacts created by scenario runs until their removal is verified. */
interface ScenarioLeftoverStore {
    fun list(packageName: String, kind: String): List<String>
    fun put(packageName: String, kind: String, label: String, createdAtMs: Long)
    fun remove(packageName: String, kind: String, label: String)
}

object ScenarioLeftoverKinds {
    const val WORLD_CITY = "world_city"
}
