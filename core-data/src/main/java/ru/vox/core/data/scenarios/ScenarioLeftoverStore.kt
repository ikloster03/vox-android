package ru.vox.core.data.scenarios

/** Persists artifacts created by scenario runs until their removal is verified. */
interface ScenarioLeftoverStore {
    suspend fun list(packageName: String, kind: String): List<String>
    suspend fun put(packageName: String, kind: String, label: String, createdAtMs: Long)
    suspend fun remove(packageName: String, kind: String, label: String)
}

object ScenarioLeftoverKinds {
    const val WORLD_CITY = "world_city"
}
