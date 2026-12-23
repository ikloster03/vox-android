package ru.vox.feature.a11y.explorer

import java.util.ArrayDeque
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Bounded read-only BFS crawler over an app accessibility tree.
 * Never types, toggles, or activates mutating controls — see [ExplorerActionGuard].
 * Strictly contained to [targetPackage]; never spam Back; recover via openApp.
 */
class AppExplorerEngine(
    private val driver: ExplorerTreeDriver,
    private val config: ExplorerConfig = ExplorerConfig(),
    private val clockMs: () -> Long = { System.currentTimeMillis() },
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
        val queue = ArrayDeque<String>()
        var steps = 0
        var depth = 0
        var recoveryAttempts = 0
        var stopReason: String? = null

        fun timedOut(): Boolean = clockMs() - startedAt >= config.timeoutMs

        fun belongsToTarget(pkg: String?): Boolean =
            pkg != null && pkg.equals(packageName, ignoreCase = true)

        fun sleepPoll() {
            if (config.foregroundPollMs <= 0L) return
            try {
                Thread.sleep(config.foregroundPollMs.coerceAtMost(50L))
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }

        fun waitForTargetForeground(): Boolean {
            // Fast path — already on target (unit tests / warm launch).
            if (belongsToTarget(driver.currentSnapshot().packageName)) return true
            if (config.foregroundWaitMs <= 0L) {
                return belongsToTarget(driver.currentSnapshot().packageName)
            }
            // Wall clock for sleeps so fake explore clocks cannot hang the wait loop.
            val deadline = System.currentTimeMillis() + config.foregroundWaitMs
            while (System.currentTimeMillis() < deadline) {
                if (cancelled.get()) return false
                val snap = driver.currentSnapshot()
                if (belongsToTarget(snap.packageName)) return true
                sleepPoll()
            }
            return belongsToTarget(driver.currentSnapshot().packageName)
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
            val ok = driver.pressBack()
            depth = (depth - 1).coerceAtLeast(0)
            steps += 1
            driver.settle()
            return ok
        }

        /**
         * Recover when we left [packageName]. At most one Back (if exit was from a click
         * and we are not already on a launcher), then openApp + wait.
         * Returns false when recovery failed and exploration should stop.
         */
        fun recoverToTarget(
            exitLabel: String?,
            allowOneBack: Boolean,
        ): Boolean {
            if (exitLabel != null) externalExits += exitLabel
            val currentPkg = driver.currentSnapshot().packageName
            if (belongsToTarget(currentPkg)) {
                depth = 0
                return true
            }
            val onLauncher = ExplorerActionGuard.isLauncherPackage(currentPkg)
            if (allowOneBack && !onLauncher) {
                // Depth unknown after leaving the app — do not decrement depth via safePressBack.
                driver.pressBack()
                steps += 1
                driver.settle()
                if (belongsToTarget(driver.currentSnapshot().packageName)) {
                    depth = 0
                    return true
                }
            }
            while (recoveryAttempts < config.maxRecoveryAttempts) {
                recoveryAttempts += 1
                val opened = driver.openApp(packageName)
                driver.settle()
                val ok = opened && waitForTargetForeground()
                if (ok) {
                    depth = 0
                    onProgress(
                        ExplorerProgress(
                            stepsTaken = steps,
                            screensFound = screens.size,
                            currentTitle = appLabel,
                            message = "recovered:$packageName",
                        ),
                    )
                    return true
                }
            }
            stopReason = "recovery_exhausted"
            cancel("recovery_exhausted")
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

        // Wait until the target owns the foreground before any exploration action.
        if (!waitForTargetForeground()) {
            return AppUiMapDraft(
                packageName = packageName,
                appLabel = appLabel,
                appVersionCode = appVersionCode,
                appVersionName = appVersionName,
                exploredAtMs = clockMs(),
                status = ExplorationStatus.FAILED,
                screens = emptyList(),
                promptSummary = "",
                cancelReason = "target_not_foreground",
            )
        }

        val root = snapshotScreen()
        if (root == null) {
            return AppUiMapDraft(
                packageName = packageName,
                appLabel = appLabel,
                appVersionCode = appVersionCode,
                appVersionName = appVersionName,
                exploredAtMs = clockMs(),
                status = ExplorationStatus.FAILED,
                screens = emptyList(),
                promptSummary = "",
                cancelReason = "empty_target_snapshot",
            )
        }
        screens[root.first] = root.second
        visitedSignatures += root.first
        queue.add(root.first)
        depth = 0
        onProgress(
            ExplorerProgress(
                stepsTaken = 0,
                screensFound = 1,
                currentTitle = root.second.title,
                message = "start",
            ),
        )

        while (queue.isNotEmpty() &&
            steps < config.maxSteps &&
            screens.size < config.maxScreens &&
            !cancelled.get() &&
            !timedOut()
        ) {
            val currentSig = queue.removeFirst()
            val current = screens[currentSig] ?: continue

            val here = driver.currentSnapshot()
            if (!belongsToTarget(here.packageName)) {
                if (!recoverToTarget(exitLabel = null, allowOneBack = false)) break
            }

            val hereAfter = driver.currentSnapshot()
            val hereSig = screenSignature(hereAfter)
            if (belongsToTarget(hereAfter.packageName) && hereSig != currentSig) {
                // Unwind toward the screen we intend to explore — never below depth 0.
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
                    if (!belongsToTarget(driver.currentSnapshot().packageName)) {
                        if (!recoverToTarget(null, allowOneBack = false)) break
                        break
                    }
                }
            }

            val live = driver.currentSnapshot()
            if (!belongsToTarget(live.packageName)) {
                if (!recoverToTarget(null, allowOneBack = false)) break
                continue
            }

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
                if (cancelled.get() || timedOut() || steps >= config.maxSteps) break
                val label = node.displayLabel()
                if (label in externalExits) continue
                if (current.transitions.any { it.elementLabel.equals(label, ignoreCase = true) }) {
                    continue
                }

                val beforeSnap = driver.currentSnapshot()
                if (!belongsToTarget(beforeSnap.packageName)) {
                    if (!recoverToTarget(null, allowOneBack = false)) break
                    break
                }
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

                val beforeSig = screenSignature(beforeSnap)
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
                val clicked = driver.click(node.id)
                steps += 1
                driver.settle()
                if (!clicked) continue

                val after = driver.currentSnapshot()
                if (!belongsToTarget(after.packageName)) {
                    onProgress(
                        ExplorerProgress(
                            stepsTaken = steps,
                            screensFound = screens.size,
                            currentTitle = current.title,
                            message = "external_exit:$label",
                        ),
                    )
                    if (!recoverToTarget(exitLabel = label, allowOneBack = true)) break
                    continue
                }

                val afterSig = screenSignature(after)
                if (afterSig == beforeSig) {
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
                screens[beforeSig] = from.copy(
                    transitions = (from.transitions + transition)
                        .distinctBy { it.elementLabel.lowercase() to it.targetScreenId },
                )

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

                // Unwind to the parent screen so sibling taps stay on the same parent.
                if (screenSignature(driver.currentSnapshot()) != beforeSig) {
                    if (!safePressBack("sibling_unwind")) {
                        // At root — re-open target if somehow outside.
                        if (!belongsToTarget(driver.currentSnapshot().packageName)) {
                            if (!recoverToTarget(null, allowOneBack = false)) break
                        }
                    } else if (!belongsToTarget(driver.currentSnapshot().packageName)) {
                        if (!recoverToTarget(null, allowOneBack = false)) break
                    }
                }
            }
        }

        val status = when {
            stopReason == "recovery_exhausted" && screens.isNotEmpty() -> ExplorationStatus.PARTIAL
            cancelled.get() && screens.isNotEmpty() -> ExplorationStatus.PARTIAL
            timedOut() && screens.isNotEmpty() -> ExplorationStatus.PARTIAL
            steps >= config.maxSteps && screens.size > 1 -> ExplorationStatus.PARTIAL
            screens.isEmpty() -> ExplorationStatus.FAILED
            else -> ExplorationStatus.COMPLETED
        }
        val screenList = screens.values.toList()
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
            status = status,
            screens = screenList,
            promptSummary = summary,
            externalExits = externalExits.toList(),
            stepsTaken = steps,
            cancelReason = cancelReason ?: stopReason,
        )
    }

    companion object {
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
