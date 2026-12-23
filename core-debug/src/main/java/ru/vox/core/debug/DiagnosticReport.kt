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
        val onDeviceLlm: OnDeviceLlmStatus? = null,
    )

    data class OnDeviceLlmStatus(
        val executionMode: String,
        val engineId: String,
        val activeModelId: String?,
        val downloadedCount: Int,
        val lastError: String?,
        val lastLatencyMs: Long?,
    )

    fun format(
        header: Header,
        logLines: String = VoxDebugLog.formatLinesForExport(),
    ): String = buildString {
        appendLine("=== Vox diagnostics ===")
        appendLine("Vox ${header.versionName} (${header.versionCode})")
        appendLine("Android ${header.androidRelease} (API ${header.sdkInt})")
        appendLine("Device: ${header.manufacturer} ${header.model}")
        appendLine("Digital assistant: ${header.digitalAssistant.ifBlank { "не задан" }}")
        appendLine("Accessibility: ${if (header.accessibilityEnabled) "on" else "off"}")
        appendLine("Mic permission: ${if (header.micPermissionGranted) "granted" else "denied"}")
        appendLine("STT: ${header.sttProvider}")
        appendLine("LLM: ${header.llmProvider}")
        header.onDeviceLlm?.let { status ->
            appendLine("On-device LLM mode: ${status.executionMode}")
            appendLine("On-device LLM engine: ${status.engineId}")
            appendLine(
                "On-device LLM active model: ${status.activeModelId?.ifBlank { null } ?: "none"}",
            )
            appendLine("On-device LLM downloaded: ${status.downloadedCount}")
            appendLine("On-device LLM last error: ${status.lastError ?: "none"}")
            appendLine(
                "On-device LLM last latency ms: ${status.lastLatencyMs?.toString() ?: "n/a"}",
            )
        }
        appendLine("Log entries: ${VoxDebugLog.size()} (export capped to newest tail)")
        appendLine("---")
        if (logLines.isBlank()) {
            appendLine("(empty)")
        } else {
            append(logLines)
            if (!logLines.endsWith("\n")) appendLine()
        }
    }
}
