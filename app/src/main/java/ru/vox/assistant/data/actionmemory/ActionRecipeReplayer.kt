package ru.vox.assistant.data.actionmemory

import ru.vox.assistant.data.ActionMemoryStore
import ru.vox.assistant.data.ActionRecipe
import ru.vox.assistant.data.ActionRecipeStep
import ru.vox.core.debug.VoxDebugLog
import ru.vox.feature.a11y.TelegramRecipientGate

/**
 * Locally replays an [ActionRecipe] without sending screen trees to the LLM.
 */
class ActionRecipeReplayer(
    private val device: ActionRecipeDeviceGateway,
    private val store: ActionMemoryStore,
) {
    sealed class Outcome {
        data class Success(val recipe: ActionRecipe, val completedSteps: List<ActionRecipeStep>) :
            Outcome()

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
        // A stored selector or the currently visible chat cannot authorize a recipient.
        expectedTelegramChatQueries: List<String> = emptyList(),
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
                        return fallback(
                            recipe,
                            completed,
                            "open_app_missing_package",
                            step.ordinal,
                            nowMs,
                        )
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
                "click", "set_text", "scroll", ActionRecipeRecorder.ACTION_SET_TOGGLE -> {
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
                    val isSetToggle = step.actionType.equals(
                        ActionRecipeRecorder.ACTION_SET_TOGGLE,
                        ignoreCase = true,
                    )
                    val matched = if (isSetToggle) {
                        val ctx = ActionRecipeRowGuard.resolveRowContext(
                            step.rowContext,
                            slotValues,
                            userQueryHint,
                        )
                        val time = ru.vox.feature.a11y.ToggleSetPolicy.extractTime(ctx)
                        val hits = if (time != null) {
                            ru.vox.feature.a11y.ToggleSetPolicy.togglesForTime(liveNodes, time)
                        } else {
                            liveNodes.filter {
                                ctx != null &&
                                    ru.vox.feature.a11y.ToggleSetPolicy.isToggleLike(it) &&
                                    it.row?.contains(ctx, ignoreCase = true) == true
                            }
                        }
                        hits.singleOrNull()
                    } else if (step.actionType.equals("click", ignoreCase = true)) {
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
                    val toggleGoal = if (isSetToggle) {
                        step.argValue?.toBooleanStrictOrNull()
                    } else if (step.actionType.equals("click", ignoreCase = true) &&
                        ru.vox.feature.a11y.ToggleSetPolicy.isToggleLike(matched)
                    ) {
                        val time = ru.vox.feature.a11y.ToggleSetPolicy.timeOf(matched)
                        ru.vox.feature.a11y.AlarmGoalParser.parse(userQueryHint.orEmpty())
                            .firstOrNull { it.timeHhMm == time }?.desiredChecked
                    } else {
                        null
                    }
                    if (isSetToggle && toggleGoal == null) {
                        return fallback(
                            recipe,
                            completed,
                            "missing_toggle_state",
                            step.ordinal,
                            nowMs,
                        )
                    }
                    if (toggleGoal != null) {
                        val before = ru.vox.feature.a11y.ToggleSetPolicy.resolveChecked(matched)
                            ?: return fallback(
                                recipe,
                                completed,
                                "toggle_state_unknown",
                                step.ordinal,
                                nowMs,
                            )
                        if (before == toggleGoal) {
                            true
                        } else if (ru.vox.feature.a11y.ClickOcclusionPolicy.shouldRefuse(
                                matched,
                                liveNodes,
                            ) !=
                            null
                        ) {
                            return fallback(
                                recipe,
                                completed,
                                "toggle_occluded",
                                step.ordinal,
                                nowMs,
                            )
                        } else {
                            val clicked = device.performToggleClick(
                                matched.id,
                                ru.vox.feature.a11y.ClickTargetLabelPolicy.overlayAndSpeechLabel(
                                    matched,
                                    toggleGoal,
                                ),
                            )
                            if (clicked) device.awaitScreenReady()
                            val after = ru.vox.feature.a11y.ToggleSetPolicy.resolveChecked(
                                ru.vox.feature.a11y.ToggleSetPolicy.rematch(
                                    matched,
                                    device.currentNodes(),
                                ),
                            )
                            clicked && after == toggleGoal
                        }
                    } else {
                        when (step.actionType.lowercase()) {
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
                                val pkg = livePkg.ifBlank { stepPkg }.ifBlank { expectedPackage }
                                val gate = TelegramRecipientGate.beforeTypeOrSend(
                                    nodes = liveNodes,
                                    packageName = pkg,
                                    expectedChatQueries = expectedTelegramChatQueries,
                                    targetNode = matched,
                                    action = TelegramRecipientGate.Action.SET_TEXT,
                                )
                                if (!gate.allowed) {
                                    return fallback(
                                        recipe,
                                        completed,
                                        "telegram_recipient_unverified",
                                        step.ordinal,
                                        nowMs,
                                    )
                                }
                                device.performSetText(matched.id, text)
                            }
                            "click" -> {
                                val pkg = livePkg.ifBlank { stepPkg }.ifBlank { expectedPackage }
                                val sendGate = TelegramRecipientGate.beforeTypeOrSend(
                                    nodes = liveNodes,
                                    packageName = pkg,
                                    expectedChatQueries = expectedTelegramChatQueries,
                                    targetNode = matched,
                                    action = TelegramRecipientGate.Action.CLICK_SEND,
                                )
                                if (!sendGate.allowed) {
                                    return fallback(
                                        recipe,
                                        completed,
                                        "telegram_recipient_unverified",
                                        step.ordinal,
                                        nowMs,
                                    )
                                }
                                device.performClick(
                                    matched.id,
                                    matched.left,
                                    matched.top,
                                    matched.right,
                                    matched.bottom,
                                )
                            }
                            "scroll" -> device.performScroll(matched.id)
                            else -> false
                        }.also {
                            if (it) device.awaitScreenReady()
                        }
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
                return fallback(
                    recipe,
                    completed,
                    "step_failed:${step.actionType}",
                    step.ordinal,
                    nowMs,
                )
            }
            completed += step
        }

        store.recordSuccess(recipe.id, nowMs = nowMs) // suspend store API
        VoxDebugLog.i(LOG_TAG, "replay success id=${recipe.id}")
        return Outcome.Success(recipe, completed.toList())
    }

    private fun resolveTextArg(step: ActionRecipeStep, slotValues: Map<String, String>): String? {
        val slot = step.slotName?.trim().orEmpty()
        if (slot.isNotEmpty()) {
            return slotValues[slot]?.takeIf { it.isNotBlank() }
        }
        return step.argValue
    }

    private suspend fun fallback(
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
