package ru.vox.feature.a11y

import kotlinx.coroutines.delay

enum class ScreenSettleMode {
    NORMAL,
    FAST,
    NONE,
    ;

    companion object {
        fun parse(raw: String?): ScreenSettleMode {
            return when (raw?.trim()?.lowercase()) {
                null, "", "normal", "default" -> NORMAL
                "fast", "quick" -> FAST
                "none", "skip", "off" -> NONE
                else -> NORMAL
            }
        }
    }
}

data class ScreenSettlePolicy(
    val initialWaitMs: Long,
    val quietPeriodMs: Long,
    val maxWaitMs: Long,
    val pollMs: Long,
) {
    companion object {
        fun forMode(mode: ScreenSettleMode): ScreenSettlePolicy = when (mode) {
            ScreenSettleMode.NORMAL -> ScreenSettlePolicy(
                initialWaitMs = 180L,
                quietPeriodMs = 140L,
                maxWaitMs = 1_100L,
                pollMs = 50L,
            )
            ScreenSettleMode.FAST -> ScreenSettlePolicy(
                initialWaitMs = 60L,
                quietPeriodMs = 80L,
                maxWaitMs = 450L,
                pollMs = 40L,
            )
            ScreenSettleMode.NONE -> ScreenSettlePolicy(
                initialWaitMs = 0L,
                quietPeriodMs = 0L,
                maxWaitMs = 0L,
                pollMs = 0L,
            )
        }
    }
}

/**
 * Lightweight signature of a distilled screen for settle / change detection.
 */
data class ScreenSignature(
    val packageName: String?,
    /** Stable-ish digest of tree content (ids/text/bounds), not a cryptographic hash. */
    val treeFingerprint: String,
) {
    companion object {
        fun from(
            packageName: String?,
            screenJson: String?,
            nodes: List<ScreenDistiller.DistilledNode>? = null,
        ): ScreenSignature {
            val fp = when {
                !nodes.isNullOrEmpty() -> fingerprintNodes(nodes)
                !screenJson.isNullOrBlank() -> {
                    val count = Regex(""""id"\s*:""").findAll(screenJson).count()
                    "json:$count:${screenJson.hashCode()}"
                }
                else -> "empty"
            }
            return ScreenSignature(
                packageName = packageName?.trim()?.ifBlank { null },
                treeFingerprint = fp,
            )
        }

        fun fingerprintNodes(nodes: List<ScreenDistiller.DistilledNode>): String {
            val parts = nodes.joinToString("|") { n ->
                listOf(
                    n.id.toString(),
                    n.text.orEmpty(),
                    n.desc.orEmpty(),
                    n.viewId.orEmpty(),
                    n.cls.orEmpty(),
                    n.left?.toString().orEmpty(),
                    n.top?.toString().orEmpty(),
                    n.right?.toString().orEmpty(),
                    n.bottom?.toString().orEmpty(),
                    n.checked?.toString().orEmpty(),
                ).joinToString(",")
            }
            return "n=${nodes.size};h=${parts.hashCode()}"
        }
    }
}

data class ScreenChangeFlags(
    val windowChanged: Boolean,
    val appChanged: Boolean,
) {
    companion object {
        fun compare(before: ScreenSignature?, after: ScreenSignature?): ScreenChangeFlags {
            if (before == null || after == null) {
                return ScreenChangeFlags(windowChanged = after != null, appChanged = false)
            }
            val appChanged = !packagesEqual(before.packageName, after.packageName)
            val windowChanged = appChanged ||
                before.treeFingerprint != after.treeFingerprint
            return ScreenChangeFlags(windowChanged = windowChanged, appChanged = appChanged)
        }

        private fun packagesEqual(a: String?, b: String?): Boolean {
            val left = a?.trim().orEmpty()
            val right = b?.trim().orEmpty()
            if (left.isEmpty() && right.isEmpty()) return true
            return left.equals(right, ignoreCase = true)
        }
    }
}

