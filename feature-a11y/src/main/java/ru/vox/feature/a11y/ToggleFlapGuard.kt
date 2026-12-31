package ru.vox.feature.a11y

/**
 * Per-task anti-flap guard for checkable toggles. Blocks a third flip of the
 * same row identity within one user task.
 */
class ToggleFlapGuard(
    private val maxFlips: Int = DEFAULT_MAX_FLIPS,
) {
    private val flipCounts = linkedMapOf<String, Int>()

    fun reset() {
        flipCounts.clear()
    }

    fun flipCount(rowKey: String): Int = flipCounts[rowKey] ?: 0

    /**
     * @return true when a further flip is still allowed (and records this flip).
     * false when the row already reached [maxFlips] — caller must not click.
     */
    fun tryRecordFlip(rowKey: String): Boolean {
        val key = rowKey.trim()
        if (key.isEmpty()) return true
        val current = flipCounts[key] ?: 0
        if (current >= maxFlips) return false
        flipCounts[key] = current + 1
        return true
    }

    /** Peek without recording — true when the next flip would be blocked. */
    fun wouldBlock(rowKey: String): Boolean {
        val key = rowKey.trim()
        if (key.isEmpty()) return false
        return (flipCounts[key] ?: 0) >= maxFlips
    }

    companion object {
        const val DEFAULT_MAX_FLIPS = 2
        const val BLOCKED_LOG = "toggle flap blocked"
        const val BLOCKED_MESSAGE =
            "toggle flap blocked — re-read the screen and verify the switch state"
    }
}
