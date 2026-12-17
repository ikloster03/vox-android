package ru.vox.core.debug

/**
 * Builds a shareable diagnostic dump: device/app header + ring-buffer lines.
 */
object DiagnosticReport {
    data class Header(
        val versionName: String,
        val versionCode: Int,
        val androidRelease: String,
        val sdkInt: Int,
        val manufacturer: String,
        val model: String,
        val digitalAssistant: String,
        val accessibilityEnabled: Boolean,
        val micPermissionGranted: Boolean,
        val sttProvider: String,
        val llmProvider: String,
    )

    fun format(header: Header, logLines: String = VoxDebugLog.formatLines()): String = buildString {
        appendLine("=== Vox diagnostics ===")
        appendLine("Vox ${header.versionName} (${header.versionCode})")
        appendLine("Android ${header.androidRelease} (API ${header.sdkInt})")
        appendLine("Device: ${header.manufacturer} ${header.model}")
        appendLine("Digital assistant: ${header.digitalAssistant.ifBlank { "не задан" }}")
        appendLine("Accessibility: ${if (header.accessibilityEnabled) "on" else "off"}")
        appendLine("Mic permission: ${if (header.micPermissionGranted) "granted" else "denied"}")
        appendLine("STT: ${header.sttProvider}")
        appendLine("LLM: ${header.llmProvider}")
        appendLine("Log entries: ${VoxDebugLog.size()}")
        appendLine("---")
        if (logLines.isBlank()) {
            appendLine("(empty)")
        } else {
            append(logLines)
            if (!logLines.endsWith("\n")) appendLine()
        }
    }
}
