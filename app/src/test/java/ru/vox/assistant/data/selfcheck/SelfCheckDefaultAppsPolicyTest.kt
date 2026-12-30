package ru.vox.assistant.data.selfcheck

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.core.debug.SelfCheckStatus

class SelfCheckDefaultAppsPolicyTest {

    private val categories = listOf(
        "messenger",
        "sms",
        "mail",
        "calls_contacts",
        "tasks",
        "notes",
        "clocks",
    )

    @Test
    fun allAssignedAndInstalled_passAndHidePreflight() {
        val evaluation = SelfCheckDefaultAppsPolicy.evaluate(
            categoryIds = categories,
            resolvedInstalled = categories.toSet(),
            storedUninstalled = emptySet(),
        )
        assertEquals(SelfCheckStatus.PASS, evaluation.status)
        assertEquals(7, evaluation.assigned)
        assertEquals(7, evaluation.total)
        assertTrue(evaluation.missing.isEmpty())
        assertTrue(evaluation.uninstalled.isEmpty())
        assertFalse(evaluation.showPreflight)
        assertTrue(evaluation.note.contains("assigned=7/7"))
        assertTrue(evaluation.note.contains("missing=[]"))
    }

    @Test
    fun missingAndUninstalled_warnWithExactSlugs() {
        val evaluation = SelfCheckDefaultAppsPolicy.evaluate(
            categoryIds = categories,
            resolvedInstalled = setOf("tasks", "notes", "clocks"),
            storedUninstalled = setOf("messenger"),
        )
        assertEquals(SelfCheckStatus.WARN, evaluation.status)
        assertTrue(evaluation.showPreflight)
        assertEquals(listOf("sms", "mail", "calls_contacts"), evaluation.missing)
        assertEquals(listOf("messenger"), evaluation.uninstalled)
        assertTrue(evaluation.note.contains("missing=[sms,mail,calls_contacts]"))
        assertTrue(evaluation.note.contains("uninstalled=[messenger]"))
        assertFalse(evaluation.note.contains("@"))
        assertFalse(evaluation.note.contains("Telegram"))
    }

    @Test
    fun preflightSlugSummary_joinsDistinct() {
        val summary = SelfCheckDefaultAppsPolicy.preflightSlugSummary(
            missing = listOf("mail", "sms"),
            uninstalled = listOf("messenger", "mail"),
        )
        assertEquals("mail, sms, messenger", summary)
    }
}
