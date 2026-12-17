package ru.vox.assistant.data.models

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ModelSizeFormatterTest {

    @Test
    fun formatBytes_usesRussianUnits() {
        assertEquals("512 Б", ModelSizeFormatter.formatBytes(512))
        assertEquals("1 КБ", ModelSizeFormatter.formatBytes(1024))
        assertEquals("225 МБ", ModelSizeFormatter.formatBytes(225L * 1024L * 1024L))
        assertEquals("1.1 ГБ", ModelSizeFormatter.formatBytes(1100L * 1024L * 1024L))
    }

    @Test
    fun percent_handlesUnknownTotal() {
        assertNull(ModelSizeFormatter.percent(100, null))
        assertNull(ModelSizeFormatter.percent(100, 0))
        assertEquals(50, ModelSizeFormatter.percent(50, 100))
        assertEquals(100, ModelSizeFormatter.percent(120, 100))
    }
}
