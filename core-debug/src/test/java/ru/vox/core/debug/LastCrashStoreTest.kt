package ru.vox.core.debug

import java.io.File
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class LastCrashStoreTest {

    @get:Rule
    val tmp = TemporaryFolder()

    @Before
    fun setUp() {
        LastCrashStore.init(tmp.root)
        LastCrashStore.clear()
    }

    @Test
    fun record_andFormatSection_includesException() {
        LastCrashStore.record(
            thread = Thread.currentThread(),
            error = IllegalStateException("overlay boom"),
        )
        val section = LastCrashStore.formatSection()
        assertNotNull(section)
        assertTrue(section!!.startsWith("--- Last crash ---"))
        assertTrue(section.contains("IllegalStateException"))
        assertTrue(section.contains("overlay boom"))
        assertTrue(section.contains("stacktrace:"))
    }

    @Test
    fun clear_removesFile() {
        LastCrashStore.record(Thread.currentThread(), RuntimeException("x"))
        assertNotNull(LastCrashStore.readRaw())
        LastCrashStore.clear()
        assertNull(LastCrashStore.readRaw())
        assertNull(LastCrashStore.formatSection())
    }

    @Test
    fun diagnosticReport_appendsLastCrashSection() {
        LastCrashStore.record(Thread.currentThread(), RuntimeException("fatal overlay"))
        val report = DiagnosticReport.format(
            DiagnosticReport.Header(
                versionName = "0.22.0",
                versionCode = 2200,
                androidRelease = "16",
                sdkInt = 36,
                manufacturer = "Xiaomi",
                model = "25113PN0EG",
                digitalAssistant = "ru.vox.assistant/.voice.VoxVoiceInteractionService",
                accessibilityEnabled = true,
                accessibilityServiceActive = false,
                micPermissionGranted = true,
                sttProvider = "android-speech-recognizer",
                llmProvider = "deepseek",
                lastCrashSection = LastCrashStore.formatSection(),
            ),
            logLines = "",
        )
        assertTrue(report.contains("Accessibility: on (service=NOT_ACTIVE — rebound needed)"))
        assertTrue(report.contains("--- Last crash ---"))
        assertTrue(report.contains("fatal overlay"))
        assertFalse(report.contains("api_key"))
    }

    @Test
    fun formatAccessibilityLine_distinguishesBindState() {
        assertTrue(
            DiagnosticReport.formatAccessibilityLine(false, null).contains("off"),
        )
        assertTrue(
            DiagnosticReport.formatAccessibilityLine(true, true).contains("service=active"),
        )
        assertTrue(
            DiagnosticReport.formatAccessibilityLine(true, false)
                .contains("NOT_ACTIVE"),
        )
    }

    @Test
    fun writesUnderConfiguredFilesDir() {
        LastCrashStore.record(Thread.currentThread(), Exception("disk"))
        val file = File(tmp.root, LastCrashStore.FILE_NAME)
        assertTrue(file.exists())
        assertTrue(file.readText().contains("disk"))
    }
}
