package ru.vox.core.agent

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StepBudgetPolicyTest {
    @Test
    fun continueAffirmations() {
        listOf("да", "продолжай", "продолжить", "ещё 100", "yes", "continue", "ok").forEach {
            assertTrue(it, StepBudgetPolicy.isContinueAffirmation(it))
        }
    }

    @Test
    fun declines() {
        listOf("нет", "отмена", "no", "stop", "cancel").forEach {
            assertTrue(it, StepBudgetPolicy.isDecline(it))
        }
        assertFalse(StepBudgetPolicy.isDecline("поставь будильник"))
    }
}
