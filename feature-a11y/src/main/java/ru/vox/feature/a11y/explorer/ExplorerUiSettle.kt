package ru.vox.feature.a11y.explorer

/**
 * Event-driven UI settle for App Explorer (JVM-pure, injectable clock/sleep).
 * Used after every action and for the first stable snapshot wait.
 */
object ExplorerUiSettle {

    data class Result(
        val elapsedMs: Long,
        val settled: Boolean,
        val fingerprint: String? = null,
        val aborted: Boolean = false,
        val snapshot: ExplorerScreenSnapshot? = null,
    )

    /**
     * Wait at least [minMs], then until no UI change has been observed for [quietMs],
     * capped at [maxMs]. [readEventCount] is the event source; without it the
     * snapshot fingerprint is polled instead.
     */
    fun waitUntilSettled(
        minMs: Long = 300L,
        maxMs: Long = 2_500L,
        quietMs: Long = 300L,
        pollMs: Long = 50L,
        readEventCount: () -> Long? = { null },
        readFingerprint: () -> String?,
        sleepMs: (Long) -> Unit = { ms -> Thread.sleep(ms) },
        nowMs: () -> Long = { System.currentTimeMillis() },
        shouldAbort: () -> Boolean = { false },
    ): Result {
        val started = nowMs()
        fun elapsed() = (nowMs() - started).coerceAtLeast(0L)
        if (shouldAbort()) return Result(0L, settled = false, aborted = true)
        if (maxMs <= 0L) return Result(0L, settled = true)

        val minWait = minMs.coerceIn(0L, maxMs)
        val poll = pollMs.coerceAtLeast(10L)
        val useEvents = readEventCount() != null
        fun observe(): String? =
            if (useEvents) readEventCount()?.toString() else readFingerprint()

        var last = observe()
        var lastChangeAt = started
        var guard = 0
        val maxPolls = (maxMs / poll).toInt() + 2
        while (guard++ < maxPolls) {
            val spent = elapsed()
            if (spent >= maxMs) break
            sleepMs(poll.coerceAtMost(maxMs - spent))
            if (shouldAbort()) {
                return Result(elapsed(), settled = false, fingerprint = last, aborted = true)
            }
            val current = observe()
            if (current != last) {
                last = current
                lastChangeAt = nowMs()
            }
            if (elapsed() >= minWait && nowMs() - lastChangeAt >= quietMs) {
                return Result(elapsed(), settled = true, fingerprint = last)
            }
        }
        return Result(elapsed(), settled = false, fingerprint = last)
    }

    /**
     * Wait for the target package with a non-empty, stable snapshot.
     * Stable means two consecutive snapshots with the same node-count hash after the
     * target has been visible for [quietMs], or no window events for [quietMs].
     * At timeout a non-empty target snapshot is still accepted (animated UIs).
     */
    fun waitForStableTargetSnapshot(
        timeoutMs: Long = 5_000L,
        quietMs: Long = 600L,
        pollMs: Long = 150L,
        isTargetForeground: (ExplorerScreenSnapshot) -> Boolean,
        isNonEmpty: (ExplorerScreenSnapshot) -> Boolean = { it.nodes.isNotEmpty() },
        readSnapshot: () -> ExplorerScreenSnapshot,
        readEventCount: () -> Long? = { null },
        sleepMs: (Long) -> Unit = { ms -> Thread.sleep(ms) },
        nowMs: () -> Long = { System.currentTimeMillis() },
        shouldAbort: () -> Boolean = { false },
    ): Result {
        val started = nowMs()
        fun elapsed() = (nowMs() - started).coerceAtLeast(0L)
        fun usable(snap: ExplorerScreenSnapshot) = isTargetForeground(snap) && isNonEmpty(snap)

        if (shouldAbort()) return Result(0L, settled = false, aborted = true)
        if (timeoutMs <= 0L) {
            val snap = readSnapshot()
            return Result(0L, settled = usable(snap), fingerprint = nodeCountHash(snap), snapshot = snap)
        }

        val poll = pollMs.coerceAtLeast(10L)
        var lastHash: String? = null
        var visibleSince = started
        var events = readEventCount()
        var lastEventAt = started
        var lastSnap: ExplorerScreenSnapshot? = null
        var guard = 0
        val maxPolls = (timeoutMs / poll).toInt() + 2
        while (guard++ < maxPolls) {
            if (shouldAbort()) {
                return Result(elapsed(), settled = false, fingerprint = lastHash, aborted = true)
            }
            val snap = readSnapshot()
            lastSnap = snap
            val now = nowMs()
            val nextEvents = readEventCount()
            if (nextEvents != events) {
                events = nextEvents
                lastEventAt = now
            }
            if (usable(snap)) {
                val hash = nodeCountHash(snap)
                if (lastHash == null) {
                    visibleSince = now
                    lastEventAt = now
                }
                val hashStable = hash == lastHash && now - visibleSince >= quietMs
                val eventsQuiet = events != null && lastHash != null && now - lastEventAt >= quietMs
                if (quietMs <= 0L || hashStable || eventsQuiet) {
                    return Result(elapsed(), settled = true, fingerprint = hash, snapshot = snap)
                }
                lastHash = hash
            } else {
                lastHash = null
            }
            val spent = elapsed()
            if (spent >= timeoutMs) break
            sleepMs(poll.coerceAtMost(timeoutMs - spent))
        }
        val finalSnap = lastSnap ?: readSnapshot()
        return Result(
            elapsedMs = elapsed(),
            settled = usable(finalSnap),
            fingerprint = nodeCountHash(finalSnap),
            snapshot = finalSnap,
        )
    }

    fun nodeCountHash(snapshot: ExplorerScreenSnapshot): String {
        val count = snapshot.nodes.size
        val labels = snapshot.nodes
            .map { it.displayLabel().lowercase() }
            .sorted()
            .take(24)
            .joinToString(",")
        return "n=$count|${snapshot.packageName.orEmpty().lowercase()}|${labels.hashCode()}"
    }
}
