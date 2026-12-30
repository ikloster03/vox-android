package ru.vox.core.debug

/**
 * Shared Self-Check result models (pure JVM — used by runner + report formatter + tests).
 */
enum class SelfCheckStatus {
    PENDING,
    RUNNING,
    PASS,
    WARN,
    FAIL,
    SKIP,
}

data class SelfCheckItem(
    val id: String,
    val title: String,
    val status: SelfCheckStatus = SelfCheckStatus.PENDING,
    val durationMs: Long? = null,
    val note: String = "",
)

data class SelfCheckSummary(
    val pass: Int,
    val warn: Int,
    val fail: Int,
    val skip: Int,
    val pending: Int = 0,
    val running: Int = 0,
) {
    companion object {
        fun from(items: List<SelfCheckItem>): SelfCheckSummary {
            var pass = 0
            var warn = 0
            var fail = 0
            var skip = 0
            var pending = 0
            var running = 0
            for (item in items) {
                when (item.status) {
                    SelfCheckStatus.PASS -> pass++
                    SelfCheckStatus.WARN -> warn++
                    SelfCheckStatus.FAIL -> fail++
                    SelfCheckStatus.SKIP -> skip++
                    SelfCheckStatus.PENDING -> pending++
                    SelfCheckStatus.RUNNING -> running++
                }
            }
            return SelfCheckSummary(pass, warn, fail, skip, pending, running)
        }
    }
}

data class SelfCheckReportHeader(
    val versionName: String,
    val versionCode: Int,
    val androidRelease: String,
    val sdkInt: Int,
    val manufacturer: String,
    val model: String,
    val locale: String,
    val timezone: String,
    val timestampIso: String,
)
