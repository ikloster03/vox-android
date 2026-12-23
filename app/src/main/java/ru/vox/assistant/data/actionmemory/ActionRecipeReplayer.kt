package ru.vox.assistant.data.actionmemory

import ru.vox.assistant.data.ActionMemoryStore
import ru.vox.assistant.data.ActionRecipe
import ru.vox.assistant.data.ActionRecipeStep
import ru.vox.core.debug.VoxDebugLog

/**
 * Locally replays an [ActionRecipe] without sending screen trees to the LLM.
 */
class ActionRecipeReplayer(
    private val device: ActionRecipeDeviceGateway,
    private val store: ActionMemoryStore,
) {
    sealed class Outcome {
        data class Success(
            val recipe: ActionRecipe,
            val completedSteps: List<ActionRecipeStep>,
        ) : Outcome()

        data class Fallback(
            val recipe: ActionRecipe,
            val completedSteps: List<ActionRecipeStep>,
            val reason: String,
            val failedStepOrdinal: Int,
        ) : Outcome()

        data class Aborted(
            val recipe: ActionRecipe,
            val completedSteps: List<ActionRecipeStep>,
            val reason: String,
        ) : Outcome()
    }

    suspend fun replay(
        recipe: ActionRecipe,
        slotValues: Map<String, String>,
        nowMs: Long = System.currentTimeMillis(),
        userQueryHint: String? = null,
    ): Outcome {
        VoxDebugLog.i(LOG_TAG, "replay id=${recipe.id} steps=${recipe.steps.size}")
        val completed = mutableListOf<ActionRecipeStep>()
        val expectedPackage = recipe.packageName.trim()

        if (expectedPackage.isNotEmpty() && recipe.appVersionCode > 0L) {
            val liveVersion = device.appVersionCode(expectedPackage)
            if (liveVersion > 0L && liveVersion != recipe.appVersionCode) {
                VoxDebugLog.i(
                    LOG_TAG,
                    "fallback version mismatch stored=${recipe.appVersionCode} live=$liveVersion",
                )
                // Still attempt steps; rematch miss will fallback. Soft warning only.
            }
        }

        for (step in recipe.steps.sortedBy { it.ordinal }) {
            if (!device.isExecutionActive()) {
                VoxDebugLog.i(LOG_TAG, "aborted — execution inactive")
                return Outcome.Aborted(recipe, completed.toList(), "execution_inactive")
            }
            device.noteStep(step.actionType, step.humanLabel)
            VoxDebugLog.i(LOG_TAG, "step ordinal=${step.ordinal} type=${step.actionType}")

            val ok = when (step.actionType.lowercase()) {
                ActionRecipeRecorder.ACTION_OPEN_APP -> {
                    val pkg = step.argValue?.trim().orEmpty()
                        .ifBlank { step.selector.packageName?.trim().orEmpty() }
                        .ifBlank { expectedPackage }
                    if (pkg.isEmpty()) {
                        return fallback(recipe, completed, "open_app_missing_package", step.ordinal, nowMs)
                    }
                    val launched = device.openApp(pkg)
                    if (!launched) {
                        return fallback(recipe, completed, "open_app_failed", step.ordinal, nowMs)
                    }
                    device.awaitScreenReady()
                    true
                }
                "navigate_back", "back" -> {
                    device.performBack().also {
                        if (it) device.awaitScreenReady()
                    }
                }
                "click", "set_text", "scroll" -> {
                    device.awaitScreenReady()
                    val livePkg = device.currentPackage()?.trim().orEmpty()
                    val stepPkg = step.selector.packageName?.trim().orEmpty()
                    if (
                        stepPkg.isNotEmpty() &&
                        livePkg.isNotEmpty() &&
                        !livePkg.equals(stepPkg, ignoreCase = true)
                    ) {
                        return fallback(
                            recipe,
                            completed,
                            "unexpected_package:$livePkg",
                            step.ordinal,
                            nowMs,
                        )
                    }
                    val liveNodes = device.currentNodes()
                    val matched = if (step.actionType.equals("click", ignoreCase = true)) {
                        val resolved = ActionRecipeRowGuard.resolveClickTarget(
                            step = step,
                            liveNodes = liveNodes,
                            slotValues = slotValues,
                            userQueryHint = userQueryHint,
                        )
                        if (resolved.abortReason != null) {
                            return fallback(
                                recipe,
                                completed,
                                resolved.abortReason,
                                step.ordinal,
                                nowMs,
                            )
                        }
                        resolved.node
                    } else {
                        val target = ActionNodeSelectorFactory.toDistilledTarget(step.selector)
                        NodeRematchBridge.find(liveNodes, target)
                    }
                    if (matched == null) {
                        // Version mismatch strengthens fallback reason.
                        val reason = if (
                            expectedPackage.isNotEmpty() &&
                            recipe.appVersionCode > 0L &&
                            device.appVersionCode(expectedPackage).let {
                                it > 0L && it != recipe.appVersionCode
                            }
                        ) {
                            "version_or_selector_miss"
                        } else {
                            "node_not_found"
                        }
                        return fallback(recipe, completed, reason, step.ordinal, nowMs)
                    }
                    if (!matched.row.isNullOrBlank()) {
                        VoxDebugLog.i(
                            LOG_TAG,
                            "target row=${matched.row} id=${matched.id} type=${step.actionType}",
                        )
                    }
                    when (step.actionType.lowercase()) {
                        "click" -> device.performClick(
                            matched.id,
                            matched.left,
                            matched.top,
                            matched.right,
                            matched.bottom,
                        )
                        "set_text" -> {
                            val text = resolveTextArg(step, slotValues)
                            if (text == null) {
                                return fallback(
                                    recipe,
                                    completed,
                                    "missing_slot:${step.slotName}",
                                    step.ordinal,
                                    nowMs,
                                )
                            }
                            device.performSetText(matched.id, text)
                        }
                        "scroll" -> device.performScroll(matched.id)
                        else -> false
                    }.also {
                        if (it) device.awaitScreenReady()
                    }
                }
                else -> {
                    return fallback(
                        recipe,
                        completed,
                        "unsupported_step:${step.actionType}",
                        step.ordinal,
                        nowMs,
                    )
                }
            }

            if (!ok) {
                return fallback(recipe, completed, "step_failed:${step.actionType}", step.ordinal, nowMs)
            }
            completed += step
        }

        store.recordSuccess(recipe.id, nowMs = nowMs)
        VoxDebugLog.i(LOG_TAG, "replay success id=${recipe.id}")
        return Outcome.Success(recipe, completed.toList())
    }

    private fun resolveTextArg(
        step: ActionRecipeStep,
        slotValues: Map<String, String>,
    ): String? {
        val slot = step.slotName?.trim().orEmpty()
        if (slot.isNotEmpty()) {
            return slotValues[slot]?.takeIf { it.isNotBlank() }
        }
        return step.argValue
    }

    private fun fallback(
        recipe: ActionRecipe,
        completed: List<ActionRecipeStep>,
        reason: String,
        failedOrdinal: Int,
        nowMs: Long,
    ): Outcome.Fallback {
        store.recordFailure(recipe.id, nowMs = nowMs)
        VoxDebugLog.i(
            LOG_TAG,
            "fallback id=${recipe.id} reason=$reason at=$failedOrdinal completed=${completed.size}",
        )
        return Outcome.Fallback(
            recipe = recipe,
            completedSteps = completed,
            reason = reason,
            failedStepOrdinal = failedOrdinal,
        )
    }

    companion object {
        private const val LOG_TAG = "ActionMemory"
    }
}

/**
 * Thin bridge so `:app` unit tests can stub rematch without Android instrumentation.
 */
object NodeRematchBridge {
    fun find(
        liveNodes: List<ru.vox.feature.a11y.ScreenDistiller.DistilledNode>,
        target: ru.vox.feature.a11y.ScreenDistiller.DistilledNode,
    ): ru.vox.feature.a11y.ScreenDistiller.DistilledNode? =
        ru.vox.feature.a11y.NodeRematchPolicy.findBestMatch(liveNodes, target)
}
