package ru.vox.assistant.data.scenarios

import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull
import ru.vox.core.debug.VoxDebugLog

/**
 * Runs a custom scenario prompt through the normal agent pipeline after
 * opening the category's default app.
 */
class ScenarioAgentExecutor(
    private val device: ScenarioDevice,
    private val agent: Agent,
    private val hasSendDefault: () -> Boolean = { true },
    private val awaitTurnMs: Long = 150_000L,
    private val pollMs: Long = 250L,
) {
    data class AgentState(
        val busy: Boolean,
        val completedSeq: Long,
        val awaitingConfirmation: Boolean,
        val awaitingClarification: Boolean = false,
        val confirmationSummary: String?,
        val responseText: String,
        val failed: Boolean,
        val tools: List<String>,
    )

    interface Agent {
        fun state(): AgentState
        fun submit(text: String)
        fun end()
    }

    suspend fun execute(
        item: ScenarioQueueBuilder.QueueItem,
        ctx: ScenarioBatchSession.RunContext,
    ): ScenarioResult {
        val def = item.scenario.definition
        fun result(status: ScenarioRunStatus, code: String, steps: List<ScenarioStepResult> = emptyList()) =
            ScenarioResult(
                scenarioId = def.id,
                categoryId = item.categoryId,
                packageName = item.packageName,
                appLabel = item.appLabel,
                status = status,
                steps = steps,
                verifierDetail = code,
                error = code.takeIf { status != ScenarioRunStatus.PASSED },
            )

        if (agent.state().busy) return result(ScenarioRunStatus.FAILED, "agent_busy")
        var prompt = def.prompt
        if (needsChannelConfirmation(prompt, hasSendDefault())) {
            val question = if (ctx.localeIsRu) {
                "В сценарии не указан канал отправки. Выполнить его в ${item.appLabel}?"
            } else {
                "This scenario names no sending channel. Run it in ${item.appLabel}?"
            }
            if (!ctx.askUser(question)) return result(ScenarioRunStatus.SKIPPED, "confirmation_declined")
            prompt = if (ctx.localeIsRu) "$prompt (через ${item.appLabel})" else "$prompt (via ${item.appLabel})"
        }

        if (!openTarget(item.packageName)) {
            return result(
                ScenarioRunStatus.FAILED,
                "launch_failed",
                listOf(ScenarioStepResult("open", ScenarioRunStatus.FAILED, "launch_failed")),
            )
        }
        val outcome = try {
            runTurns(prompt, item, ctx)
        } finally {
            agent.end()
        }
        val (status, code) = ScenarioResultClassifier.classify(outcome)
        val toolSteps = outcome.toolsUsed.distinct().take(MAX_TOOL_STEPS).map {
            ScenarioStepResult("tool_${it.lowercase().filter { c -> c.isLetterOrDigit() || c == '_' }}", status)
        }
        return result(
            status,
            code,
            listOf(ScenarioStepResult("open", ScenarioRunStatus.PASSED)) + toolSteps +
                ScenarioStepResult("agent", status, code),
        )
    }

    private suspend fun openTarget(pkg: String): Boolean {
        if (!device.launch(pkg)) return false
        repeat(15) {
            device.settle(400L)
            if (device.read().packageName.equals(pkg, ignoreCase = true)) return true
        }
        VoxDebugLog.w(TAG, "foreground wait expired pkg=$pkg")
        return false
    }

    private suspend fun runTurns(
        prompt: String,
        item: ScenarioQueueBuilder.QueueItem,
        ctx: ScenarioBatchSession.RunContext,
    ): ScenarioResultClassifier.TurnOutcome {
        var next = prompt
        val tools = mutableListOf<String>()
        repeat(MAX_CONFIRMATIONS + 1) {
            val before = agent.state().completedSeq
            agent.submit(next)
            val st = awaitTurn(before, ctx)
                ?: return ScenarioResultClassifier.TurnOutcome(
                    cancelled = ctx.isStopRequested(),
                    error = "turn_timeout",
                )
            tools += st.tools
            if (st.awaitingClarification) {
                return ScenarioResultClassifier.TurnOutcome(
                    assistantText = st.responseText,
                    toolsUsed = tools.toList(),
                )
            }
            if (!st.awaitingConfirmation) {
                return ScenarioResultClassifier.TurnOutcome(
                    error = if (st.failed) "agent_failed" else null,
                    assistantText = st.responseText,
                    toolsUsed = tools.toList(),
                )
            }
            val summary = st.confirmationSummary?.takeIf { it.isNotBlank() } ?: st.responseText
            val resumePkg = device.read().packageName?.takeIf { it.isNotBlank() } ?: item.packageName
            if (!ctx.askUser(summary)) {
                return ScenarioResultClassifier.TurnOutcome(awaitingConfirmationAbandoned = true)
            }
            openTarget(resumePkg)
            next = if (ctx.localeIsRu) "подтверждаю" else "confirm"
        }
        return ScenarioResultClassifier.TurnOutcome(awaitingConfirmationAbandoned = true)
    }

    private suspend fun awaitTurn(before: Long, ctx: ScenarioBatchSession.RunContext): AgentState? =
        withTimeoutOrNull(awaitTurnMs) {
            var sawBusy = false
            var idlePolls = 0
            while (true) {
                if (ctx.isStopRequested()) return@withTimeoutOrNull null
                val st = agent.state()
                if (st.busy) {
                    sawBusy = true
                    idlePolls = 0
                } else if (st.completedSeq > before) {
                    return@withTimeoutOrNull st
                } else if (sawBusy || st.failed || ++idlePolls > START_POLLS) {
                    return@withTimeoutOrNull st.copy(failed = true)
                }
                delay(pollMs)
            }
            @Suppress("UNREACHABLE_CODE")
            null
        }

    companion object {
        private const val TAG = "ScenarioAgent"
        private const val MAX_CONFIRMATIONS = 3
        private const val MAX_TOOL_STEPS = 12
        private const val START_POLLS = 20

        private val SEND_WORDS = listOf("отправ", "напиши", "перешли", "send", "message", "write to", "text ")
        private val CHANNEL_WORDS = listOf(
            "телеграм", "telegram", "whatsapp", "ватсап", "вотсап", "смс", "sms", "почт", "email",
            "e-mail", "mail", "viber", "вайбер", "max", "макс", "vk", "вконтакте", "signal",
        )

        fun needsChannelConfirmation(prompt: String, hasSendDefault: Boolean): Boolean {
            if (hasSendDefault) return false
            val t = prompt.lowercase()
            return SEND_WORDS.any { t.contains(it) } && CHANNEL_WORDS.none { t.contains(it) }
        }
    }
}
