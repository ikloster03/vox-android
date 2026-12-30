package ru.vox.assistant.data.mediacleanup

import ru.vox.assistant.data.mediacleanup.RecentsDismissPolicy as P
import ru.vox.assistant.data.mediacleanup.profile.GenericRecentsStrategy
import ru.vox.assistant.data.mediacleanup.profile.RecentsOemStrategy
import ru.vox.feature.a11y.RecentsSnapshot

/**
 * Closes one tested package: HOME → dismiss its Recents card → HOME →
 * killBackgroundProcesses → reopen Recents and verify the card is gone.
 */
class AppCloser(
    private val device: MediaCleanupDevice,
    private val strategy: RecentsOemStrategy = GenericRecentsStrategy(),
) {

    data class Outcome(val closed: Boolean?, val via: String, val codes: List<String>)

    /** Labels of other installed apps, so a partial match never takes their card. */
    private val installedLabels: Map<String, String> by lazy { device.installedAppLabels() }

    fun close(packageName: String, appLabel: String? = null, settleMs: Long = 700L): Outcome {
        val codes = mutableListOf<String>()
        if (P.isVoxPackage(packageName, device.ownPackageName())) {
            return Outcome(null, P.CLOSED_VIA_NONE, listOf(P.REASON_VOX_SKIPPED))
        }
        val label = labelFor(packageName, appLabel)

        device.home()
        device.settle(settleMs)

        val overview = openOverview(settleMs)
        if (overview == null) {
            device.home()
            device.killBackgroundProcess(packageName)
            return fail(P.REASON_UNAVAILABLE, codes)
        }
        var found = locate(overview, packageName, label, settleMs)
        if (found.card == null) {
            // Privacy-safe evidence only — never card titles.
            codes += "cards=${found.cardCount}"
            codes += "scan_end=${if (found.scanReachedEnd) "yes" else "no"}"
            val process = device.isProcessRunning(packageName)
            codes += "process=${processState(process)}"
            device.home()
            device.settle(settleMs / 2)
            if (device.killBackgroundProcess(packageName)) codes += "kill_bg"
            // Missing card may count as closed ONLY with positive evidence:
            // full Recents scan AND process confirmed not running (false, not null).
            if (found.scanReachedEnd && process == false) {
                codes.add(0, P.REASON_NOT_IN_RECENTS)
                codes += "app_closed"
                return Outcome(true, P.CLOSED_VIA_NOT_IN_RECENTS, codes)
            }
            codes.add(0, P.REASON_NOT_IN_RECENTS_UNVERIFIED)
            return Outcome(false, P.CLOSED_VIA_NONE, codes)
        }

        // HyperOS grid dismiss can flap; retry with a fresh locate before giving up.
        var dismissed = false
        var located = found
        for (attempt in 0 until DISMISS_ATTEMPTS) {
            val card = located.card ?: break
            if (dismiss(card.second, card.first, packageName, label, settleMs, codes)) {
                dismissed = true
                break
            }
            if (attempt + 1 >= DISMISS_ATTEMPTS) break
            device.settle(settleMs)
            val again = openOverview(settleMs) ?: break
            located = locate(again, packageName, label, settleMs)
            if (located.card == null) {
                dismissed = true
                break
            }
        }
        device.home()
        device.settle(settleMs / 2)
        val killed = device.killBackgroundProcess(packageName)
        if (killed) codes += "kill_bg"

        val check = openOverview(settleMs)
        val verified = check?.let { locate(it, packageName, label, settleMs) }
        device.home()
        device.settle(settleMs / 2)
        when {
            verified == null -> return fail(P.REASON_VERIFY_FAILED, codes)
            verified.card != null -> return fail(P.REASON_DISMISS_FAILED, codes)
            !verified.scanReachedEnd -> return fail(P.REASON_VERIFY_FAILED, codes)
        }
        if (device.isProcessRunning(packageName) == true) {
            return fail(P.REASON_PROCESS_RUNNING, codes)
        }
        val via = when {
            dismissed -> P.CLOSED_VIA_RECENTS
            killed -> P.CLOSED_VIA_KILL
            else -> return fail(P.REASON_DISMISS_FAILED, codes)
        }
        codes += "app_closed"
        return Outcome(true, via, codes)
    }

    /**
     * Batch-level sweep: opens Recents once and dismisses every card belonging to
     * [packages]. Returns the packages whose cards remain, or null when Recents
     * could not be opened.
     */
    fun sweep(packages: Map<String, String?>, settleMs: Long = 500L): List<String>? {
        val targets = packages.filterKeys { !P.isVoxPackage(it, device.ownPackageName()) }
            .mapValues { (pkg, label) -> labelFor(pkg, label) }
        if (targets.isEmpty()) return emptyList()
        device.home()
        device.settle(settleMs)
        var snap = openOverview(settleMs) ?: run {
            device.home()
            return null
        }
        val attempted = mutableSetOf<String>()
        walk(snap, settleMs) { current ->
            snap = current
            for ((pkg, label) in targets) {
                val card = find(snap, pkg, label) ?: continue
                attempted += pkg
                dismiss(card, snap, pkg, label, settleMs, mutableListOf())
                snap = device.recentsSnapshot()
                if (!P.isOverview(snap)) return@walk null
            }
            snap
        }
        device.home()
        device.settle(settleMs / 2)
        attempted.forEach { device.killBackgroundProcess(it) }

        val check = openOverview(settleMs) ?: run {
            device.home()
            return null
        }
        val left = linkedSetOf<String>()
        walk(check, settleMs) { current ->
            targets.forEach { (pkg, label) -> if (find(current, pkg, label) != null) left += pkg }
            current
        }
        device.home()
        device.settle(settleMs / 2)
        return left.toList()
    }

    private fun labelFor(packageName: String, appLabel: String?): String? =
        device.appLabel(packageName)?.takeIf { it.isNotBlank() }
            ?: appLabel?.takeIf { it.isNotBlank() && !it.equals(packageName, ignoreCase = true) }

    private fun find(snapshot: RecentsSnapshot, pkg: String, label: String?): P.Card? {
        val others = installedLabels.filterKeys { !it.equals(pkg, ignoreCase = true) }.values.toSet()
        strategy.findCard(snapshot, pkg, label, others)?.let { return it }
        val launcher = installedLabels.entries.firstOrNull { it.key.equals(pkg, ignoreCase = true) }?.value
        if (launcher.isNullOrBlank() || launcher.equals(label, ignoreCase = true)) return null
        return strategy.findCard(snapshot, pkg, launcher, others)
    }

    private data class LocateResult(
        val card: Pair<RecentsSnapshot, P.Card>?,
        val cardCount: Int,
        val scanReachedEnd: Boolean,
    )

    /** Finds the card on screen or after scrolling the Recents container. */
    private fun locate(
        overview: RecentsSnapshot,
        pkg: String,
        label: String?,
        settleMs: Long,
    ): LocateResult {
        var found: Pair<RecentsSnapshot, P.Card>? = null
        var maxCards = 0
        var reachedEnd = true
        walk(
            overview,
            settleMs,
            onIncomplete = { reachedEnd = false },
        ) { snap ->
            maxCards = maxOf(maxCards, P.cardCount(snap))
            val card = find(snap, pkg, label)
            if (card != null) {
                found = snap to card
                null
            } else {
                snap
            }
        }
        return LocateResult(found, maxCards, reachedEnd)
    }

    /**
     * Visits the overview and then each scrolled page in both directions.
     * [visit] returns the snapshot to continue from, or null to stop.
     * [onIncomplete] runs when the walk aborts before both scroll directions settle
     * (overview lost, scroll failure mid-way without fingerprint stability).
     */
    private fun walk(
        start: RecentsSnapshot,
        settleMs: Long,
        onIncomplete: (() -> Unit)? = null,
        visit: (RecentsSnapshot) -> RecentsSnapshot?,
    ) {
        var snap = visit(start) ?: return
        var completedBoth = true
        for (forward in listOf(true, false)) {
            var directionSettled = false
            for (i in 0 until MAX_SCROLLS) {
                val container = strategy.scrollContainer(snap)
                if (container == null) {
                    // No scrollable container — single page is the full list.
                    directionSettled = true
                    break
                }
                val before = P.fingerprint(snap)
                if (!device.scrollRecents(container, forward)) {
                    directionSettled = true
                    break
                }
                device.settle(settleMs)
                val next = device.recentsSnapshot()
                if (!P.isOverview(next)) {
                    onIncomplete?.invoke()
                    return
                }
                if (P.fingerprint(next) == before) {
                    snap = next
                    directionSettled = true
                    break
                }
                snap = visit(next) ?: return
            }
            if (!directionSettled) completedBoth = false
        }
        if (!completedBoth) onIncomplete?.invoke()
    }

    private fun fail(reason: String, codes: MutableList<String>): Outcome {
        codes.add(0, reason)
        return Outcome(false, P.CLOSED_VIA_NONE, codes)
    }

    private fun openOverview(settleMs: Long): RecentsSnapshot? {
        if (!device.openRecents()) return null
        repeat(OVERVIEW_POLLS) {
            device.settle(settleMs)
            val snap = device.recentsSnapshot()
            if (P.isOverview(snap)) return snap
        }
        return null
    }

    private fun dismiss(
        first: P.Card,
        overview: RecentsSnapshot,
        pkg: String,
        label: String?,
        settleMs: Long,
        codes: MutableList<String>,
    ): Boolean {
        var card = first
        var snap = overview

        fun gone(): Boolean {
            // Extra settle: HyperOS cards sometimes reappear briefly after a swipe.
            device.settle(settleMs)
            device.settle(settleMs / 2)
            val now = device.recentsSnapshot()
            if (!P.isOverview(now)) {
                // Dismissing the last card may leave Recents; the final check confirms it.
                return true
            }
            val next = find(now, pkg, label) ?: return true
            card = next
            snap = now
            return false
        }

        P.dismissAction(card)?.let { (node, action) ->
            if (device.performRecentsAction(node, action.id) && gone()) {
                codes += "recents_action"
                return true
            }
        }
        P.closeButton(card)?.let { button ->
            if (device.clickRecentsNode(button) && gone()) {
                codes += "recents_close_button"
                return true
            }
        }
        val count = P.swipes(card, snap).size
        for (i in 0 until count) {
            val swipe = P.swipes(card, snap).getOrNull(i) ?: break
            if (device.swipeRecents(swipe) && gone()) {
                codes += "recents_swipe"
                return true
            }
        }
        return false
    }

    private fun processState(running: Boolean?): String = when (running) {
        true -> "yes"
        false -> "no"
        null -> "unknown"
    }

    private companion object {
        const val OVERVIEW_POLLS = 3
        const val MAX_SCROLLS = 5
        const val DISMISS_ATTEMPTS = 2
    }
}
