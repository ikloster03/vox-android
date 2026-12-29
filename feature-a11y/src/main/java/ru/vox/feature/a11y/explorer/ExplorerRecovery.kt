package ru.vox.feature.a11y.explorer

import ru.vox.feature.a11y.explorer.ExplorerForegroundPolicy.Foreground

/**
 * Recovery state machine for one app: Back up to [maxBacks] while checking the
 * foreground package, then relaunch the target, then give up.
 */
class ExplorerRecovery(
    private val targetPackage: String,
    private val maxBacks: Int,
    private val maxRelaunches: Int,
    private val budget: Int,
    private val readSnapshot: () -> ExplorerScreenSnapshot,
    private val pressBack: () -> Unit,
    private val relaunch: () -> Boolean,
    private val settle: (String) -> Unit,
    private val shouldAbort: () -> Boolean = { false },
    private val log: (String) -> Unit = {},
) {
    enum class Outcome { ALREADY_ON_TARGET, RECOVERED_BY_BACK, RECOVERED_BY_RELAUNCH, LOST, ABORTED }

    var used: Int = 0
        private set

    val remaining: Int get() = (budget - used).coerceAtLeast(0)

    private fun foreground(snap: ExplorerScreenSnapshot) =
        ExplorerForegroundPolicy.classify(snap.packageName, targetPackage)

    private fun onTarget(snap: ExplorerScreenSnapshot) = foreground(snap) == Foreground.TARGET

    fun recover(): Outcome {
        var snap = readSnapshot()
        if (onTarget(snap)) return Outcome.ALREADY_ON_TARGET
        if (foreground(snap) == Foreground.IGNORED_OVERLAY) {
            // Transient overlay or missing window: give the target a moment to reappear.
            settle("overlay")
            snap = readSnapshot()
            if (onTarget(snap)) return Outcome.ALREADY_ON_TARGET
        }
        if (shouldAbort()) return Outcome.ABORTED
        if (used >= budget) {
            log("recovery budget exhausted pkg=$targetPackage used=$used/$budget")
            return Outcome.LOST
        }
        used += 1
        val kind = ExplorerForegroundPolicy.externalKind(snap.packageName).wire
        log("recovery start pkg=$targetPackage used=$used/$budget remaining=$remaining kind=$kind")

        var backs = 0
        while (backs < maxBacks) {
            if (shouldAbort()) return Outcome.ABORTED
            if (foreground(snap) != Foreground.FOREIGN) break
            if (ExplorerActionGuard.isLauncherPackage(snap.packageName)) break
            pressBack()
            backs += 1
            settle("recovery_back")
            snap = readSnapshot()
            if (onTarget(snap)) {
                log("recovery ok via=back backs=$backs used=$used/$budget")
                return Outcome.RECOVERED_BY_BACK
            }
        }

        repeat(maxRelaunches.coerceAtLeast(1)) { attempt ->
            if (shouldAbort()) return Outcome.ABORTED
            val restored = relaunch()
            if (shouldAbort()) return Outcome.ABORTED
            if (restored && onTarget(readSnapshot())) {
                log("recovery ok via=relaunch attempt=${attempt + 1} used=$used/$budget")
                return Outcome.RECOVERED_BY_RELAUNCH
            }
        }
        log("recovery failed pkg=$targetPackage used=$used/$budget")
        return Outcome.LOST
    }
}
