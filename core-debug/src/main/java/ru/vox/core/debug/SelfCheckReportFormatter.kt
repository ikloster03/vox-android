package ru.vox.core.debug

/**
 * Formats a PII-free Self-Check report. Every section is passed through [SelfCheckRedactor].
 */
object SelfCheckReportFormatter {

    fun format(
        header: SelfCheckReportHeader,
        items: List<SelfCheckItem>,
        logTail: String = "",
        lastCrashSection: String? = null,
    ): String {
        val summary = SelfCheckSummary.from(items)
        val raw = buildString {
            appendLine("=== Vox Self-Check Report ===")
            appendLine("Generated: ${header.timestampIso}")
            appendLine("Vox ${header.versionName} (${header.versionCode})")
            appendLine("Android ${header.androidRelease} (API ${header.sdkInt})")
            appendLine("Device: ${header.manufacturer} ${header.model}")
            appendLine("Locale: ${header.locale}")
            appendLine("Timezone: ${header.timezone}")
            appendLine("---")
            appendLine("Checks:")
            for (item in items) {
                val dur = item.durationMs?.let { "${it}ms" } ?: "-"
                val note = item.note.trim().ifBlank { "-" }
                appendLine("- [${item.status}] ${item.title} · $dur · $note")
            }
            appendLine("---")
            appendLine(
                "Summary: PASS=${summary.pass} WARN=${summary.warn} " +
                    "FAIL=${summary.fail} SKIP=${summary.skip}",
            )
            appendLine("---")
            appendLine("Log tail:")
            if (logTail.isBlank()) {
                appendLine("(empty)")
            } else {
                append(logTail)
                if (!logTail.endsWith("\n")) appendLine()
            }
            lastCrashSection?.takeIf { it.isNotBlank() }?.let { section ->
                appendLine("---")
                append(section)
                if (!section.endsWith("\n")) appendLine()
            }
        }
        return SelfCheckRedactor.redact(raw)
    }

    fun fileName(timestampCompact: String): String =
        "vox-self-check-$timestampCompact.txt"
}
