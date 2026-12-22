package ru.vox.feature.a11y

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ActionStepLabelTest {
    @Test
    fun click_withoutLabel_usesGenericPhrase() {
        assertEquals("Нажимаю на элемент", ActionStepLabel.click(null))
        assertEquals("Нажимаю на элемент", ActionStepLabel.click("   "))
    }

    @Test
    fun click_withLabel_includesSpokenText() {
        val phrase = ActionStepLabel.click("Отправить")
        assertTrue(phrase.contains("Отправить"))
        assertTrue(phrase.startsWith("Нажимаю"))
    }
}
