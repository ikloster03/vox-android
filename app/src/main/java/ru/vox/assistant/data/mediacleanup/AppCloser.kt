package ru.vox.assistant.data.mediacleanup

import ru.vox.assistant.data.mediacleanup.RecentsDismissPolicy as P
import ru.vox.feature.a11y.RecentsSnapshot

/**
 * Closes one tested package: HOME → dismiss its Recents card → HOME →
 * killBackgroundProcesses → reopen Recents and verify the card is gone.
 */
class AppCloser(private val device: MediaCleanupDevice) {

    data class Outcome(val closed: Boolean?, val via: String, val codes: List<String>)

    fun close(packageName: String, appLabel: String? = null, settleMs: Long = 700L): Outcome {
        val codes = mutableListOf<String>()
        if (P.isVoxPackage(packageName, device.ownPackageName())) {
            return Outcome(null, P.CLOSED_VIA_NONE, listOf(P.REASON_VOX_SKIPPED))
        }
        val label = device.appLabel(packageName)?.takeIf { it.isNotBlank() }
            ?: appLabel?.takeIf { it.isNotBlank() && !it.equals(packageName, ignoreCase = true) }

        device.home()
        device.settle(settleMs)

        val overview = openOverview(settleMs)
        if (overview == null) {
            device.home()
            device.killBackgroundProcess(packageName)
            return fail(P.REASON_UNAVAILABLE, codes)
        }
        val card = P.findCard(overview, packageName, label)
        if (card == null) {
            device.home()
            device.settle(settleMs / 2)
            if (device.killBackgroundProcess(packageName)) codes += "kill_bg"
            return fail(P.REASON_CARD_NOT_FOUND, codes)
        }

        val dismissed = dismiss(card, overview, packageName, label, settleMs, codes)
        device.home()
        device.settle(settleMs / 2)
        val killed = device.killBackgroundProcess(packageName)
        if (killed) codes += "kill_bg"

        val check = openOverview(settleMs)
        val stillThere = check?.let { P.findCard(it, packageName, label) != null }
        device.home()
        device.settle(settleMs / 2)
        when {
            stillThere == null -> return fail(P.REASON_VERIFY_FAILED, codes)
            stillThere -> return fail(P.REASON_DISMISS_FAILED, codes)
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
            device.settle(settleMs)
            val now = device.recentsSnapshot()
            if (!P.isOverview(now)) {
                // Dismissing the last card may leave Recents; the final check confirms it.
                return true
            }
            val next = P.findCard(now, pkg, label) ?: return true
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

    private companion object {
        const val OVERVIEW_POLLS = 3
    }
}
