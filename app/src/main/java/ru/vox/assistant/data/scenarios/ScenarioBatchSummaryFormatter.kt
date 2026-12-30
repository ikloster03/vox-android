package ru.vox.assistant.data.scenarios

import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import ru.vox.core.debug.SelfCheckRedactor

/**
 * Formats and redacts a scenario batch report for sharing.
 * Technical fields only: scenario ids, category slugs, packages, statuses.
 */
object ScenarioBatchSummaryFormatter {

    const val SHARED_SUBDIR = "shared_scenario_batch"

    fun format(summary: ScenarioBatchSummary, localeIsRu: Boolean = true): String {
        val sb = StringBuilder()
        sb.appendLine(
            if (localeIsRu) {
                "=== Отчёт сценариев Vox ==="
            } else {
                "=== Vox scenarios report ==="
            },
        )
        sb.appendLine("batch_status=${summary.batchStatus.name}")
        sb.appendLine("version=${sanitize(summary.voxVersion ?: "unknown", 32)}")
        sb.appendLine("versionCode=${summary.voxVersionCode ?: -1}")
        sb.appendLine("device_profile=${sanitize(summary.deviceProfile ?: "unknown", 80)}")
        sb.appendLine("verified_profile=${sanitize(summary.verifiedProfile, 80)}")
        sb.appendLine("pack_version=${BuiltinScenarioPacks.BUILTIN_PACK_VERSION}")
        sb.appendLine("scenarios=${summary.results.size}")
        sb.appendLine("skipped=${summary.skipped.size}")
        sb.appendLine("duration_s=${seconds(summary.totalDurationMs)}")
        val counts = summary.results.groupingBy { it.status.name }.eachCount()
        if (counts.isNotEmpty()) {
            sb.appendLine(
                "status_counts=" + counts.entries
                    .sortedBy { it.key }
                    .joinToString(",") { "${it.key}:${it.value}" },
            )
        }
        sb.appendLine("---")
        summary.results.forEachIndexed { index, item ->
            sb.appendLine(
                buildString {
                    append(index + 1).append(". ")
                    append("id=").append(sanitize(item.scenarioId, 80))
                    append(" category=").append(sanitize(item.categoryId, 40))
                    if (!item.packageName.isNullOrBlank()) {
                        append(" pkg=").append(sanitize(item.packageName, 120))
                    }
                    append(" status=").append(item.status.name)
                    append(" duration_s=").append(seconds(item.durationMs))
                    append(" cleanup=").append(item.cleanupStatus.name)
                    append(" media_paused=").append(sanitize(item.mediaPaused, 8))
                    append(" app_closed=").append(sanitize(item.appClosed, 8))
                    append(" closed_via=").append(sanitize(item.closedVia, 20))
                    append(" pip_left=").append(sanitize(item.pipLeft, 8))
                    append(" media_notification=").append(sanitize(item.mediaNotification, 12))
                    append(" profile=").append(sanitize(item.profile ?: summary.deviceProfile ?: "unknown", 48))
                    append(" strategy=").append(sanitize(item.strategy ?: "generic", 32))
                    append(" needs_calibration=").append(item.needsCalibration)
                    if (!item.cleanupDetail.isNullOrBlank()) {
                        append(" cleanup_detail=").append(clipDetail(item.cleanupDetail))
                    }
                    if (!item.verifierDetail.isNullOrBlank()) {
                        append(" verifier=").append(code(item.verifierDetail))
                    }
                    if (!item.error.isNullOrBlank()) {
                        append(" error=").append(code(item.error))
                    }
                    if (!item.leftover.isNullOrBlank()) {
                        append(" leftover=").append(code(item.leftover))
                    }
                    if (!item.diag.isNullOrBlank()) {
                        append(" diag=").append(sanitizeDiag(item.diag))
                    }
                },
            )
            if (item.steps.isNotEmpty()) {
                sb.appendLine(
                    "   steps=" + item.steps.joinToString(",") { "${code(it.stepId)}:${it.status.name}" },
                )
            }
        }
        if (summary.skipped.isNotEmpty()) {
            sb.appendLine("---")
            sb.appendLine(if (localeIsRu) "Пропущенные:" else "Skipped:")
            summary.skipped.forEachIndexed { index, skip ->
                sb.appendLine(
                    buildString {
                        append("S").append(index + 1).append(". ")
                        append("id=").append(sanitize(skip.scenarioId, 80))
                        append(" category=").append(sanitize(skip.categoryId, 40))
                        if (!skip.packageName.isNullOrBlank()) {
                            append(" pkg=").append(sanitize(skip.packageName, 120))
                        }
                        append(" reason=").append(sanitize(skip.reason, 40))
                    },
                )
            }
        }
        sb.appendLine("---")
        sb.appendLine("apps_left_open=[${summary.appsLeftOpen.joinToString(",") { sanitize(it, 80) }}]")
        sb.appendLine(
            "clock_leftovers=[${summary.clockLeftovers.joinToString(",") { code(it) }}]",
        )
        sb.appendLine("generated_at=${isoUtc(summary.finishedAtMs)}")
        return sb.toString()
    }

