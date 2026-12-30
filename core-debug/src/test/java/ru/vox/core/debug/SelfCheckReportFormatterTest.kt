package ru.vox.core.debug

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SelfCheckReportFormatterTest {

    @Test
    fun format_includesHeaderChecksSummaryAndRedactedTail() {
        val header = SelfCheckReportHeader(
            versionName = "1.4.0",
            versionCode = 40,
            androidRelease = "16",
            sdkInt = 36,
            manufacturer = "Xiaomi",
            model = "25042PN24C",
            locale = "ru_RU",
            timezone = "Europe/Moscow",
            timestampIso = "2026-03-25T15:00:00+03:00",
        )
        val items = listOf(
            SelfCheckItem("perms", "Permissions", SelfCheckStatus.PASS, 12, "mic=granted a11y=active"),
            SelfCheckItem("overlay", "Overlay", SelfCheckStatus.WARN, 30, "service=NOT_ACTIVE"),
            SelfCheckItem("tasks", "Tasks", SelfCheckStatus.PASS, 40, "crud=ok"),
            SelfCheckItem("nav", "Safe nav", SelfCheckStatus.SKIP, null, "cancelled"),
        )
        val dirtyLog = buildString {
            appendLine("I/SelfCheck: start")
            appendLine("user: Позвони +79001234567")
            appendLine("api_key=sk-live-SHOULD_NOT_LEAK")
            appendLine("email=secret@example.com")
        }
        val report = SelfCheckReportFormatter.format(
            header = header,
            items = items,
            logTail = dirtyLog,
            lastCrashSection = "--- Last crash ---\nIllegalStateException at Foo.kt:1\nphone=+79998887766\n",
        )

        assertTrue(report.contains("=== Vox Self-Check Report ==="))
        assertTrue(report.contains("Vox 1.4.0 (40)"))
        assertTrue(report.contains("Android 16 (API 36)"))
        assertTrue(report.contains("Xiaomi"))
        assertTrue(report.contains("ru_RU"))
        assertTrue(report.contains("Europe/Moscow"))
        assertTrue(report.contains("[PASS] Permissions"))
        assertTrue(report.contains("[WARN] Overlay"))
        assertTrue(report.contains("Summary: PASS=2 WARN=1 FAIL=0 SKIP=1"))
        assertTrue(report.contains("Log tail:"))
        assertTrue(report.contains("Last crash") || report.contains("IllegalStateException"))

        assertFalse(report.contains("sk-live-SHOULD_NOT_LEAK"))
        assertFalse(report.contains("secret@example.com"))
        assertFalse(report.contains("+79001234567"))
        assertFalse(report.contains("Позвони"))
        assertFalse(report.contains("+79998887766"))
    }

    @Test
    fun fileName_matchesPattern() {
        assertTrue(
            SelfCheckReportFormatter.fileName("20260325-150000")
                .matches(Regex("""vox-self-check-\d{8}-\d{6}\.txt""")),
        )
    }
}
