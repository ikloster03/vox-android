package ru.vox.assistant.ui.setup

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SetupStatusTest {

    @Test
    fun summarize_countsConnectedAndRequired() {
        val summary = SetupStatus.summarize(
            listOf(
                SetupStatus.Item("a", connected = true),
                SetupStatus.Item("b", connected = true),
                SetupStatus.Item("c", connected = false),
                SetupStatus.Item("d", connected = true),
                SetupStatus.Item("e", connected = false),
            ),
        )
        assertEquals(3, summary.connectedCount)
        assertEquals(5, summary.totalCount)
        assertEquals(2, summary.requiredCount)
        assertFalse(summary.allConnected)
    }

    @Test
    fun statusLabel_neverDuplicatesGotovo() {
        assertEquals("Подключено", SetupStatus.statusLabel(connected = true))
        assertEquals("Включено", SetupStatus.statusLabel(connected = true, enabledWording = true))
        assertEquals("Не подключено", SetupStatus.statusLabel(connected = false))
    }

    @Test
    fun talkBackDescription_omitsDuplicateStatusDetail() {
        val desc = SetupStatus.talkBackDescription(
            title = "Микрофон",
            connected = true,
            detail = "Готово",
        )
        assertTrue(desc.contains("Подключено"))
        assertFalse(desc.contains("Готово — Готово"))
        assertEquals(1, """Подключено""".toRegex().findAll(desc).count())
    }
}
