package ru.vox.core.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Fails when a new state-changing tool is registered without an explicit
 * identity rule in [TurnFailureLedger.EXPLICIT_IDENTITY_TOOLS].
 */
class ToolIdentitySchemaTest {

    @Test
    fun everyStateChangingToolHasExplicitIdentityRule() {
        val registry = SystemApiTools.mergeRegistry(
            BuiltinTools.defaultRegistry(),
            SystemApiTools.tools() + AppFunctionsTools.tools() +
                VoxTasksTools.tools() + VoxNotesTools.tools(),
        )
        val missing = TurnFailureLedger.stateChangingToolsMissingIdentityRule(
            registry.all().map { it.name },
        )
        assertEquals(
            "Add normalizeTarget rules + EXPLICIT_IDENTITY_TOOLS for: $missing",
            emptyList<String>(),
            missing,
        )
    }

    @Test
    fun sendSmsTargetsDifferByRecipient() {
        val a = TurnFailureLedger.actionKey(
            SystemApiTools.SEND_SMS,
            """{"phone_number":"мама","text":"hi"}""",
        )
        val b = TurnFailureLedger.actionKey(
            SystemApiTools.SEND_SMS,
            """{"phone_number":"папа","text":"hi"}""",
        )
        assertTrue(a.contains("мама"))
        assertTrue(b.contains("папа"))
        assertFalse(a == b)
    }

    @Test
    fun unknownToolFallsBackToArgsFingerprint_notBareName() {
        val key = TurnFailureLedger.actionKey(
            "brand_new_mutating_tool",
            """{"target":"alpha","value":1}""",
        )
        assertTrue(key.startsWith("action:brand_new_mutating_tool:"))
        assertTrue(key.contains("target=alpha"))
        assertFalse(key == "action:brand_new_mutating_tool")
    }

    @Test
    fun setTimerAndCreateContactHaveIdentity() {
        assertTrue(
            TurnFailureLedger.actionKey(
                BuiltinTools.SET_TIMER,
                """{"length_seconds":300}""",
            ).contains("sec=300"),
        )
        assertTrue(
            TurnFailureLedger.actionKey(
                SystemApiTools.CREATE_CONTACT,
                """{"name":"Иван","phone":"+1"}""",
            ).contains("иван"),
        )
    }
}
