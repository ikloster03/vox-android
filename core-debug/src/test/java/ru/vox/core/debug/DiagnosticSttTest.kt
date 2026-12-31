package ru.vox.core.debug

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DiagnosticSttTest {

    private val header = DiagnosticReport.Header(
        versionName = "1.0",
        versionCode = 1,
        androidRelease = "16",
        sdkInt = 36,
        manufacturer = "Xiaomi",
        model = "17",
        digitalAssistant = "",
        accessibilityEnabled = true,
        micPermissionGranted = true,
        sttProvider = "tinyasr (model=en-ru-uk, loaded=yes)",
        llmProvider = "test",
    )

    @Test
    fun reportShowsSttEngineAndDownloadedCount() {
        val lines = DiagnosticReport.format(header.copy(downloadedSttModels = 1), "").lines()
        assertTrue("STT: tinyasr (model=en-ru-uk, loaded=yes)" in lines)
        assertTrue("STT models downloaded: 1" in lines)
    }

    @Test
    fun countLineIsOptional() {
        assertFalse(DiagnosticReport.format(header, "").contains("STT models downloaded"))
    }
}
