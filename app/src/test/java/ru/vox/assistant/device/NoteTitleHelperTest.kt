package ru.vox.assistant.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class NoteTitleHelperTest {

    @Test
    fun buildsShortTitleFromBody() {
        val title = NoteTitleHelper.fallbackFromBody(
            "Купить молоко, хлеб и яйца завтра утром в магазине у дома",
        )
        assertTrue(title.length <= 48)
        assertTrue(title.startsWith("Купить молоко"))
    }

    @Test
    fun emptyBodyFallsBackToZametka() {
        assertEquals("Заметка", NoteTitleHelper.fallbackFromBody("   "))
    }
}
