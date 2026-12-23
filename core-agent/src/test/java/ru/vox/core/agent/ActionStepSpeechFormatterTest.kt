package ru.vox.core.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ActionStepSpeechFormatterTest {

    @Test
    fun stripsTechnicalNoise() {
        val raw = "Клик pkg=org.telegram.messenger id=12 nodes=3 bounds=[10,20,30,40]"
        val spoken = ActionStepSpeechFormatter.forSpeech(raw)
        assertFalse(spoken.contains("pkg="))
        assertFalse(spoken.contains("id="))
        assertFalse(spoken.contains("nodes="))
        assertFalse(spoken.contains("bounds="))
        assertFalse(spoken.contains("[10,20,30,40]"))
    }

    @Test
    fun humanPhrasesAreShortRussian() {
        assertTrue(ActionStepSpeechFormatter.openApp("Telegram").contains("Открываю"))
        assertTrue(ActionStepSpeechFormatter.findChat("Мама").contains("Мама"))
        assertTrue(ActionStepSpeechFormatter.typeMessage().contains("Ввожу"))
        assertTrue(ActionStepSpeechFormatter.pressSend().contains("Отправить"))
        assertTrue(ActionStepSpeechFormatter.goBack().contains("предыдущий"))
    }

    @Test
    fun fromToolUsesFormatterWithoutJsonNoise() {
        val spoken = ActionStepSpeechFormatter.fromTool(
            BuiltinTools.OPEN_APP,
            """{"package":"org.telegram.messenger"}""",
        )
        assertFalse(spoken.contains("{"))
        assertFalse(spoken.contains("package"))
        assertTrue(spoken.isNotBlank())
    }

    @Test
    fun openAppPrefersDisplayNameOverPackage() {
        val spoken = ActionStepSpeechFormatter.fromTool(
            BuiltinTools.OPEN_APP,
            """{"package":"com.android.deskclock","display":"Часы"}""",
        )
        assertTrue(spoken.contains("Открываю"))
        assertTrue(spoken.contains("Часы"))
        assertFalse(spoken.contains("com.android.deskclock"))
        assertFalse(spoken.contains("deskclock"))
    }

    @Test
    fun uiActionClickUsesLabelNotNumericNodeId() {
        val withLabel = ActionStepSpeechFormatter.fromTool(
            BuiltinTools.UI_ACTION,
            """{"action":"click","node":36,"label":"Таймер"}""",
        )
        assertTrue(withLabel.contains("Таймер"))
        assertFalse(withLabel.contains("36"))
        assertFalse(withLabel.contains("элемент"))

        val withoutLabel = ActionStepSpeechFormatter.fromTool(
            BuiltinTools.UI_ACTION,
            """{"action":"click","node":36}""",
        )
        assertEquals("Нажимаю кнопку", withoutLabel)
        assertFalse(withoutLabel.contains("36"))
    }

    @Test
    fun englishPhrasesUseNaturalWording() {
        val en = AgentLocale.EN
        assertTrue(ActionStepSpeechFormatter.openApp("Telegram", en).contains("Opening"))
        assertTrue(ActionStepSpeechFormatter.openApp("Telegram", en).contains("Telegram"))
        assertTrue(ActionStepSpeechFormatter.findChat("Mom", en).contains("Looking for chat"))
        assertTrue(ActionStepSpeechFormatter.findContact("Ann", en).contains("Looking for contact"))
        assertEquals("Typing the message", ActionStepSpeechFormatter.typeMessage(en))
        assertEquals("Tapping Send", ActionStepSpeechFormatter.pressSend(en))
        assertEquals("Tapping a control", ActionStepSpeechFormatter.clickElement(locale = en))
        assertEquals("Tapping Timer", ActionStepSpeechFormatter.clickElement("Timer", en))
        assertEquals("Entering text", ActionStepSpeechFormatter.enterText(locale = en))
        assertEquals("Scrolling the screen", ActionStepSpeechFormatter.scroll(en))
        assertEquals("Going back", ActionStepSpeechFormatter.goBack(en))
        assertEquals("Going home", ActionStepSpeechFormatter.goHome(en))
        assertTrue(ActionStepSpeechFormatter.completed(en).contains("Done"))
        assertEquals("Paused", ActionStepSpeechFormatter.onPauseChip(en))
        assertEquals("Continuing the task", ActionStepSpeechFormatter.resumed(en))
        assertEquals("Couldn't complete the step", ActionStepSpeechFormatter.failed(locale = en))
        assertTrue(ActionStepSpeechFormatter.paused(en).contains("Paused"))
    }

    @Test
    fun englishFallbacksAndFromTool() {
        val en = AgentLocale.EN
        assertEquals("Opening app", ActionStepSpeechFormatter.openApp("", en))
        assertEquals("Looking for chat chat", ActionStepSpeechFormatter.findChat("", en))
        assertEquals("Looking for contact contact", ActionStepSpeechFormatter.findContact("", en))

        val opened = ActionStepSpeechFormatter.fromTool(
            BuiltinTools.OPEN_APP,
            """{"package":"org.telegram.messenger"}""",
            en,
        )
        assertTrue(opened.contains("Opening"))
        assertTrue(opened.contains("Telegram"))
        assertFalse(opened.contains("Открываю"))

        val click = ActionStepSpeechFormatter.fromTool(
            BuiltinTools.UI_ACTION,
            """{"action":"click","node":36}""",
            en,
        )
        assertEquals("Tapping a control", click)
    }
}
