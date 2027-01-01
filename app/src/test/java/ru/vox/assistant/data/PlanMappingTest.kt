package ru.vox.assistant.data

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test
import vox.domain.PlanStatus

class PlanMappingTest {
    @Test
    fun allPersistedStatesRoundTripWithoutChangingTaskData() {
        assertEquals(PlanStatus.entries.map { it.name }, PlanTaskStatus.entries.map { it.name })
        val json = Json { encodeDefaults = true }
        for (status in PlanTaskStatus.entries) {
            val row = PlanTask("001-AbC", "title", "details", status, lastCompletedStep = "one")
            val persisted = json.encodeToString(row)
            val state = json.decodeFromString<PlanTask>(persisted).toDomain()
            assertEquals(row.id, state.id.value)
            assertEquals(status.name, state.status.name)
            val restored = row.copy(status = PlanTaskStatus.PLANNED).withState(state)
            assertEquals(persisted, json.encodeToString(restored))
        }
    }
}