    fun formatRedacted(summary: ScenarioBatchSummary, localeIsRu: Boolean = true): String =
        redact(format(summary, localeIsRu))

    fun redact(raw: String): String = SelfCheckRedactor.redact(raw)

    /**
     * Only machine codes leave the device; free text is replaced.
     * Compound reasons (`a;b`) are split and each part is checked against [CODE].
     */
    internal fun code(value: String): String {
        val parts = value.split(';').map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) return "redacted"
        return parts.joinToString(";") { part -> if (CODE.matches(part)) part else "redacted" }
    }

    /**
     * Keep complete comma-separated cleanup tokens. Never cut a code in half.
     * Machine-code details are kept in full so compound reasons such as
     * `notification_access_off;package_notification_unmatched` are not dropped
     * by the old 120-char cut. Mixed/personal text still clips on token bounds.
     */
    internal fun clipDetail(raw: String, max: Int = 120): String {
        val cleaned = raw.replace('\n', ' ').replace('\r', ' ')
        val parts = cleaned.split(',').map { it.trim() }.filter { it.isNotEmpty() }
        if (parts.isEmpty()) return ""
        if (parts.all { isMachineDetailToken(it) }) {
            return parts.joinToString(",")
        }
        val out = mutableListOf<String>()
        var len = 0
        for (part in parts) {
            val add = if (out.isEmpty()) part.length else part.length + 1
            if (out.isNotEmpty() && len + add > max) break
            out += part
            len += add
        }
        return out.joinToString(",")
    }

    /** Comma-token that is a machine code, `key=value`, or `;`-joined codes. */
    private fun isMachineDetailToken(part: String): Boolean {
        if (part.any { it in '\u0400'..'\u04FF' } || part.contains(' ')) return false
        if ('=' in part) {
            val key = part.substringBefore('=')
            val value = part.substringAfter('=')
            return CODE.matches(key) && DETAIL_VALUE.matches(value)
        }
        return code(part) == part
    }

    private val DETAIL_VALUE = Regex("[a-z0-9_.;/]{1,64}")

    private val CODE = Regex("[a-z0-9_.]{1,48}")

    /**
     * Compact privacy-safe diagnostics: keep tokens like `tabs=4`, `ids=a,b`,
     * drop anything that looks like free text / personal content.
     */
    internal fun sanitizeDiag(raw: String, max: Int = 240): String {
        val cleaned = raw.replace('\n', ' ').replace('\r', ' ')
            .split(';')
            .map { it.trim() }
            .filter { part ->
                part.isNotEmpty() && DIAG_TOKEN.matches(part.substringBefore('=').trim()) &&
                    part.length <= 80 && !looksPersonal(part)
            }
            .joinToString(";")
        return cleaned.take(max)
    }

    private fun looksPersonal(part: String): Boolean {
        val v = part.substringAfter('=', "")
        if (v.isEmpty()) return false
        // Cyrillic or spaces in values usually means a label/name leaked in.
        return v.any { it in '\u0400'..'\u04FF' } || v.contains(' ')
    }

    private val DIAG_TOKEN = Regex("[a-z0-9_]+")

    private fun sanitize(value: String, max: Int): String =
        value.replace('\n', ' ').replace('\r', ' ').take(max)

    private fun seconds(ms: Long): String =
        String.format(Locale.US, "%.1f", ms.coerceAtLeast(0L) / 1000.0)

    private fun isoUtc(ms: Long): String {
        val fmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        fmt.timeZone = TimeZone.getTimeZone("UTC")
        return fmt.format(Date(ms))
    }
}
