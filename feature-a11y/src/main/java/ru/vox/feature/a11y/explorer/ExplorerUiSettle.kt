package ru.vox.feature.a11y.explorer

/**
 * Event-driven UI settle for App Explorer (JVM-pure, injectable clock/sleep).
 * Used after every action and for the first stable snapshot wait.
 */
object ExplorerUiSettle {

    data class Result(
        val elapsedMs: Long,
        val settled: Boolean,
        val fingerprint: String?,
        val aborted: Boolean = false,
    )

    /**
     * Wait until [readFingerprint] is stable for [quietMs], honoring [minMs]/[maxMs].
     * Stability = two consecutive equal fingerprints (polled) lasting [quietMs].
     */
    fun waitUntilSettled(
        minMs: Long = 300L,
        maxMs: Long = 2_500L,
        quietMs: Long = 400L,
        pollMs: Long = 50L,
        readFingerprint: () -> String?,
        sleepMs: (Long) -> Unit = { ms -> Thread.sleep(ms) },
        nowMs: () -> Long = { System.currentTimeMillis() },
        shouldAbort: () -> Boolean = { false },
    ): Result {
        val started = nowMs()
        if (shouldAbort()) {
            return Result(elapsedMs = 0L, settled = false, fingerprint = null, aborted = true)
        }
        if (maxMs <= 0L) {
            val fp = runCatching { readFingerprint() }.getOrNull()
            return Result(elapsedMs = 0L, settled = fp != null, fingerprint = fp)
        }
        val minWait = minMs.coerceAtLeast(0L).coerceAtMost(maxMs)
        if (minWait > 0L) {
            sleepMs(minWait)
        }
        if (shouldAbort()) {
            return Result(
                elapsedMs = nowMs() - started,
                settled = false,
                fingerprint = runCatching { readFingerprint() }.getOrNull(),
                aborted = true,
            )
        }

        var last = runCatching { readFingerprint() }.getOrNull()
        var quietStarted = nowMs()
        val deadline = started + maxMs.coerceAtLeast(minWait)
        val poll = pollMs.coerceAtLeast(10L)

        while (nowMs() < deadline) {
            if (shouldAbort()) {
                return Result(
                    elapsedMs = nowMs() - started,
                    settled = false,
                    fingerprint = last,
                    aborted = true,
                )
            }
            sleepMs(poll.coerceAtMost((deadline - nowMs()).coerceAtLeast(1L)))
            if (shouldAbort()) {
                return Result(
                    elapsedMs = nowMs() - started,
                    settled = false,
                    fingerprint = last,
                    aborted = true,
                )
            }
            val current = runCatching { readFingerprint() }.getOrNull()
            if (current != null && current == last) {
                if (nowMs() - quietStarted >= quietMs) {
                    return Result(
                        elapsedMs = nowMs() - started,
                        settled = true,
                        fingerprint = current,
                    )
                }
            } else {
                last = current ?: last
                quietStarted = nowMs()
            }
        }

        // Max wait reached on a continuously animating screen: proceed anyway.
        return Result(
            elapsedMs = nowMs() - started,
            settled = last != null,
            fingerprint = last,
        )
    }

    /**
     * Wait for target package + non-empty stable snapshot.
     * Stable = two consecutive equal [nodeCountHash] values (or quiet period).
     */
    fun waitForStableTargetSnapshot(
        timeoutMs: Long = 5_000L,
        quietMs: Long = 600L,
        pollMs: Long = 100L,
        isTargetForeground: (ExplorerScreenSnapshot) -> Boolean,
        isNonEmpty: (ExplorerScreenSnapshot) -> Boolean = { it.nodes.isNotEmpty() },
        readSnapshot: () -> ExplorerScreenSnapshot,
        sleepMs: (Long) -> Unit = { ms -> Thread.sleep(ms) },
        nowMs: () -> Long = { System.currentTimeMillis() },
        shouldAbort: () -> Boolean = { false },
    ): Result {
        val started = nowMs()
        val deadline = started + timeoutMs.coerceAtLeast(0L)
        var lastHash: String? = null
        var quietStarted = nowMs()
        var lastSnap: ExplorerScreenSnapshot? = null

        while (nowMs() < deadline) {
            if (shouldAbort()) {
                return Result(
                    elapsedMs = nowMs() - started,
                    settled = false,
                    fingerprint = lastHash,
                    aborted = true,
                )
            }
            val snap = runCatching { readSnapshot() }.getOrNull()
            lastSnap = snap ?: lastSnap
            if (snap != null && isTargetForeground(snap) && isNonEmpty(snap)) {
                val hash = nodeCountHash(snap)
                if (quietMs <= 0L) {
                    return Result(
                        elapsedMs = nowMs() - started,
                        settled = true,
                        fingerprint = hash,
                    )
                }
                if (hash == lastHash) {
                    if (nowMs() - quietStarted >= quietMs) {
                        return Result(
                            elapsedMs = nowMs() - started,
                            settled = true,
                            fingerprint = hash,
                        )
                    }
                } else {
                    lastHash = hash
                    quietStarted = nowMs()
                }
            } else {
                lastHash = null
                quietStarted = nowMs()
            }
            sleepMs(pollMs.coerceAtLeast(10L))
        }

        val finalSnap = lastSnap ?: runCatching { readSnapshot() }.getOrNull()
        val ok = finalSnap != null &&
            isTargetForeground(finalSnap) &&
            isNonEmpty(finalSnap)
        return Result(
            elapsedMs = nowMs() - started,
            settled = ok,
            fingerprint = finalSnap?.let { nodeCountHash(it) },
        )
    }

    /**
     * Settle / first-snapshot hash: structural only (ignores volatile text churn).
     * Prefer [ExplorerStructuralFingerprint.of] for stall and screen progress too.
     */
    fun nodeCountHash(snapshot: ExplorerScreenSnapshot): String =
        ExplorerStructuralFingerprint.of(snapshot)
}
