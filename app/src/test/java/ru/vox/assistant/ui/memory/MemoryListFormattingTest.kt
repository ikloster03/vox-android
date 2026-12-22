package ru.vox.assistant.ui.memory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.assistant.data.MemoryFact

class MemoryListFormattingTest {

    @Test
    fun title_splitsOnColonWhenShortKey() {
        val fact = MemoryFact(
            id = "1",
            text = "любимый цвет: синий",
            createdAt = 1_700_000_000_000L,
        )
        assertEquals("любимый цвет", MemoryListFormatting.title(fact))
        assertTrue(MemoryListFormatting.subtitle(fact).startsWith("синий"))
    }

    @Test
    fun title_usesFullTextWithoutColon() {
        val fact = MemoryFact(
            id = "2",
            text = "моя жена Надя",
            createdAt = 1_700_000_000_000L,
        )
        assertEquals("моя жена Надя", MemoryListFormatting.title(fact))
        assertTrue(MemoryListFormatting.subtitle(fact).isNotBlank())
    }

    @Test
    fun rowDescription_includesFactText() {
        val fact = MemoryFact(id = "3", text = "кот Барсик", createdAt = 0L)
        assertTrue(MemoryListFormatting.rowContentDescription(fact).contains("кот Барсик"))
    }
}
