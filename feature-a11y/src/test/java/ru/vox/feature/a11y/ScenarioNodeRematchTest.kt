package ru.vox.feature.a11y

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ScenarioNodeRematchTest {
    private val tab = ScreenDistiller.DistilledNode(
        id = 1, text = "Таймер", cls = "TextView", clickable = true, row = "10:00:01",
        left = 900, top = 2400, right = 1200, bottom = 2500,
    )

    @Test
    fun tickingRow_stillRematches() {
        val live = tab.copy(id = 4, row = "10:00:02")
        assertEquals(4, ScenarioNodeRematch.find(tab, listOf(live))?.id)
    }

    @Test
    fun changedLabel_isRefused() {
        assertNull(ScenarioNodeRematch.find(tab, listOf(tab.copy(text = "Секундомер"))))
    }
}
