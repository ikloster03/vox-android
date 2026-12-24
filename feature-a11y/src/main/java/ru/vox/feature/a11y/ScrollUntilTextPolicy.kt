package ru.vox.feature.a11y

data class ScrollUntilSnapshot(
    val packageName: String?,
    val nodes: List<ScreenDistiller.DistilledNode>,
    val screenJson: String,
    val signature: ScreenSignature,
)

data class ScrollUntilResult(
    val matched: Boolean,
    val scrollsPerformed: Int,
    val matchedNodeId: Int? = null,
    val packageName: String?,
    val screenJson: String,
    val windowChanged: Boolean,
    val appChanged: Boolean,
    val aborted: Boolean = false,
    val endOfList: Boolean = false,
)

/**
 * Scrolls a list until a selector matches, the screen stops changing, max scrolls,
 * or pause/cancel.
 */
object ScrollUntilTextPolicy {
    const val DEFAULT_MAX_SCROLLS = 5
    const val MIN_MAX_SCROLLS = 1
    const val MAX_MAX_SCROLLS = 10

    fun clampMaxScrolls(raw: Int?): Int {
        val value = raw ?: DEFAULT_MAX_SCROLLS
        return value.coerceIn(MIN_MAX_SCROLLS, MAX_MAX_SCROLLS)
    }

    suspend fun scrollUntil(
        selector: UiNodeSelector,
        maxScrolls: Int = DEFAULT_MAX_SCROLLS,
        scrollBackward: Boolean = false,
        shouldAbort: () -> Boolean = { false },
        read: suspend () -> ScrollUntilSnapshot,
        scrollOnce: suspend (backward: Boolean) -> Boolean,
        settleAfterScroll: suspend () -> Unit = {},
    ): ScrollUntilResult {
        val budget = clampMaxScrolls(maxScrolls)
        val before = read()
        if (shouldAbort()) {
            return abortedResult(before, scrolls = 0)
        }
        val firstMatch = UiNodeSelectorMatcher.find(before.nodes, selector)
        if (firstMatch != null) {
            return ScrollUntilResult(
                matched = true,
                scrollsPerformed = 0,
                matchedNodeId = firstMatch.id,
                packageName = before.packageName,
                screenJson = before.screenJson,
                windowChanged = false,
                appChanged = false,
                aborted = false,
                endOfList = false,
            )
        }

        var last = before
        var scrolls = 0
        var endOfList = false

        while (scrolls < budget) {
            if (shouldAbort()) {
                return abortedResult(last, scrolls)
            }
            val scrolled = scrollOnce(scrollBackward)
            scrolls++
            if (!scrolled) {
                endOfList = true
                break
            }
            settleAfterScroll()
            if (shouldAbort()) {
                return abortedResult(last, scrolls)
            }
            val current = read()
            val flags = ScreenChangeFlags.compare(last.signature, current.signature)
            if (!flags.windowChanged && !flags.appChanged) {
                endOfList = true
                last = current
                break
            }
            last = current
            val match = UiNodeSelectorMatcher.find(current.nodes, selector)
            if (match != null) {
                val change = ScreenChangeFlags.compare(before.signature, current.signature)
                return ScrollUntilResult(
                    matched = true,
                    scrollsPerformed = scrolls,
                    matchedNodeId = match.id,
                    packageName = current.packageName,
                    screenJson = current.screenJson,
                    windowChanged = change.windowChanged,
                    appChanged = change.appChanged,
                    aborted = false,
                    endOfList = false,
                )
            }
        }

        val change = ScreenChangeFlags.compare(before.signature, last.signature)
        return ScrollUntilResult(
            matched = false,
            scrollsPerformed = scrolls,
            matchedNodeId = null,
            packageName = last.packageName,
            screenJson = last.screenJson,
            windowChanged = change.windowChanged,
            appChanged = change.appChanged,
            aborted = false,
            endOfList = endOfList,
        )
    }

    private fun abortedResult(snap: ScrollUntilSnapshot, scrolls: Int) =
        ScrollUntilResult(
            matched = false,
            scrollsPerformed = scrolls,
            matchedNodeId = null,
            packageName = snap.packageName,
            screenJson = snap.screenJson,
            windowChanged = false,
            appChanged = false,
            aborted = true,
            endOfList = false,
        )
}
