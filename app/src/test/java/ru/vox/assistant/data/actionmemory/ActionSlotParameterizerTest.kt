package ru.vox.assistant.data.actionmemory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.assistant.data.ActionRecipeSlot

class ActionSlotParameterizerTest {

    @Test
    fun alarmTimeBecomesTimeSlotNotRecipient() {
        val detection = ActionSlotParameterizer.detect(
            action = "click",
            argText = "16",
            userQuery = "поставь будильник на 16:30",
        )
        assertEquals("time", detection.slotName)
        assertEquals("16:30", detection.slots.single().example)

        val intentKey = ActionSlotParameterizer.buildIntentKey(
            userQuery = "поставь будильник на 16:30",
            slotValues = mapOf("time" to "16:30"),
        )
        assertEquals("поставь будильник на {time}", intentKey)
        assertFalse(intentKey.contains("{recipient}"))
        assertFalse(intentKey.contains(":30"))
    }

    @Test
    fun fullTimeArgIsTimeSlot() {
        val detection = ActionSlotParameterizer.detect(
            action = "set_text",
            argText = "16:30",
            userQuery = "поставь будильник на 16:30",
        )
        assertEquals("time", detection.slotName)
        assertEquals("16:30", detection.slots.single().example)
    }

    @Test
    fun digitsAloneAreNeverRecipient() {
        val detection = ActionSlotParameterizer.detect(
            action = "click",
            argText = "42",
            userQuery = "открой чат 42",
        )
        assertTrue(detection.slotName != "recipient")
    }

    @Test
    fun recipientStillWorksForNames() {
        val detection = ActionSlotParameterizer.detect(
            action = "set_text",
            argText = "маме",
            userQuery = "напиши маме привет",
        )
        // set_text → text unless recipient path for non-set_text
        assertEquals("text", detection.slotName)

        val clickRecipient = ActionSlotParameterizer.detect(
            action = "click",
            argText = "маме",
            userQuery = "позвони маме",
        )
        assertEquals("recipient", clickRecipient.slotName)
    }

    @Test
    fun extractSlotsRoundTripForTime() {
        val slots = ActionSlotParameterizer.extractSlots(
            userQuery = "поставь будильник на 7:00",
            intentKey = "поставь будильник на {time}",
            declared = listOf(ActionRecipeSlot(name = "time", required = true)),
        )
        assertNotNull(slots)
        assertEquals("7:00", slots!!["time"])
    }
}
