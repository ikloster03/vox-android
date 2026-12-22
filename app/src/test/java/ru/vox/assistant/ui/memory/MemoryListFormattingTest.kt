package ru.vox.assistant.ui.memory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.assistant.data.ActionRecipe
import ru.vox.assistant.data.ActionRecipeStep
import ru.vox.assistant.data.MemoryFact
import ru.vox.assistant.data.MemoryFactCategory
import ru.vox.assistant.data.MemoryFactSource

class MemoryListFormattingTest {

    @Test
    fun title_usesFullFactText() {
        val fact = MemoryFact(
            id = "1",
            text = "любимый цвет: синий",
            createdAt = 1_700_000_000_000L,
            category = MemoryFactCategory.PREFERENCES,
            source = MemoryFactSource.MANUAL,
        )
        assertEquals("любимый цвет: синий", MemoryListFormatting.title(fact))
    }

    @Test
    fun subtitle_includesCategoryAndSource() {
        val fact = MemoryFact(
            id = "2",
            text = "моя жена Надя",
            createdAt = 1_700_000_000_000L,
            category = MemoryFactCategory.PEOPLE,
            source = MemoryFactSource.AUTO,
        )
        assertEquals("Люди · Авто", MemoryListFormatting.subtitle(fact))
        assertTrue(MemoryListFormatting.rowContentDescription(fact).contains("моя жена Надя"))
        assertTrue(MemoryListFormatting.rowContentDescription(fact).contains("Авто"))
    }

    @Test
    fun actionSubtitle_includesAppStepsAndStatus() {
        val recipe = ActionRecipe(
            id = "r1",
            title = "Написать маме",
            packageName = "org.telegram.messenger",
            appLabel = "Telegram",
            enabled = true,
            steps = listOf(
                ActionRecipeStep(ordinal = 0, actionType = "click", humanLabel = "Открыть чат"),
                ActionRecipeStep(ordinal = 1, actionType = "set_text", humanLabel = "Ввести текст"),
            ),
        )
        assertEquals("Написать маме", MemoryListFormatting.actionTitle(recipe))
        assertEquals("Telegram · 2 шага · Включено", MemoryListFormatting.actionSubtitle(recipe))
        assertTrue(
            MemoryListFormatting.actionRowContentDescription(recipe).contains("Написать маме"),
        )

        val disabled = recipe.copy(enabled = false, steps = emptyList(), appLabel = "")
        assertTrue(MemoryListFormatting.actionSubtitle(disabled).contains("Выключено"))
        assertTrue(MemoryListFormatting.actionSubtitle(disabled).contains("0 шагов"))
        assertFalse(MemoryListFormatting.actionSubtitle(disabled).contains("Включено"))
    }

    @Test
    fun stepLabel_isHumanReadable() {
        assertEquals(
            "1. Открыть чат",
            MemoryListFormatting.stepLabel(0, "Открыть чат", "click"),
        )
        assertEquals(
            "2. click",
            MemoryListFormatting.stepLabel(1, "  ", "click"),
        )
    }
}
