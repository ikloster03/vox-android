package ru.vox.feature.a11y.explorer

import java.util.concurrent.atomic.AtomicBoolean
import ru.vox.core.debug.VoxDebugLog
import ru.vox.feature.a11y.explorer.ExplorerForegroundPolicy.Foreground

/**
 * Bounded read-only crawler over an app accessibility tree.
 * Never types, toggles, or activates mutating controls — see [ExplorerActionGuard].
 * Strictly contained to the target package; recovers via Back then relaunch.
 */
class AppExplorerEngine(
    private val driver: ExplorerTreeDriver,
    private val config: ExplorerConfig = ExplorerConfig(),
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val sleepMs: (Long) -> Unit = { ms ->
        if (ms > 0L) {
            try {
                Thread.sleep(ms)
            } catch (e: InterruptedException) {
                VoxDebugLog.w(TAG, "explorer wait interrupted: ${e.stackTraceToString()}")
                Thread.currentThread().interrupt()
            }
        }
    },
) {
    private val cancelled = AtomicBoolean(false)

    fun cancel(reason: String = "user_stop") {
        cancelReason = reason
        cancelled.set(true)
    }

    @Volatile
    private var cancelReason: String? = null

    fun isCancelled(): Boolean = cancelled.get()

    fun explore(
        packageName: String,
        appLabel: String,
        appVersionCode: Long,
        appVersionName: String,
        onProgress: (ExplorerProgress) -> Unit = {},
    ): AppUiMapDraft {
        cancelled.set(false)
        cancelReason = null

        fun failed(reason: String) = AppUiMapDraft(
            packageName = packageName,
            appLabel = appLabel,
            appVersionCode = appVersionCode,
            appVersionName = appVersionName,
            exploredAtMs = clockMs(),
            status = ExplorationStatus.FAILED,
            screens = emptyList(),
            promptSummary = "",
            cancelReason = reason,
        )

        val pkgDecision = ExplorerActionGuard.canExplorePackage(packageName)
        if (pkgDecision is ExplorerActionGuard.Decision.Block) return failed(pkgDecision.code)

        val startedAt = clockMs()
        val screens = linkedMapOf<String, ExploredScreen>()
        val externalExits = linkedSetOf<String>()
        val deadEnds = mutableSetOf<String>()
        val tried = mutableMapOf<String, MutableSet<String>>()
        val pending = linkedSetOf<String>()
        val resumedChildren = mutableSetOf<String>()
        val settleSamples = mutableListOf<Long>()
        var steps = 0
        var recoveryExhausted = false
        var screenBudgetReached = false

        fun timedOut(): Boolean = clockMs() - startedAt >= config.timeoutMs
        fun stopped(): Boolean = cancelled.get() || recoveryExhausted || timedOut()
        fun budgetLeft(): Boolean = steps < config.maxSteps
        fun foreground(snap: ExplorerScreenSnapshot) =
            ExplorerForegroundPolicy.classify(snap.packageName, packageName)
        fun onTarget(snap: ExplorerScreenSnapshot) = foreground(snap) == Foreground.TARGET

        fun progress(message: String, title: String? = null, node: ExplorerNode? = null) {
            onProgress(
                ExplorerProgress(
                    stepsTaken = steps,
                    screensFound = screens.size,
                    currentTitle = title ?: screens.values.lastOrNull()?.title.orEmpty(),
                    message = message,
                    highlightLeft = node?.left,
                    highlightTop = node?.top,
                    highlightRight = node?.right,
                    highlightBottom = node?.bottom,
                ),
            )
        }

        fun wait(ms: Long) {
            driver.onWaiting()
            sleepMs(ms)
        }

        fun settleAfterAction(kind: String) {
            if (config.settleMaxMs <= 0L) {
                driver.settle()
                settleSamples += 0L
                progress("settleMs=0:$kind")
                return
            }
            val result = ExplorerUiSettle.waitUntilSettled(
                minMs = config.settleMinMs,
                maxMs = config.settleMaxMs,
                quietMs = config.settleQuietMs,
                pollMs = config.settlePollMs,
                readEventCount = { driver.uiEventCount() },
                readFingerprint = { ExplorerUiSettle.nodeCountHash(driver.currentSnapshot()) },
                sleepMs = ::wait,
                nowMs = clockMs,
                shouldAbort = { cancelled.get() },
            )
            settleSamples += result.elapsedMs
            VoxDebugLog.i(TAG, "settleMs=${result.elapsedMs} action=$kind settled=${result.settled}")
            progress("settleMs=${result.elapsedMs}:$kind")
        }

        fun awaitTarget(): ExplorerUiSettle.Result = ExplorerUiSettle.waitForStableTargetSnapshot(
            timeoutMs = config.firstSnapshotTimeoutMs,
            quietMs = config.firstSnapshotQuietMs,
            pollMs = config.foregroundPollMs,
            isTargetForeground = ::onTarget,
            isNonEmpty = { it.nodes.isNotEmpty() || it.hasWebView },
            readSnapshot = { driver.currentSnapshot() },
            readEventCount = { driver.uiEventCount() },
            sleepMs = ::wait,
            nowMs = clockMs,
            shouldAbort = { cancelled.get() },
        )

        fun relaunchTarget(): Boolean {
            if (cancelled.get()) return false
            if (!driver.openApp(packageName)) return false
            val result = awaitTarget()
            return result.settled && !result.aborted
        }

        val recovery = ExplorerRecovery(
            targetPackage = packageName,
            maxBacks = config.maxBackRecovery,
            maxRelaunches = config.maxRecoveryAttempts,
            budget = config.maxRecoveriesPerApp,
            readSnapshot = { driver.currentSnapshot() },
            pressBack = { if (!cancelled.get()) driver.pressBack() },
            relaunch = ::relaunchTarget,
            settle = ::settleAfterAction,
            shouldAbort = { cancelled.get() || timedOut() },
            log = { message ->
                VoxDebugLog.i(TAG, message)
                progress(message, appLabel)
            },
        )

        fun recoverToTarget(): Boolean = when (recovery.recover()) {
            ExplorerRecovery.Outcome.LOST -> {
                recoveryExhausted = true
                false
            }
            ExplorerRecovery.Outcome.ABORTED -> false
            else -> true
        }

        fun actionable(snap: ExplorerScreenSnapshot): List<ExplorerNode> =
            snap.nodes
                .filter {
                    ExplorerActionGuard.canClickInTarget(
                        targetPackage = packageName,
                        foregroundPackage = snap.packageName,
                        element = it.toProbe(),
                        statusBarBottomPx = snap.statusBarBottomPx,
                        navBarTopPx = snap.navBarTopPx,
                    ) is ExplorerActionGuard.Decision.Allow
                }
                .distinctBy { nodeKey(it) }
                .take(config.maxElementsPerScreen)

        fun recordScreen(snap: ExplorerScreenSnapshot): String {
            val signature = screenSignature(snap)
            if (signature !in screens) {
                val elements = actionable(snap).map {
                    ExplorerElement(
                        label = it.displayLabel(),
                        text = it.text,
                        contentDescription = it.contentDescription,
                        viewIdResourceName = it.viewIdResourceName,
                        roleOrType = it.className?.substringAfterLast('.'),
                        clickable = it.isClickable,
                    )
                }
                screens[signature] = ExploredScreen(
                    id = "s${screens.size + 1}_${signature.hashCode().toUInt().toString(16)}",
                    signature = signature,
                    title = snap.title.ifBlank { elements.firstOrNull()?.label.orEmpty() },
                    activityHint = snap.activityHint,
                    elements = elements,
                )
            }
            return signature
        }

        fun markDeadEnd(node: ExplorerNode, kind: ExplorerForegroundPolicy.ExternalKind) {
            externalExits += node.displayLabel()
            deadEnds += nodeKey(node)
            VoxDebugLog.i(TAG, "dead_end pkg=$packageName kind=${kind.wire}")
            progress("external_exit:${kind.wire}")
        }

        /** Snapshot of the target, waiting briefly if the tree is momentarily empty. */
        fun readAfterAction(): ExplorerScreenSnapshot {
            var snap = driver.currentSnapshot()
            if (onTarget(snap) && snap.nodes.isEmpty() && !cancelled.get()) {
                settleAfterAction("empty")
                snap = driver.currentSnapshot()
            }
            return snap
        }

        fun navigateBack(kind: String): ExplorerScreenSnapshot? {
            if (stopped() || !budgetLeft()) return null
            val before = driver.currentSnapshot()
            if (!onTarget(before)) return null
            driver.pressBack()
            steps += 1
            settleAfterAction(kind)
            val after = readAfterAction()
            if (!onTarget(after)) {
                recoverToTarget()
                return null
            }
            return after
        }

        fun exploreScreen(signature: String, depth: Int) {
            val done = tried.getOrPut(signature) { mutableSetOf() }
            val initial = driver.currentSnapshot()
            if (!onTarget(initial)) return
            val candidates = actionable(initial).filterNot(::isBackControl)
            pending += signature
            for (candidate in candidates) {
                val key = nodeKey(candidate)
                if (key in done || key in deadEnds) continue
                if (stopped() || !budgetLeft()) return

                var before = driver.currentSnapshot()
                if (!onTarget(before)) {
                    if (!recoverToTarget()) return
                    before = driver.currentSnapshot()
                }
                if (!onTarget(before) || !sameScreen(signature, before)) return
                // Node ids are positional, so re-resolve the candidate on the live tree.
                val node = actionable(before).firstOrNull { nodeKey(it) == key }
                done += key
                if (node == null) continue

                progress("tap:${node.displayLabel()}", screens[signature]?.title, node)
                if (stopped()) return
                val clicked = driver.click(node.id)
                steps += 1
                settleAfterAction("tap")
                if (cancelled.get()) return
                if (!clicked) continue

                val after = readAfterAction()
                when (foreground(after)) {
                    Foreground.FOREIGN -> {
                        markDeadEnd(node, ExplorerForegroundPolicy.externalKind(after.packageName))
                        if (!recoverToTarget()) return
                        continue
                    }
                    Foreground.IGNORED_OVERLAY -> {
                        val usedBefore = recovery.used
                        if (!recoverToTarget()) return
                        if (recovery.used > usedBefore) {
                            markDeadEnd(node, ExplorerForegroundPolicy.ExternalKind.OTHER_APP)
                        }
                        continue
                    }
                    Foreground.TARGET -> Unit
                }
                if (after.nodes.isEmpty() || sameScreen(signature, after)) continue

                val inAppDeadEnd = ExplorerForegroundPolicy.inAppDeadEnd(after)
                if (inAppDeadEnd != null) {
                    markDeadEnd(node, inAppDeadEnd)
                    if (navigateBack("dismiss_dead_end") == null && stopped()) return
                    continue
                }

                val afterSig = screenSignature(after)
                val known = afterSig in screens
                if (!known && screens.size >= config.maxScreens) {
                    screenBudgetReached = true
                    return
                }
                recordScreen(after)
                val from = screens.getValue(signature)
                val transition = ExplorerTransition(node.displayLabel(), screens.getValue(afterSig).id)
                screens[signature] = from.copy(
                    transitions = (from.transitions + transition)
                        .distinctBy { it.elementLabel.lowercase() to it.targetScreenId },
                )
                progress("opened:${node.displayLabel()}", screens.getValue(afterSig).title)

                if (!known && depth + 1 <= config.maxDepth) {
                    exploreScreen(afterSig, depth + 1)
                }
                if (stopped()) return

                val current = driver.currentSnapshot()
                if (!onTarget(current)) {
                    if (!recoverToTarget()) return
                    continue
                }
                if (sameScreen(signature, current)) continue
                // Only unwind when still on the child we opened.
                if (!sameScreen(afterSig, current)) return
                val back = navigateBack("back")
                if (back == null) {
                    if (stopped() || !budgetLeft()) return
                    continue
                }
                if (!sameScreen(signature, back)) return
            }
            // Resume children abandoned when a recovery relaunched the app.
            for (candidate in candidates) {
                val key = nodeKey(candidate)
                if (key in deadEnds) continue
                val edge = screens.getValue(signature).transitions
                    .firstOrNull { it.elementLabel == candidate.displayLabel() } ?: continue
                val childSig = screens.entries.firstOrNull { it.value.id == edge.targetScreenId }?.key
                    ?: continue
                if (childSig !in pending || childSig == signature) continue
                if (stopped() || !budgetLeft() || screenBudgetReached) break
                if (!resumedChildren.add(childSig)) continue
                val before = driver.currentSnapshot()
                if (!onTarget(before) || !sameScreen(signature, before)) return
                val node = actionable(before).firstOrNull { nodeKey(it) == key } ?: continue
                val clicked = driver.click(node.id)
                steps += 1
                settleAfterAction("resume")
                if (cancelled.get()) return
                val after = readAfterAction()
                if (!onTarget(after)) {
                    if (!recoverToTarget()) return
                    continue
                }
                if (!clicked || !sameScreen(childSig, after)) {
                    if (!sameScreen(signature, after)) navigateBack("back")
                    continue
                }
                exploreScreen(childSig, depth + 1)
                if (stopped()) return
                val current = driver.currentSnapshot()
                if (onTarget(current) && sameScreen(childSig, current)) navigateBack("back")
            }
            pending -= signature
        }

        var first = awaitTarget()
        if (!first.settled && !cancelled.get()) {
            VoxDebugLog.w(TAG, "first snapshot not ready pkg=$packageName — relaunching once")
            progress("relaunch_retry", appLabel)
            if (driver.openApp(packageName) || onTarget(driver.currentSnapshot())) {
                first = awaitTarget()
            }
        }
        if (cancelled.get()) return failed(cancelReason ?: "cancelled")
        val rootSnap = first.snapshot
        if (!first.settled || rootSnap == null || !onTarget(rootSnap) ||
            (rootSnap.nodes.isEmpty() && !rootSnap.hasWebView)
        ) {
            val last = rootSnap ?: driver.currentSnapshot()
            return failed(
                if (onTarget(last)) ExplorerStatusClassifier.REASON_EMPTY_SNAPSHOT
                else "target_not_foreground",
            )
        }

        val rootSig = recordScreen(rootSnap)
        val actionableOnRoot = screens.getValue(rootSig).elements.size
        progress("start", screens.getValue(rootSig).title)

        exploreScreen(rootSig, depth = 0)

        // A relaunch may land on a different main screen than the first snapshot.
        var resumes = 0
        while (rootSig in pending && resumes < config.maxRecoveriesPerApp &&
            !stopped() && budgetLeft() && !screenBudgetReached
        ) {
            resumes += 1
            val snap = driver.currentSnapshot()
            if (!onTarget(snap)) {
                if (!recoverToTarget()) break
                continue
            }
            if (snap.nodes.isEmpty()) break
            val sig = if (sameScreen(rootSig, snap)) rootSig else screenSignature(snap)
            if (sig != rootSig) {
                if (sig !in screens && screens.size >= config.maxScreens) {
                    screenBudgetReached = true
                    break
                }
                val fresh = sig !in tried
                recordScreen(snap)
                if (!fresh && sig !in pending) break
                exploreScreen(sig, depth = 0)
                if (sig !in pending) {
                    pending -= rootSig
                    break
                }
                continue
            }
            val triedBefore = tried[rootSig]?.size ?: 0
            exploreScreen(rootSig, depth = 0)
            if (rootSig in pending && (tried[rootSig]?.size ?: 0) == triedBefore) break
        }

        val screenList = screens.values.toList()
        val recipes = screenList.sumOf { it.transitions.size }
        val settleAvg = if (settleSamples.isEmpty()) 0L else settleSamples.sum() / settleSamples.size
        val outcome = ExplorerStatusClassifier.classify(
            ExplorerStatusClassifier.Input(
                screens = screenList.size,
                stepsTaken = steps,
                recipes = recipes,
                actionableOnRoot = actionableOnRoot,
                maxSteps = config.maxSteps,
                timedOut = timedOut(),
                cancelled = cancelled.get(),
                cancelReason = cancelReason,
                recoveryExhausted = recoveryExhausted,
                queueEmpty = pending.isEmpty() && !screenBudgetReached,
                screenBudgetReached = screenBudgetReached,
                rootTitle = rootSnap.title,
                rootLabels = rootSnap.nodes.map { it.displayLabel() },
                hasWebViewHint = rootSnap.hasWebView ||
                    ExplorerStatusClassifier.looksLikeWebView(rootSnap.nodes),
                hasPasswordField = rootSnap.nodes.any { it.isPassword },
            ),
        )
        VoxDebugLog.i(
            TAG,
            "explore result pkg=$packageName status=${outcome.status} detail=${outcome.detail} " +
                "steps=$steps screens=${screenList.size} recipes=$recipes " +
                "settle_avg_ms=$settleAvg recoveries=${recovery.used}/${config.maxRecoveriesPerApp}",
        )
        return AppUiMapDraft(
            packageName = packageName,
            appLabel = appLabel,
            appVersionCode = appVersionCode,
            appVersionName = appVersionName,
            exploredAtMs = clockMs(),
            status = outcome.status,
            screens = screenList,
            promptSummary = AppUiMapPromptBuilder.build(appLabel, packageName, screenList),
            externalExits = externalExits.toList(),
            stepsTaken = steps,
            cancelReason = outcome.detail,
            settleAvgMs = settleAvg,
            recoveries = recovery.used,
        )
    }

    companion object {
        private const val TAG = "AppExplorerEngine"

        private val BACK_LABELS = setOf(
            "back", "navigate up", "назад", "перейти вверх", "вернуться",
        )

        private fun nodeKey(node: ExplorerNode): String =
            node.displayLabel().lowercase() + "|" + node.viewIdResourceName.orEmpty()

        private fun isBackControl(node: ExplorerNode): Boolean =
            node.displayLabel().lowercase() in BACK_LABELS

        /** Same screen when signatures match or most labels overlap (live counters, clocks). */
        internal fun sameScreen(signature: String, snap: ExplorerScreenSnapshot): Boolean {
            val other = screenSignature(snap)
            if (other == signature) return true
            val a = signature.split('|', limit = 3)
            val b = other.split('|', limit = 3)
            if (a.size < 3 || b.size < 3 || a[0] != b[0] || a[1] != b[1]) return false
            val left = a[2].split(',').filter { it.isNotEmpty() }.toSet()
            val right = b[2].split(',').filter { it.isNotEmpty() }.toSet()
            if (left.size < 4 || right.size < 4) return false
            val overlap = left.intersect(right).size.toDouble()
            return overlap / left.union(right).size >= 0.75
        }

        fun screenSignature(snapshot: ExplorerScreenSnapshot): String {
            val labels = snapshot.nodes
                .map { it.displayLabel().lowercase() }
                .filter { it.isNotBlank() }
                .sorted()
                .take(16)
            val title = snapshot.title.trim().lowercase()
            return buildString {
                append(snapshot.packageName.orEmpty().lowercase())
                append('|')
                append(title)
                append('|')
                append(labels.joinToString(","))
            }
        }
    }
}

