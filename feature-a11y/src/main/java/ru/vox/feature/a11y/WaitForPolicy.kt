package ru.vox.feature.a11y

import kotlinx.coroutines.delay

data class WaitForSnapshot(
    val packageName: String?,
    val nodes: List<ScreenDistiller.DistilledNode>,
    val screenJson: String,
)

data class WaitForResult(
    val matched: Boolean,
    val elapsedMs: Long,
    val packageName: String?,
    val matchedNodeId: Int? = null,
    val screenJson: String,
    val aborted: Boolean = false,
)

/**
 * Polls until a package and/or selector match appears, with bounded timeout
 * and immediate abort on pause/cancel.
 */
object WaitForPolicy {
    const val DEFAULT_TIMEOUT_MS = 5_000L
    const val MIN_TIMEOUT_MS = 500L
    const val MAX_TIMEOUT_MS = 10_000L
    const val DEFAULT_POLL_MS = 220L

    fun clampTimeoutMs(raw: Long?): Long {
        val value = raw ?: DEFAULT_TIMEOUT_MS
        return value.coerceIn(MIN_TIMEOUT_MS, MAX_TIMEOUT_MS)
    }

    fun matchesPackage(current: String?, want: String?): Boolean {
        val target = want?.trim().orEmpty()
        if (target.isEmpty()) return true
        val have = current?.trim().orEmpty()
        return have.equals(target, ignoreCase = true)
    }

    fun findMatch(
        snapshot: WaitForSnapshot,
        packageName: String?,
        selector: UiNodeSelector?,
    ): ScreenDistiller.DistilledNode? {
        if (!matchesPackage(snapshot.packageName, packageName)) return null
        if (selector == null || !selector.hasIdentifyingField()) {
            // Package-only wait: success when package matches (selector absent).
            return if (!packageName.isNullOrBlank()) {
                snapshot.nodes.firstOrNull()
            } else {
                null
            }
        }
        return UiNodeSelectorMatcher.find(snapshot.nodes, selector)
    }

    fun isSatisfied(
        snapshot: WaitForSnapshot,
        packageName: String?,
        selector: UiNodeSelector?,
    ): Boolean {
        if (!matchesPackage(snapshot.packageName, packageName)) return false
        if (selector == null || !selector.hasIdentifyingField()) {
            return !packageName.isNullOrBlank()
        }
        return UiNodeSelectorMatcher.find(snapshot.nodes, selector) != null
    }

    suspend fun await(
        packageName: String? = null,
        selector: UiNodeSelector? = null,
        timeoutMs: Long = DEFAULT_TIMEOUT_MS,
        pollMs: Long = DEFAULT_POLL_MS,
        shouldAbort: () -> Boolean = { false },
        read: suspend () -> WaitForSnapshot,
        delayMs: suspend (Long) -> Unit = { delay(it) },
        nowMs: () -> Long = { System.currentTimeMillis() },
    ): WaitForResult {
        val budget = clampTimeoutMs(timeoutMs)
        val started = nowMs()
        val deadline = started + budget
        var last = read()

        fun build(matched: Boolean, node: ScreenDistiller.DistilledNode?, aborted: Boolean) =
            WaitForResult(
                matched = matched,
                elapsedMs = (nowMs() - started).coerceAtLeast(0L),
                packageName = last.packageName,
                matchedNodeId = node?.id,
                screenJson = last.screenJson,
                aborted = aborted,
            )

        if (shouldAbort()) {
            return build(matched = false, node = null, aborted = true)
        }

        var node = findMatch(last, packageName, selector)
        if (isSatisfied(last, packageName, selector)) {
            return build(matched = true, node = node, aborted = false)
        }

        while (nowMs() < deadline) {
            if (shouldAbort()) {
                return build(matched = false, node = null, aborted = true)
            }
            delayMs(pollMs.coerceAtLeast(50L))
            if (shouldAbort()) {
                return build(matched = false, node = null, aborted = true)
            }
            last = read()
            node = findMatch(last, packageName, selector)
            if (isSatisfied(last, packageName, selector)) {
                return build(matched = true, node = node, aborted = false)
            }
        }

        return build(matched = false, node = null, aborted = false)
    }
}
