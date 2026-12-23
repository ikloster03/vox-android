package ru.vox.assistant.ui.memory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.assistant.R
import ru.vox.assistant.data.ActionRecipe
import ru.vox.assistant.data.ActionRecipeStep
import ru.vox.assistant.data.MemoryFact
import ru.vox.assistant.data.MemoryFactCategory
import ru.vox.assistant.data.MemoryFactSource

class MemoryListFormattingTest {

    private val ru: (Int) -> String = { id ->
        when (id) {
            R.string.memory_category_people -> "Люди"
            R.string.memory_category_preferences -> "Предпочтения"
            R.string.memory_category_habits -> "Привычки"
            R.string.memory_category_other -> "Другое"
            R.string.memory_source_auto -> "Авто"
            R.string.memory_source_manual -> "Вручную"
            else -> error("unexpected string id $id")
        }
    }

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
        assertEquals("Люди · Авто", MemoryListFormatting.subtitle(fact, ru))
        assertTrue(MemoryListFormatting.rowContentDescription(fact, ru).contains("моя жена Надя"))
        assertTrue(MemoryListFormatting.rowContentDescription(fact, ru).contains("Авто"))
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
        assertTrue(MemoryListFormatting.actionSubtitle(recipe).contains("Telegram"))
        assertTrue(MemoryListFormatting.actionSubtitle(recipe).contains("2 шага"))
        assertTrue(MemoryListFormatting.actionSubtitle(recipe).contains("Включено"))
        assertTrue(
            MemoryListFormatting.actionRowContentDescription(recipe).contains("Написать маме"),
        )

        val disabled = recipe.copy(enabled = false, steps = emptyList(), appLabel = "", failCount = 0)
        assertTrue(MemoryListFormatting.actionSubtitle(disabled).contains("Отключено"))
        assertTrue(MemoryListFormatting.actionSubtitle(disabled).contains("0 шагов"))
        assertFalse(MemoryListFormatting.actionSubtitle(disabled).contains("Включено"))

        val errored = recipe.copy(enabled = false, failCount = 3, successCount = 1, appVersionCode = 5L)
        assertEquals("Отключено (ошибки)", MemoryListFormatting.enabledStatusLabel(errored))
        assertTrue(MemoryListFormatting.actionStatsLine(errored).contains("Успехи: 1"))
        assertTrue(MemoryListFormatting.actionStatsLine(errored).contains("версия 5"))
        assertEquals("Слоты не заданы", MemoryListFormatting.actionSlotsLine(errored))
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