/** Compact, token-efficient summary for agent prompt injection. */
object AppUiMapPromptBuilder {
    fun build(
        appLabel: String,
        packageName: String,
        screens: List<ExploredScreen>,
        maxChars: Int = 1200,
    ): String {
        if (screens.isEmpty()) return ""
        val sb = StringBuilder()
        sb.append("APP UI MAP: ").append(appLabel.ifBlank { packageName })
        sb.append(" (").append(packageName).append(")\n")
        for ((index, screen) in screens.withIndex()) {
            if (sb.length > maxChars) break
            val title = screen.title.ifBlank { "Screen ${index + 1}" }
            val buttons = screen.elements.map { it.label }.distinct().take(10)
            val nav = screen.transitions
                .map { "${it.elementLabel}→${shortId(it.targetScreenId)}" }
                .take(6)
            sb.append("- ").append(title)
            if (buttons.isNotEmpty()) {
                sb.append(": ").append(buttons.joinToString(", "))
            }
            if (nav.isNotEmpty()) {
                sb.append(" | nav ").append(nav.joinToString("; "))
            }
            sb.append('\n')
        }
        return sb.toString().trim().take(maxChars)
    }

    private fun shortId(id: String): String =
        id.substringAfterLast('_').take(6).ifBlank { id.take(6) }
}
