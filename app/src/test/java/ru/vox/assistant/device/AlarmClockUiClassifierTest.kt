package ru.vox.assistant.device

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AlarmClockUiClassifierTest {

    @Test
    fun hyperOsNewAlarmForm_requiresConfirmation() {
        val json =
            """[{"id":1,"text":"Новый будильник","packageName":"com.android.deskclock"},""" +
                """{"id":2,"text":"16:30","packageName":"com.android.deskclock"},""" +
                """{"id":3,"desc":"✓","clickable":true,"packageName":"com.android.deskclock"}]"""
        val result = AlarmClockUiClassifier.classify(
            kind = AlarmClockUiClassifier.Kind.ALARM,
            packageName = "com.android.deskclock",
            screenJson = json,
        )
        assertEquals(AlarmClockUiClassifier.Outcome.UI_CONFIRMATION_REQUIRED, result.outcome)
        assertTrue(result.matchedMarkers.any { it.contains("новый будильник") || it == "✓" })
    }

    @Test
    fun englishNewAlarmForm_requiresConfirmation() {
        val json =
            """[{"id":1,"text":"New alarm"},{"id":2,"text":"Save","clickable":true}]"""
        val result = AlarmClockUiClassifier.classify(
            kind = AlarmClockUiClassifier.Kind.ALARM,
            packageName = "com.google.android.deskclock",
            screenJson = json,
        )
        assertEquals(AlarmClockUiClassifier.Outcome.UI_CONFIRMATION_REQUIRED, result.outcome)
    }

    @Test
    fun alarmsList_isClockUiOpen() {
        val json =
            """[{"id":1,"text":"Будильники"},{"id":2,"text":"07:00"},{"id":3,"text":"16:30"}]"""
        val result = AlarmClockUiClassifier.classify(
            kind = AlarmClockUiClassifier.Kind.ALARM,
            packageName = "com.android.deskclock",
            screenJson = json,
        )
        assertEquals(AlarmClockUiClassifier.Outcome.CLOCK_UI_OPEN, result.outcome)
    }

    @Test
    fun otherApp_isNoClockUi() {
        val json = """[{"id":1,"text":"Chrome","packageName":"com.android.chrome"}]"""
        val result = AlarmClockUiClassifier.classify(
            kind = AlarmClockUiClassifier.Kind.ALARM,
            packageName = "com.android.chrome",
            screenJson = json,
        )
        assertEquals(AlarmClockUiClassifier.Outcome.NO_CLOCK_UI, result.outcome)
    }

    @Test
    fun isLikelyClockPackage_matchesDeskclock() {
        assertTrue(AlarmClockUiClassifier.isLikelyClockPackage("com.android.deskclock"))
        assertTrue(AlarmClockUiClassifier.isLikelyClockPackage("com.coloros.alarmclock"))
        assertFalse(AlarmClockUiClassifier.isLikelyClockPackage("com.android.chrome"))
        assertFalse(AlarmClockUiClassifier.isLikelyClockPackage(null))
    }
}
