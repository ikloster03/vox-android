package ru.vox.feature.a11y

/**
 * Suppresses consecutive identical accessibility snapshot log lines so lockscreen /
 * empty systemui spam does not fill the diagnostics ring buffer.
 *
 * Logs again immediately when the signature changes, or at most once per
 * [minRepeatIntervalMs] with a repeat counter while the signature stays the same.
 */
class A11ySnapshotLogDeduper(
    private val minRepeatIntervalMs: Long = DEFAULT_REPEAT_INTERVAL_MS,
    private val nowMs: () -> Long = { System.currentTimeMillis() },
) {
    data class Signature(
        val packageName: String,
        val windowCount: Int,
        val nodeCount: Int,
        val bytes: Int,
    )

    data class Decision(
        val shouldLog: Boolean,
        val message: String,
    )

    private var lastSignature: Signature? = null
    private var lastLoggedAtMs: Long = 0L
    private var suppressedCount: Int = 0

    fun evaluate(signature: Signature): Decision {
        val base =
            "snapshot pkg=${signature.packageName} windows=${signature.windowCount} " +
                "nodes≈${signature.nodeCount} bytes=${signature.bytes}"
        val previous = lastSignature
        val now = nowMs()
        if (previous == null || previous != signature) {
            val prefix = if (suppressedCount > 0) {
                val n = suppressedCount
                suppressedCount = 0
                "(skipped $n identical) "
            } else {
                ""
            }
            lastSignature = signature
            lastLoggedAtMs = now
            return Decision(shouldLog = true, message = prefix + base)
        }
        suppressedCount += 1
        if (now - lastLoggedAtMs >= minRepeatIntervalMs) {
            val count = suppressedCount
            suppressedCount = 0
            lastLoggedAtMs = now
            return Decision(
                shouldLog = true,
                message = "$base (repeated ×$count since last log)",
            )
        }
        return Decision(shouldLog = false, message = base)
    }

    fun reset() {
        lastSignature = null
        lastLoggedAtMs = 0L
        suppressedCount = 0
    }

    companion object {
        const val DEFAULT_REPEAT_INTERVAL_MS: Long = 60_000L
    }
}