enum class DeliveryOutcome {
    SENT,
    NOT_SENT,
    UNKNOWN,
    ;

    fun wireValue(): String = when (this) {
        SENT -> "sent"
        NOT_SENT -> "not_sent"
        UNKNOWN -> "unknown"
    }

    companion object {
        fun fromDispatched(success: Boolean, targetFound: Boolean): DeliveryOutcome = when {
            success && targetFound -> SENT
            !targetFound || !success -> NOT_SENT
            else -> UNKNOWN
        }
    }
}

data class SettleWaitResult(
    val mode: ScreenSettleMode,
    val elapsedMs: Long,
    val aborted: Boolean,
    val settled: Boolean,
    val after: ScreenSignature?,
)

/**
 * Waits for the UI tree to stabilize after an action.
 * Pure orchestration via callbacks — unit-testable without Android framework I/O.
 */
object ScreenSettleWaiter {

    suspend fun waitUntilSettled(
        mode: ScreenSettleMode,
        shouldAbort: () -> Boolean = { false },
        readSignature: suspend () -> ScreenSignature?,
        delayMs: suspend (Long) -> Unit = { delay(it) },
        nowMs: () -> Long = { System.currentTimeMillis() },
        policy: ScreenSettlePolicy = ScreenSettlePolicy.forMode(mode),
    ): SettleWaitResult {
        if (mode == ScreenSettleMode.NONE || policy.maxWaitMs <= 0L) {
            val after = if (shouldAbort()) null else runCatching { readSignature() }.getOrNull()
            return SettleWaitResult(
                mode = mode,
                elapsedMs = 0L,
                aborted = shouldAbort(),
                settled = !shouldAbort(),
                after = after,
            )
        }

        val started = nowMs()
        if (shouldAbort()) {
            return SettleWaitResult(
                mode = mode,
                elapsedMs = 0L,
                aborted = true,
                settled = false,
                after = null,
            )
        }

        if (policy.initialWaitMs > 0L) {
            delayMs(policy.initialWaitMs)
        }
        if (shouldAbort()) {
            return SettleWaitResult(
                mode = mode,
                elapsedMs = nowMs() - started,
                aborted = true,
                settled = false,
                after = runCatching { readSignature() }.getOrNull(),
            )
        }

        var last = runCatching { readSignature() }.getOrNull()
        var quietStartedAt = nowMs()
        val deadline = started + policy.maxWaitMs

        while (nowMs() < deadline) {
            if (shouldAbort()) {
                return SettleWaitResult(
                    mode = mode,
                    elapsedMs = nowMs() - started,
                    aborted = true,
                    settled = false,
                    after = last,
                )
            }
            val poll = policy.pollMs.coerceAtLeast(10L)
            delayMs(poll)
            if (shouldAbort()) {
                return SettleWaitResult(
                    mode = mode,
                    elapsedMs = nowMs() - started,
                    aborted = true,
                    settled = false,
                    after = last,
                )
            }
            val current = runCatching { readSignature() }.getOrNull()
            if (current != null && last != null &&
                current.treeFingerprint == last.treeFingerprint &&
                packagesEqual(current.packageName, last.packageName)
            ) {
                if (nowMs() - quietStartedAt >= policy.quietPeriodMs) {
                    return SettleWaitResult(
                        mode = mode,
                        elapsedMs = nowMs() - started,
                        aborted = false,
                        settled = true,
                        after = current,
                    )
                }
            } else {
                last = current ?: last
                quietStartedAt = nowMs()
            }
        }

        return SettleWaitResult(
            mode = mode,
            elapsedMs = nowMs() - started,
            aborted = false,
            settled = last != null,
            after = last,
        )
    }

    private fun packagesEqual(a: String?, b: String?): Boolean {
        val left = a?.trim().orEmpty()
        val right = b?.trim().orEmpty()
        if (left.isEmpty() && right.isEmpty()) return true
        return left.equals(right, ignoreCase = true)
    }
}
