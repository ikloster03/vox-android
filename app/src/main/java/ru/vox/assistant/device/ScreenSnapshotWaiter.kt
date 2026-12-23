package ru.vox.assistant.device

import kotlinx.coroutines.delay

/**
 * Polls accessibility snapshots until the tree is non-empty or [timeoutMs] elapses.
 * Needed after [open_app]: the new activity often needs ~1–2s to publish nodes.
 */
object ScreenSnapshotWaiter {
    const val DEFAULT_TIMEOUT_MS = 4_000L
    const val DEFAULT_POLL_MS = 300L

    fun nodeCount(json: String): Int =
        Regex(""""id"\s*:""").findAll(json).count()

    fun isEmptySnapshot(json: String): Boolean = nodeCount(json) == 0

    suspend fun awaitNonEmpty(
        read: suspend () -> String,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
        pollMs: Long = DEFAULT_POLL_MS,
    ): String {
        val deadline = System.currentTimeMillis() + timeoutMs
        var json = read()
        while (isEmptySnapshot(json) && System.currentTimeMillis() < deadline) {
            delay(pollMs)
            json = read()
        }
        return json
    }

    /**
     * Polls until [predicate] is true or [timeoutMs] elapses.
     * Used after AlarmClock intents when waiting for a clock package / confirmation UI.
     */
    suspend fun <T> awaitUntil(
        read: suspend () -> T,
        predicate: (T) -> Boolean,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
        pollMs: Long = DEFAULT_POLL_MS,
    ): T {
        val deadline = System.currentTimeMillis() + timeoutMs
        var value = read()
        while (!predicate(value) && System.currentTimeMillis() < deadline) {
            delay(pollMs)
            value = read()
        }
        return value
    }
}
