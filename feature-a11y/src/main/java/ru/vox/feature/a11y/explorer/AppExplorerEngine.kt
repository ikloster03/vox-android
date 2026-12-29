package ru.vox.feature.a11y.explorer

import java.util.ArrayDeque
import java.util.concurrent.atomic.AtomicBoolean
import ru.vox.feature.a11y.VoxAccessibilityService

/**
 * Bounded read-only BFS crawler over an app accessibility tree.
 * Never types, toggles, or activates mutating controls — see [ExplorerActionGuard].
 * Strictly contained to [targetPackage]; recover via Back×N then openApp.
 */
class AppExplorerEngine(
    private val driver: ExplorerTreeDriver,
    private val config: ExplorerConfig = ExplorerConfig(),
    private val clockMs: () -> Long = { System.currentTimeMillis() },
    private val sleepMs: (Long) -> Unit = { ms ->
        if (ms > 0L) {
            try {
                Thread.sleep(ms)
            } catch (_: InterruptedException) {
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

        val pkgDecision = ExplorerActionGuard.canExplorePackage(packageName)
        if (pkgDecision is ExplorerActionGuard.Decision.Block) {
            return AppUiMapDraft(
                packageName = packageName,
                appLabel = appLabel,
                appVersionCode = appVersionCode,
                appVersionName = appVersionName,
                exploredAtMs = clockMs(),
                status = ExplorationStatus.FAILED,
                screens = emptyList(),
                promptSummary = "",
                cancelReason = pkgDecision.reason,
            )
        }

        val startedAt = clockMs()
        val screens = linkedMapOf<String, ExploredScreen>()
        val visitedSignatures = mutableSetOf<String>()
        val externalExits = linkedSetOf<String>()
        val exploredActions = mutableMapOf<String, MutableSet<String>>()
        val queue = ArrayDeque<String>()
        var steps = 0
        var recoverySteps = 0
        var depth = 0
        var recoveryAttempts = 0
        var recoveries = 0
        val settleSamples = mutableListOf<Long>()
        var stopReason: String? = null
        var recoveryExhausted = false
        var emptySnapshot = false
        var actionableOnRoot = 0
        var rootTitle = ""
        var rootLabels: List<String> = emptyList()
        var hasWebViewHint = false

        fun timedOut(): Boolean = clockMs() - startedAt >= config.timeoutMs

        fun budgetLeft(): Boolean = steps < config.maxSteps

        /** Consume one exploration step; false when budget already exhausted. */
        fun consumeExplorationStep(): Boolean {
            if (!budgetLeft()) return false
            steps += 1
            return true
        }

        fun recordRecoveryStep() {
            recoverySteps += 1
        }

        fun belongsToTarget(pkg: String?): Boolean =
            pkg != null && pkg.equals(packageName, ignoreCase = true)

        fun isIgnorableForeign(pkg: String?): Boolean {
            if (pkg.isNullOrBlank()) return true
            if (ExplorerActionGuard.isSystemUiOrImePackage(pkg)) return true
            if (pkg.equals(VoxAccessibilityService.OWN_PACKAGE, ignoreCase = true)) return true
            return false
        }

        fun isAwayFromTarget(pkg: String?): Boolean {
            if (belongsToTarget(pkg)) return false
            if (isIgnorableForeign(pkg)) return false
            return true
        }

        fun wallOrExploreNow(): Long =
            if (config.useExploreClockForWaits) clockMs() else System.currentTimeMillis()

        fun doSleep(ms: Long) {
            if (ms <= 0L) return
            if (config.useExploreClockForWaits) {
                // Fake clocks in tests advance externally; sleep is a no-op hook.
                sleepMs(0L)
            } else {
                sleepMs(ms)
            }
        }

        fun settleAfterAction(reason: String): Long {
            val result = ExplorerUiSettle.waitUntilSettled(
                minMs = config.settleMinMs,
                maxMs = config.settleMaxMs,
                quietMs = config.settleQuietMs,
                pollMs = config.settlePollMs,
                readFingerprint = {
                    val snap = driver.currentSnapshot()
                    ExplorerStructuralFingerprint.of(snap)
                },
                sleepMs = { ms ->
                    if (config.useExploreClockForWaits) Unit else doSleep(ms)
                },
                nowMs = { wallOrExploreNow() },
                shouldAbort = { cancelled.get() },
            )
            // Keep driver.settle as a no-op hook for OEM drivers when engine settle is disabled.
            if (config.settleMaxMs <= 0L) {
                driver.settle()
            }
            settleSamples += result.elapsedMs
            onProgress(
                ExplorerProgress(
                    stepsTaken = steps,
                    screensFound = screens.size,
                    currentTitle = screens.values.lastOrNull()?.title.orEmpty(),
                    message = "settleMs=${result.elapsedMs}:$reason",
                ),
            )
            return result.elapsedMs
        }

        fun waitForTargetForeground(): Boolean {
            if (belongsToTarget(driver.currentSnapshot().packageName)) return true
            if (config.foregroundWaitMs <= 0L) {
                return belongsToTarget(driver.currentSnapshot().packageName)
            }
            val deadline = System.currentTimeMillis() + config.foregroundWaitMs
            while (System.currentTimeMillis() < deadline) {
                if (cancelled.get()) return false
                val snap = driver.currentSnapshot()
                if (belongsToTarget(snap.packageName)) return true
                doSleep(config.foregroundPollMs.coerceAtMost(50L))
            }
            return belongsToTarget(driver.currentSnapshot().packageName)
        }

        fun waitStableTarget(allowRelaunch: Boolean): Boolean {
            fun attempt(): Boolean {
                if (config.firstSnapshotTimeoutMs <= 0L) {
                    val snap = driver.currentSnapshot()
                    return belongsToTarget(snap.packageName) && snap.nodes.isNotEmpty()
                }
                val result = ExplorerUiSettle.waitForStableTargetSnapshot(
                    timeoutMs = config.firstSnapshotTimeoutMs,
                    quietMs = config.firstSnapshotQuietMs,
                    pollMs = config.foregroundPollMs.coerceAtLeast(50L),
                    isTargetForeground = { belongsToTarget(it.packageName) },
                    isNonEmpty = { it.nodes.isNotEmpty() },
                    readSnapshot = { driver.currentSnapshot() },
                    sleepMs = { ms ->
                        if (config.useExploreClockForWaits) {
                            // Tests drive snapshots synchronously — no wall sleep.
                        } else {
                            doSleep(ms)
                        }
                    },
                    nowMs = {
                        if (config.useExploreClockForWaits) clockMs() else System.currentTimeMillis()
                    },
                    shouldAbort = { cancelled.get() },
                )
                return result.settled && !result.aborted
            }

            if (attempt()) return true
            if (!allowRelaunch || cancelled.get()) return false
            onProgress(
                ExplorerProgress(
                    stepsTaken = steps,
                    screensFound = screens.size,
                    currentTitle = appLabel,
                    message = "relaunch_retry:$packageName",
                ),
            )
            val opened = driver.openApp(packageName)
            if (!config.useExploreClockForWaits) {
                driver.settle()
            }
            if (!opened && !waitForTargetForeground()) return false
            return attempt()
        }

        fun safePressBack(reason: String): Boolean {
            if (depth <= 0) {
                onProgress(
                    ExplorerProgress(
                        stepsTaken = steps,
                        screensFound = screens.size,
                        currentTitle = screens.values.lastOrNull()?.title.orEmpty(),
                        message = "skip_back_at_root:$reason",
                    ),
                )
                return false
            }
            if (!consumeExplorationStep()) {
                onProgress(
                    ExplorerProgress(
                        stepsTaken = steps,
                        screensFound = screens.size,
                        currentTitle = screens.values.lastOrNull()?.title.orEmpty(),
                        message = "skip_back_budget:$reason",
                    ),
                )
                return false
            }
            val ok = driver.pressBack()
            depth = (depth - 1).coerceAtLeast(0)
            settleAfterAction("back:$reason")
            return ok
        }

        /**
         * Recover when we left [packageName].
         * Back up to [ExplorerConfig.maxBackRecovery], then openApp + wait.
         * Returns false when recovery failed and exploration should stop (LOST_APP).
         */
        fun recoverToTarget(
            exitLabel: String?,
            allowBack: Boolean,
        ): Boolean {
            if (exitLabel != null) externalExits += exitLabel
            val currentPkg = driver.currentSnapshot().packageName
            if (belongsToTarget(currentPkg) || isIgnorableForeign(currentPkg)) {
                if (belongsToTarget(driver.currentSnapshot().packageName)) {
                    depth = 0
                    return true
                }
            }
            recoveries += 1
            onProgress(
                ExplorerProgress(
                    stepsTaken = steps,
                    screensFound = screens.size,
                    currentTitle = appLabel,
                    message = "recovery_start:$currentPkg budget=${config.maxRecoveryAttempts}",
                ),
            )

            if (allowBack) {
                var backs = 0
                while (backs < config.maxBackRecovery) {
                    if (cancelled.get() || timedOut()) break
                    val pkg = driver.currentSnapshot().packageName
                    if (belongsToTarget(pkg)) {
                        depth = 0
                        onProgress(
                            ExplorerProgress(
                                stepsTaken = steps,
                                screensFound = screens.size,
                                currentTitle = appLabel,
                                message = "recovered_via_back:$backs",
                            ),
                        )
                        return true
                    }
                    if (isIgnorableForeign(pkg)) {
                        // Wait for target / ignore overlay flicker.
                        settleAfterAction("ignore_overlay")
                        if (belongsToTarget(driver.currentSnapshot().packageName)) {
                            depth = 0
                            return true
                        }
                    }
                    driver.pressBack()
                    backs += 1
                    recordRecoveryStep()
                    settleAfterAction("recovery_back:$backs")
                    onProgress(
                        ExplorerProgress(
                            stepsTaken = steps,
                            screensFound = screens.size,
                            currentTitle = appLabel,
                            message = "recovery_back:$backs pkg=${driver.currentSnapshot().packageName}",
                        ),
                    )
                }
            }

            while (recoveryAttempts < config.maxRecoveryAttempts) {
                recoveryAttempts += 1
                recordRecoveryStep()
                val opened = driver.openApp(packageName)
                settleAfterAction("recovery_open:$recoveryAttempts")
                val ok = opened && waitStableTarget(allowRelaunch = false)
                if (ok) {
                    depth = 0
                    onProgress(
                        ExplorerProgress(
                            stepsTaken = steps,
                            screensFound = screens.size,
                            currentTitle = appLabel,
                            message = "recovered_relaunch:$packageName attempt=$recoveryAttempts",
                        ),
                    )
                    return true
                }
            }
            stopReason = ExplorerStatusClassifier.REASON_RECOVERY_EXHAUSTED
            recoveryExhausted = true
            cancel(ExplorerStatusClassifier.REASON_RECOVERY_EXHAUSTED)
            onProgress(
                ExplorerProgress(
                    stepsTaken = steps,
                    screensFound = screens.size,
                    currentTitle = appLabel,
                    message = "recovery_exhausted attempts=$recoveryAttempts",
                ),
            )
            return false
        }

        fun elementsFrom(snap: ExplorerScreenSnapshot): List<ExplorerElement> =
            snap.nodes
                .asSequence()
                .filter {
                    ExplorerActionGuard.canClickInTarget(
                        targetPackage = packageName,
                        foregroundPackage = snap.packageName,
                        element = it.toProbe(),
                        statusBarBottomPx = snap.statusBarBottomPx,
                        navBarTopPx = snap.navBarTopPx,
                    ) is ExplorerActionGuard.Decision.Allow
                }
                .take(config.maxElementsPerScreen)
                .map {
                    ExplorerElement(
                        label = it.displayLabel(),
                        text = it.text,
                        contentDescription = it.contentDescription,
                        viewIdResourceName = it.viewIdResourceName,
                        roleOrType = it.className?.substringAfterLast('.'),
                        clickable = it.isClickable,
                    )
                }
                .distinctBy { it.label.lowercase() }
                .toList()

        fun screenIdFor(signature: String): String =
            screens[signature]?.id
                ?: "s${screens.size + 1}_${signature.hashCode().toUInt().toString(16)}"

        fun snapshotScreen(): Pair<String, ExploredScreen>? {
            val snap = driver.currentSnapshot()
            if (!belongsToTarget(snap.packageName)) return null
            if (snap.nodes.isEmpty()) return null
            val signature = screenSignature(snap)
            val elements = elementsFrom(snap)
            val screen = ExploredScreen(
                id = screenIdFor(signature),
                signature = signature,
                title = snap.title.ifBlank { elements.firstOrNull()?.label.orEmpty() },
                activityHint = snap.activityHint,
                elements = elements,
                transitions = screens[signature]?.transitions.orEmpty(),
            )
            return signature to screen
        }

        // Wait until the target owns a stable non-empty foreground before any action.
        if (!waitStableTarget(allowRelaunch = true)) {
            emptySnapshot = true
            val stillAway = isAwayFromTarget(driver.currentSnapshot().packageName) ||
                !belongsToTarget(driver.currentSnapshot().packageName)
            val reason = if (stillAway && driver.currentSnapshot().nodes.isEmpty()) {
                ExplorerStatusClassifier.REASON_EMPTY_SNAPSHOT
            } else if (!belongsToTarget(driver.currentSnapshot().packageName)) {
                "target_not_foreground"
            } else {
                ExplorerStatusClassifier.REASON_EMPTY_SNAPSHOT
            }
            return AppUiMapDraft(
                packageName = packageName,
                appLabel = appLabel,
                appVersionCode = appVersionCode,
                appVersionName = appVersionName,
                exploredAtMs = clockMs(),
                status = ExplorationStatus.FAILED,
                screens = emptyList(),
                promptSummary = "",
                cancelReason = reason,
                settleAvgMs = 0L,
                recoveries = recoveries,
            )
        }

        val root = snapshotScreen()
        if (root == null) {
            emptySnapshot = true
            return AppUiMapDraft(
                packageName = packageName,
                appLabel = appLabel,
                appVersionCode = appVersionCode,
                appVersionName = appVersionName,
                exploredAtMs = clockMs(),
                status = ExplorationStatus.FAILED,
                screens = emptyList(),
                promptSummary = "",
                cancelReason = ExplorerStatusClassifier.REASON_EMPTY_SNAPSHOT,
                settleAvgMs = 0L,
                recoveries = recoveries,
            )
        }
        screens[root.first] = root.second
        visitedSignatures += root.first
        queue.add(root.first)
        depth = 0
        actionableOnRoot = root.second.elements.size
        rootTitle = root.second.title
        rootLabels = root.second.elements.map { it.label }
        hasWebViewHint = ExplorerStatusClassifier.looksLikeWebView(driver.currentSnapshot().nodes)
        onProgress(
            ExplorerProgress(
                stepsTaken = 0,
                screensFound = 1,
                currentTitle = root.second.title,
                message = "start",
            ),
        )

        while (queue.isNotEmpty() &&
            budgetLeft() &&
            screens.size < config.maxScreens &&
            !cancelled.get() &&
            !timedOut()
        ) {
            val currentSig = queue.removeFirst()
            val current = screens[currentSig] ?: continue

            val here = driver.currentSnapshot()
            if (isAwayFromTarget(here.packageName)) {
                if (!recoverToTarget(exitLabel = null, allowBack = true)) break
            } else if (!belongsToTarget(here.packageName) && isIgnorableForeign(here.packageName)) {
                settleAfterAction("wait_target_overlay")
                if (isAwayFromTarget(driver.currentSnapshot().packageName)) {
                    if (!recoverToTarget(null, allowBack = true)) break
                }
            }

            val hereAfter = driver.currentSnapshot()
            val hereSig = screenSignature(hereAfter)
            if (belongsToTarget(hereAfter.packageName) && hereSig != currentSig) {
                var unwind = 0
                while (
                    belongsToTarget(driver.currentSnapshot().packageName) &&
                    screenSignature(driver.currentSnapshot()) != currentSig &&
                    unwind < 6 &&
                    depth > 0
                ) {
                    if (cancelled.get() || timedOut()) break
                    if (!safePressBack("unwind_to:$currentSig")) break
                    unwind += 1
                    if (isAwayFromTarget(driver.currentSnapshot().packageName)) {
                        if (!recoverToTarget(null, allowBack = true)) break
                        break
                    }
                }
            }

            val live = driver.currentSnapshot()
            if (isAwayFromTarget(live.packageName)) {
                if (!recoverToTarget(null, allowBack = true)) break
                continue
            }
            if (!belongsToTarget(live.packageName)) continue

            val candidates = live.nodes.filter {
                ExplorerActionGuard.canClickInTarget(
                    targetPackage = packageName,
                    foregroundPackage = live.packageName,
                    element = it.toProbe(),
                    statusBarBottomPx = live.statusBarBottomPx,
                    navBarTopPx = live.navBarTopPx,
                ) is ExplorerActionGuard.Decision.Allow
            }
            for (node in candidates) {
                if (cancelled.get() || timedOut() || !budgetLeft()) break
                val label = node.displayLabel()
                if (label in externalExits) continue
                val actionKey = ExplorerStructuralFingerprint.actionKey(node)

                val beforeSnap = driver.currentSnapshot()
                if (isAwayFromTarget(beforeSnap.packageName)) {
                    if (!recoverToTarget(null, allowBack = true)) break
                    break
                }
                if (!belongsToTarget(beforeSnap.packageName)) break
                val sourceSig = screenSignature(beforeSnap)
                val source = screens[sourceSig] ?: current
                if (source.transitions.any { it.elementLabel.equals(label, ignoreCase = true) }) {
                    continue
                }
                if (actionKey in exploredActions[sourceSig].orEmpty()) continue
                val gate = ExplorerActionGuard.canClickInTarget(
                    targetPackage = packageName,
                    foregroundPackage = beforeSnap.packageName,
                    element = node.toProbe(),
                    statusBarBottomPx = beforeSnap.statusBarBottomPx,
                    navBarTopPx = beforeSnap.navBarTopPx,
                )
                if (gate is ExplorerActionGuard.Decision.Block) {
                    continue
                }

                val beforeSig = sourceSig
                onProgress(
                    ExplorerProgress(
                        stepsTaken = steps,
                        screensFound = screens.size,
                        currentTitle = current.title,
                        message = "tap:$label",
                        highlightLeft = node.left,
                        highlightTop = node.top,
                        highlightRight = node.right,
                        highlightBottom = node.bottom,
                    ),
                )
                if (!consumeExplorationStep()) break
                exploredActions.getOrPut(beforeSig) { mutableSetOf() } += actionKey
                val clicked = driver.click(node.id)
                settleAfterAction("tap:$label")
                if (!clicked) {
                    driver.onTapSettled(ExplorerTapOutcome(beforeSig, actionKey, progressed = false))
                    continue
                }

                val after = driver.currentSnapshot()
                if (isAwayFromTarget(after.packageName)) {
                    onProgress(
                        ExplorerProgress(
                            stepsTaken = steps,
                            screensFound = screens.size,
                            currentTitle = current.title,
                            message = "external_exit:$label",
                        ),
                    )
                    // Dead-end: share / browser / permission / other app.
                    if (!recoverToTarget(exitLabel = label, allowBack = true)) break
                    continue
                }

                val afterSig = screenSignature(after)
                if (afterSig == beforeSig) {
                    driver.onTapSettled(ExplorerTapOutcome(beforeSig, actionKey, progressed = false))
                    continue
                }

                depth += 1
                val elements = elementsFrom(after)
                val newScreenBase = ExploredScreen(
                    id = screenIdFor(afterSig),
                    signature = afterSig,
                    title = after.title.ifBlank { elements.firstOrNull()?.label.orEmpty() },
                    activityHint = after.activityHint,
                    elements = elements,
                    transitions = screens[afterSig]?.transitions.orEmpty(),
                )

                val from = screens[beforeSig] ?: current
                val transition = ExplorerTransition(
                    elementLabel = label,
                    targetScreenId = newScreenBase.id,
                )
                val transitions = (from.transitions + transition)
                    .distinctBy { it.elementLabel.lowercase() to it.targetScreenId }
                screens[beforeSig] = from.copy(transitions = transitions)
                val progressed = afterSig !in visitedSignatures ||
                    transitions.size > from.transitions.size
                driver.onTapSettled(ExplorerTapOutcome(beforeSig, actionKey, progressed))

                if (afterSig !in visitedSignatures) {
                    visitedSignatures += afterSig
                    screens[afterSig] = newScreenBase
                    queue.add(afterSig)
                } else if (afterSig !in screens) {
                    screens[afterSig] = newScreenBase
                }

                onProgress(
                    ExplorerProgress(
                        stepsTaken = steps,
                        screensFound = screens.size,
                        currentTitle = newScreenBase.title,
                        message = "opened:$label",
                    ),
                )

                if (screenSignature(driver.currentSnapshot()) != beforeSig) {
                    if (!safePressBack("sibling_unwind")) {
                        if (isAwayFromTarget(driver.currentSnapshot().packageName)) {
                            if (!recoverToTarget(null, allowBack = true)) break
                        }
                    } else if (isAwayFromTarget(driver.currentSnapshot().packageName)) {
                        if (!recoverToTarget(null, allowBack = true)) break
                    }
                }
            }
        }

        val screenList = screens.values.toList()
        val recipes = screenList.sumOf { it.transitions.size }
        val settleAvg = if (settleSamples.isEmpty()) {
            0L
        } else {
            settleSamples.sum() / settleSamples.size
        }
        val outcome = ExplorerStatusClassifier.classify(
            ExplorerStatusClassifier.Input(
                screens = screenList.size,
                stepsTaken = steps,
                recipes = recipes,
                actionableOnRoot = actionableOnRoot,
                maxSteps = config.maxSteps,
                timedOut = timedOut(),
                cancelled = cancelled.get(),
                cancelReason = cancelReason ?: stopReason,
                recoveryExhausted = recoveryExhausted,
                emptySnapshot = emptySnapshot,
                queueEmpty = queue.isEmpty(),
                rootTitle = rootTitle,
                rootLabels = rootLabels,
                hasWebViewHint = hasWebViewHint,
            ),
        )
        val summary = AppUiMapPromptBuilder.build(
            appLabel = appLabel,
            packageName = packageName,
            screens = screenList,
        )
        return AppUiMapDraft(
            packageName = packageName,
            appLabel = appLabel,
            appVersionCode = appVersionCode,
            appVersionName = appVersionName,
            exploredAtMs = clockMs(),
            status = outcome.status,
            screens = screenList,
            promptSummary = summary,
            externalExits = externalExits.toList(),
            stepsTaken = steps,
            recoverySteps = recoverySteps,
            cancelReason = outcome.detail ?: cancelReason ?: stopReason,
            settleAvgMs = settleAvg,
            recoveries = recoveries,
        )
    }

    companion object {
        /** Structural signature for progress / stall — ignores volatile text churn. */
        fun screenSignature(snapshot: ExplorerScreenSnapshot): String =
            ExplorerStructuralFingerprint.of(snapshot)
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
