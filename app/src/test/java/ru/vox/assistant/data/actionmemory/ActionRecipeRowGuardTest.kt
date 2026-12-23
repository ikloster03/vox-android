package ru.vox.assistant.data.actionmemory

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.assistant.data.ActionNodeSelector
import ru.vox.assistant.data.ActionRecipeStep
import ru.vox.feature.a11y.ScreenDistiller

class ActionRecipeRowGuardTest {

    private fun alarmNodes() = listOf(
        ScreenDistiller.DistilledNode(
            id = 3,
            desc = "Будильник",
            cls = "SlidingButton",
            clickable = true,
            checked = true,
            left = 981,
            top = 1321,
            right = 1133,
            bottom = 1420,
            row = "12:00, По будням | мит",
        ),
        ScreenDistiller.DistilledNode(
            id = 6,
            desc = "Будильник",
            cls = "SlidingButton",
            clickable = true,
            checked = true,
            left = 981,
            top = 1501,
            right = 1133,
            bottom = 1600,
            row = "16:30, Однократно",
        ),
    )

    private fun toggleStep(rowContext: String? = null) = ActionRecipeStep(
        ordinal = 2,
        actionType = "click",
        humanLabel = "Нажимаю Будильник",
        selector = ActionNodeSelector(
            desc = "Будильник",
            cls = "SlidingButton",
            clickable = true,
            checkable = true,
            bounds = "981,1501,1133,1600",
        ),
        rowContext = rowContext,
    )

    @Test
    fun legacyAmbiguousToggleWithoutRow_abortsBeforeClick() {
        val withQueryTime = ActionRecipeRowGuard.resolveClickTarget(
            step = toggleStep(rowContext = null),
            liveNodes = alarmNodes(),
            slotValues = emptyMap(),
            userQueryHint = "Отмени будильник на 16:30",
        )
        assertNull(withQueryTime.node)
        assertEquals("ambiguous_list_click_missing_row", withQueryTime.abortReason)
    }

    @Test
    fun rowContextUniquelyMatches1630() {
        val result = ActionRecipeRowGuard.resolveClickTarget(
            step = toggleStep(rowContext = "{time}"),
            liveNodes = alarmNodes(),
            slotValues = mapOf("time" to "16:30"),
            userQueryHint = "Отмени будильник на 16:30",
        )
        assertEquals(6, result.node?.id)
        assertNull(result.abortReason)
    }

    @Test
    fun rowContextMismatchAborts() {
        val result = ActionRecipeRowGuard.resolveClickTarget(
            step = toggleStep(rowContext = "99:99"),
            liveNodes = alarmNodes(),
            slotValues = emptyMap(),
        )
        assertNull(result.node)
        assertTrue(result.abortReason!!.startsWith("ambiguous_list_click_row"))
    }
}
