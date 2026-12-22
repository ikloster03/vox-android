package ru.vox.feature.a11y

/**
 * Marks a short time window during which accessibility events are attributed
 * to Vox's own automation (click / setText / gesture / global / openApp),
 * so auto-pause does not fire on those events.
 */
object VoxActionMarker {
    const val DEFAULT_DURATION_MS = 900L

    @Volatile
    private var untilElapsedRealtimeMs: Long = 0L

    @Volatile
    private var clock: () -> Long = { android.os.SystemClock.elapsedRealtime() }

    /** Test hook — restore with [resetClock] after tests. */
    fun setClockForTests(clock: () -> Long) {
        this.clock = clock
    }

    fun resetClock() {
        clock = { android.os.SystemClock.elapsedRealtime() }
    }

    fun markVoxAction(durationMs: Long = DEFAULT_DURATION_MS) {
        val until = clock() + durationMs.coerceAtLeast(0L)
        // Extend if a longer window is already active.
        if (until > untilElapsedRealtimeMs) {
            untilElapsedRealtimeMs = until
        }
    }

    fun isOwnActionActive(nowMs: Long = clock()): Boolean =
        nowMs < untilElapsedRealtimeMs

    fun clear() {
        untilElapsedRealtimeMs = 0L
    }
}
