package ru.vox.feature.a11y.explorer

import java.util.ArrayDeque
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Bounded read-only BFS crawler over an app accessibility tree.
 * Never types, toggles, or activates mutating controls — see [ExplorerActionGuard].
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

        fun timedOut(): Boolean = clockMs() - startedAt >= config.timeoutMs

        fun elementsFrom(snap: ExplorerScreenSnapshot): List<ExplorerElement> =
            snap.nodes
                .asSequence()
                .filter { ExplorerActionGuard.evaluateTap(it.toProbe()) is ExplorerActionGuard.Decision.Allow }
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

        fun snapshotScreen(): Pair<String, ExploredScreen> {
            val snap = driver.currentSnapshot()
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

        val (rootSig, rootScreen) = snapshotScreen()
        screens[rootSig] = rootScreen
        visitedSignatures += rootSig
        queue.add(rootSig)
        onProgress(
            ExplorerProgress(
                stepsTaken = 0,
                screensFound = 1,
                currentTitle = rootScreen.title,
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

            // Navigate to this screen if we are not already there.
            val here = driver.currentSnapshot()
            val hereSig = screenSignature(here)
            if (hereSig != currentSig) {
                // Best-effort: Back toward root then stop if still mismatched.
                var unwind = 0
                while (screenSignature(driver.currentSnapshot()) != currentSig && unwind < 6) {
                    if (cancelled.get() || timedOut()) break
                    driver.pressBack()
                    driver.settle()
                    unwind += 1
                    steps += 1
                }
            }

            val live = driver.currentSnapshot()
            if (live.packageName != null &&
                live.packageName != packageName &&
                !live.packageName.equals(packageName, ignoreCase = true)
            ) {
                driver.pressBack()
                driver.settle()
                steps += 1
                continue
            }

            val candidates = live.nodes.filter {
                ExplorerActionGuard.evaluateTap(it.toProbe()) is ExplorerActionGuard.Decision.Allow
            }
            for (node in candidates) {
                if (cancelled.get() || timedOut() || steps >= config.maxSteps) break
                val label = node.displayLabel()
                if (label in externalExits) continue
                // Skip elements that already have a recorded transition from this screen.
                if (current.transitions.any { it.elementLabel.equals(label, ignoreCase = true) }) {
                    continue
                }

                val beforeSig = screenSignature(driver.currentSnapshot())
                val clicked = driver.click(node.id)
                steps += 1
                driver.settle()
                if (!clicked) continue

                val after = driver.currentSnapshot()
                val afterPkg = after.packageName
                if (afterPkg != null && !afterPkg.equals(packageName, ignoreCase = true)) {
                    externalExits += label
                    driver.pressBack()
                    driver.settle()
                    steps += 1
                    onProgress(
                        ExplorerProgress(
                            stepsTaken = steps,
                            screensFound = screens.size,
                            currentTitle = current.title,
                            message = "external_exit:$label",
                        ),
                    )
                    continue
                }

                val afterSig = screenSignature(after)
                if (afterSig == beforeSig) {
                    continue
                }

                val elements = elementsFrom(after)
                val newSig = afterSig
                val newScreenBase = ExploredScreen(
                    id = screenIdFor(newSig),
                    signature = newSig,
                    title = after.title.ifBlank { elements.firstOrNull()?.label.orEmpty() },
                    activityHint = after.activityHint,
                    elements = elements,
                    transitions = screens[newSig]?.transitions.orEmpty(),
                )

                val from = screens[beforeSig] ?: current
                val transition = ExplorerTransition(elementLabel = label, targetScreenId = newScreenBase.id)
                screens[beforeSig] = from.copy(
                    transitions = (from.transitions + transition)
                        .distinctBy { it.elementLabel.lowercase() to it.targetScreenId },
                )

                if (newSig !in visitedSignatures) {
                    visitedSignatures += newSig
                    screens[newSig] = newScreenBase
                    queue.add(newSig)
                } else if (newSig !in screens) {
                    screens[newSig] = newScreenBase
                }

                onProgress(
                    ExplorerProgress(
                        stepsTaken = steps,
                        screensFound = screens.size,
                        currentTitle = newScreenBase.title,
                        message = "opened:$label",
                    ),
                )

                // Unwind to the screen we were exploring so sibling taps stay on the same parent.
                if (screenSignature(driver.currentSnapshot()) != beforeSig) {
                    driver.pressBack()
                    driver.settle()
                    steps += 1
                    // If still elsewhere, leave queue BFS to re-home later.
                }
            }
        }

        val status = when {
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
            cancelReason = cancelReason,
        )
    }

    private fun failedDraft(
        packageName: String,
        appLabel: String,
        appVersionCode: Long,
        appVersionName: String,
        reason: String,
    ): AppUiMapDraft = AppUiMapDraft(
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
