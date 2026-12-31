package ru.vox.core.debug

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class VoxDebugLogTest {

    @Before
    fun setUp() {
        VoxDebugLog.clear()
        VoxDebugLog.setCapacity(VoxDebugLog.DEFAULT_CAPACITY)
    }

    @Test
    fun ringBuffer_dropsOldestWhenOverCapacity() {
        VoxDebugLog.setCapacity(3)
        VoxDebugLog.i("t", "one")
        VoxDebugLog.i("t", "two")
        VoxDebugLog.i("t", "three")
        VoxDebugLog.i("t", "four")

        val messages = VoxDebugLog.snapshot().map { it.message }
        assertEquals(listOf("two", "three", "four"), messages)
        assertEquals(3, VoxDebugLog.size())
    }

    @Test
    fun formatLines_includesLevelTagAndMessage() {
        VoxDebugLog.w("STT", "ready")
        val line = VoxDebugLog.formatLines()
        assertTrue(line.contains("W/STT: ready"))
        assertTrue(Regex("""\d{2}:\d{2}:\d{2}\.\d{3}""").containsMatchIn(line))
    }

    @Test
    fun log_redactsApiKeysAndBearerTokens() {
        VoxDebugLog.i(
            "LLM",
            "Authorization: Bearer sk-secret-key-12345 api_key=super-secret-value",
        )
        val text = VoxDebugLog.formatLines()
        assertFalse(text.contains("sk-secret-key-12345"))
        assertFalse(text.contains("super-secret-value"))
        assertTrue(text.contains("***"))
    }

    @Test
    fun clear_emptiesBuffer() {
        VoxDebugLog.d("x", "a")
        VoxDebugLog.clear()
        assertEquals(0, VoxDebugLog.size())
        assertEquals("", VoxDebugLog.formatLines())
    }

    @Test
    fun formatLinesForExport_keepsNewestTailWhenCapped() {
        VoxDebugLog.setCapacity(500)
        repeat(20) { i ->
            VoxDebugLog.i("A11y", "snapshot old-$i")
        }
        VoxDebugLog.e("Agent", "zero-tool hallucination incident")
        val exported = VoxDebugLog.formatLinesForExport(maxEntries = 5, maxChars = 12_000)
        assertTrue(exported.contains("omitted"))
        assertTrue(exported.contains("zero-tool hallucination incident"))
        assertTrue(exported.contains("snapshot old-19") || exported.contains("snapshot old-18"))
        assertFalse(exported.contains("snapshot old-0"))
        // Newest line must appear at the end of the export body.
        val lastLine = exported.trim().lines().last()
        assertTrue(lastLine.contains("zero-tool hallucination incident"))
    }

    @Test
    fun formatLinesForExport_respectsCharCapFromTail() {
        VoxDebugLog.setCapacity(100)
        repeat(10) { i ->
            VoxDebugLog.i("Pad", "x".repeat(80) + "-$i")
        }
        VoxDebugLog.w("Tail", "KEEP_ME")
        val exported = VoxDebugLog.formatLinesForExport(maxEntries = 50, maxChars = 200)
        assertTrue(exported.contains("KEEP_ME"))
        assertTrue(exported.contains("omitted"))
        assertTrue(exported.trim().lines().last().contains("KEEP_ME"))
    }

    @Test
    fun diagnosticReport_prependsHeader() {
        VoxDebugLog.i("App", "boot")
        val report = DiagnosticReport.format(
            DiagnosticReport.Header(
                versionName = "0.2.0",
                versionCode = 200,
                androidRelease = "15",
                sdkInt = 35,
                manufacturer = "Xiaomi",
                model = "23127PN0CC",
                digitalAssistant = "ru.vox.assistant/.voice.VoxVoiceInteractionService",
                accessibilityEnabled = true,
                accessibilityServiceActive = true,
                micPermissionGranted = true,
                sttProvider = "android-speech-recognizer",
                llmProvider = "deepseek",
            ),
        )
        assertTrue(report.startsWith("=== Vox diagnostics ==="))
        assertTrue(report.contains("Vox 0.2.0 (200)"))
        assertTrue(report.contains("Xiaomi"))
        assertTrue(report.contains("Accessibility: on (service=active)"))
        assertTrue(report.contains("I/App: boot"))
        assertFalse(report.contains("Bearer "))
    }

    @Test
    fun actionOverlayAndActionStep_appearInDiagnosticsExport() {
        VoxDebugLog.i("ActionStep", "state=RUNNING instruction=Открой настройки")
        VoxDebugLog.i("ActionOverlay", "skip — service not active state=RUNNING label=Выполняю…")
        VoxDebugLog.e("ActionOverlay", "attach failed: BadTokenException: token null")
        val report = DiagnosticReport.format(
            DiagnosticReport.Header(
                versionName = "0.8.1",
                versionCode = 801,
                androidRelease = "16",
                sdkInt = 36,
                manufacturer = "Xiaomi",
                model = "25113PN0EG",
                digitalAssistant = "ru.vox.assistant/ru.vox.feature.voice.VoxVoiceInteractionService",
                accessibilityEnabled = true,
                accessibilityServiceActive = false,
                micPermissionGranted = true,
                sttProvider = "android-speech-recognizer",
                llmProvider = "DEEPSEEK/deepseek-chat",
            ),
        )
        assertTrue(report.contains("Accessibility: on (service=NOT_ACTIVE — rebound needed)"))
        assertTrue(report.contains("I/ActionStep: state=RUNNING"))
        assertTrue(report.contains("I/ActionOverlay: skip — service not active"))
        assertTrue(report.contains("E/ActionOverlay: attach failed"))
    }
}
