package ru.vox.core.agent

import java.time.ZonedDateTime
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.put
import ru.vox.core.debug.VoxDebugLog
import ru.vox.core.llm.ChatMessage
import ru.vox.core.llm.LlmProvider
import ru.vox.core.llm.LlmRequest
import ru.vox.core.llm.LlmResult
import ru.vox.core.llm.ToolCall
import ru.vox.core.llm.ToolFunctionCall

/**
 * ReAct agent loop: LLM → tool calls → tool results → LLM … → natural language answer.
 * Never surfaces raw tool JSON (e.g. read_screen) as the user-facing response.
 */
class AgentOrchestrator(
    private val llm: LlmProvider,
    private val registry: ToolRegistry = BuiltinTools.defaultRegistry(),
    private val confirmationGuard: ConfirmationGuard = ConfirmationGuard(),
    private val systemPromptBase: String = DEFAULT_SYSTEM_PROMPT,
    private val memoryFactsProvider: () -> List<String> = { emptyList() },
    private val defaultAppsProvider: (() -> List<DefaultAppPromptEntry>)? = null,
    private val accessibilityAvailableProvider: () -> Boolean = { false },
    private val clock: () -> ZonedDateTime = { CurrentTimeFormatter.now() },
    private val maxReactSteps: Int = DEFAULT_MAX_REACT_STEPS,
    private val agentLocaleProvider: () -> AgentLocale = { AgentLocale.RU },
    /** Live screen JSON after ui_action (for stall fingerprinting). */
    private val screenSnapshotProvider: () -> String? = { null },
    private val stepBudgetChunk: Int = StepBudgetPolicy.DEFAULT_CHUNK,
    /** When true, stall finalization may hint at analyze_screen_vision. */
    private val visionFallbackEnabledProvider: () -> Boolean = { false },
    /**
     * Optional compact App Explorer UI map (or outdated hint) for the current
     * foreground / target package. Return null to omit.
     */
    private val appUiMapPromptProvider: () -> String? = { null },
    /** Optional session context such as the alarm set by the previous task. */
    private val sessionContextPromptProvider: () -> String? = { null },
    /**
     * Resolves sensitive tool targets before confirmation is published
     * (e.g. Plan delete → exact id + displayed summary).
     */
    private val sensitiveCallPreparer: SensitiveCallPreparer = SensitiveCallPreparer { _, _, _ ->
        SensitiveCallPrep.Passthrough
    },
) {
    private val agentLocale: AgentLocale get() = agentLocaleProvider()
    private val progressTracker = TaskProgressTracker()
    private val stallDetector = StallDetector()
    private val failureLedger = TurnFailureLedger()
    private var pendingContinuation: StepBudgetContinuation? = null

    @Volatile
    private var pendingClarification: PendingClarification? = null
    private var clarificationSourceText: String? = null
    private var activeStepBudget: Int = maxReactSteps
    private var stepsConsumedInRun: Int = 0
    private var visionCallsThisTurn: Int = 0

    /** Exposed for tests / session diagnostics. */
    fun pendingStepContinuation(): StepBudgetContinuation? = pendingContinuation

    fun hasPendingConfirmation(): Boolean = confirmationGuard.pending != null

    fun hasPendingClarification(): Boolean = pendingClarification != null

    fun progressState(): TaskProgressTracker.State = progressTracker.current()

    /** Drops a pending confirmation or step-budget continuation. */
    fun clearPending() {
        confirmationGuard.clear()
        pendingContinuation = null
        pendingClarification = null
        clarificationSourceText = null
        failureLedger.clear()
    }

    data class TurnResult(
        val assistantText: String?,
        val toolOutputs: List<String> = emptyList(),
        val awaitingConfirmation: Boolean = false,
        val confirmationSummary: String? = null,
        /** True when the turn is waiting for missing user information (not yes/no). */
        val awaitingClarification: Boolean = false,
        val error: String? = null,
        val toolSummary: String? = null,
        val toolsUsed: List<String> = emptyList(),
        /**
         * Successful cellular [BuiltinTools.CALL_CONTACT] — dialer owns the call.
         * Session must skip post-turn TTS, complete the plan, hide ActionOverlay,
         * and dismiss OverlayActivity. No further LLM steps in this turn.
         */
        val voiceCallHandoff: Boolean = false,
        /** False when stalled, cancelled, or step-budget exhausted — never ActionMemory ok=1. */
        val recordActionMemory: Boolean = true,
        val stepBudgetExhausted: Boolean = false,
        val stalled: Boolean = false,
        val pendingContinuation: StepBudgetContinuation? = null,
        /**
         * Authoritative turn result for Plan, overlay, TTS completion and recipes.
         * Required — never default to [AgentTurnOutcome.Completed].
         */
        val outcome: AgentTurnOutcome,
    )

    suspend fun handleUserText(
        userText: String,
        screenJson: String? = null,
        history: MutableList<ChatMessage> = mutableListOf(),
    ): TurnResult {
        // If a sensitive tool is pending, treat utterance as confirmation/cancel.
        confirmationGuard.pending?.let { pending ->
            return when (confirmationGuard.resolveAndConsume(pending, userText)) {
                ConfirmationGuard.Decision.ALLOW -> {
                    val tool = registry.get(pending.toolName)
                        ?: return TurnResult(
                            assistantText = null,
                            error = AgentUserCopy.unknownTool(agentLocale),
                            recordActionMemory = false,
                            outcome = AgentTurnOutcome.Failed,
                        )
                    val result = tool.execute(
                        pending.arguments,
                        ToolContext(screenJson = screenJson),
                    )
                    failureLedger.record(pending.toolName, result, pending.arguments)
                    val confirmed = confirmedToolTurnResult(pending.toolName, result)
                    if (confirmed.awaitingClarification &&
                        result is ToolResult.NeedsClarification
                    ) {
                        rememberClarification(
                            userText = pending.arguments,
                            question = result.question,
                            toolName = pending.toolName,
                            toolArguments = pending.arguments,
                            toolCallId = null,
                            choiceIds = result.choiceIds,
                        )
                    }
                    confirmed
                }
                ConfirmationGuard.Decision.DENY -> TurnResult(
                    assistantText = AgentUserCopy.cancelled(agentLocale),
                    recordActionMemory = false,
                    outcome = AgentTurnOutcome.Rejected,
                )
                ConfirmationGuard.Decision.AWAIT_CONFIRMATION -> TurnResult(
                    assistantText = AgentUserCopy.confirmationPrompt(agentLocale, pending.summary),
                    awaitingConfirmation = true,
                    confirmationSummary = pending.summary,
                    recordActionMemory = false,
                    outcome = AgentTurnOutcome.NeedsInput,
                )
            }
        }

        val heldClarification = pendingClarification
        var answeringClarification = heldClarification != null
        var clarificationToInject: PendingClarification? = null
        pendingClarification = null
        clarificationSourceText = heldClarification?.originalUserText ?: userText

        if (heldClarification != null) {
            if (ClarificationChoiceMatcher.isWholePhraseCancel(userText)) {
                clarificationSourceText = null
                return TurnResult(
                    assistantText = AgentUserCopy.cancelled(agentLocale),
                    recordActionMemory = false,
                    outcome = AgentTurnOutcome.Rejected,
                )
            }
            val shown = heldClarification.shownCount.coerceAtMost(heldClarification.choices.size)
            val byIndex = ClarificationChoiceMatcher.parseIndex(userText, shown)
            if (byIndex != null && heldClarification.toolName != null) {
                return applyChosenClarification(
                    pending = heldClarification,
                    chosenId = heldClarification.choices[byIndex - 1].id,
                    choiceUtterance = userText,
                    screenJson = screenJson,
                    history = history,
                )
            }
            when (
                val offered = ClarificationChoiceMatcher.matchOffered(
                    userText,
                    heldClarification.choices,
                )
            ) {
                is ClarificationOfferMatch.Unique -> {
                    if (heldClarification.toolName != null) {
                        return applyChosenClarification(
                            pending = heldClarification,
                            chosenId = offered.id,
                            choiceUtterance = userText,
                            screenJson = screenJson,
                            history = history,
                        )
                    }
                }
                ClarificationOfferMatch.Ambiguous -> return repeatChoice(heldClarification)
                ClarificationOfferMatch.None -> Unit
            }
            val hasPlanChoices = heldClarification.choices.isNotEmpty()
            if (hasPlanChoices &&
                ClarificationChoiceMatcher.looksUnrelatedNewRequest(userText)
            ) {
                answeringClarification = false
                clarificationSourceText = userText
            } else {
                answeringClarification = true
                clarificationSourceText = heldClarification.originalUserText
                if (hasPlanChoices) {
                    return resolvePlanReply(heldClarification, userText, screenJson, history)
                }
                clarificationToInject = heldClarification
            }
        }

        pendingContinuation?.let { cont ->
            when {
                StepBudgetPolicy.isContinueAffirmation(userText) -> {
                    val newBudget = cont.exhaustedBudget + stepBudgetChunk
                    VoxDebugLog.i(
                        TAG,
                        "step-budget continue: ${cont.exhaustedBudget} → $newBudget",
                    )
                    pendingContinuation = null
                    sanitizeHistoryMetaTags(history)
                    ensureSystemPrompt(history)
                    history.add(ChatMessage(role = "user", content = userText))
                    history.add(
                        ChatMessage(
                            role = "system",
                            content = AgentUserCopy.continuationResumeHint(
                                agentLocale,
                                cont.originalInstruction,
                                cont.progressSummary,
                                newBudget,
                            ),
                        ),
                    )
                    return runReactLoop(
                        userText = cont.originalInstruction,
                        screenJson = screenJson,
                        history = history,
                        stepBudget = newBudget,
                        stepsAlreadyUsed = cont.stepsUsed,
                        clearProgress = false,
                    )
                }
                StepBudgetPolicy.isDecline(userText) -> {
                    pendingContinuation = null
                    progressTracker.clear()
                    stallDetector.reset()
                    sanitizeHistoryMetaTags(history)
                    ensureSystemPrompt(history)
                    history.add(ChatMessage(role = "user", content = userText))
                    val reply = AgentUserCopy.continuationDeclined(agentLocale)
                    history.add(ChatMessage(role = "assistant", content = reply))
                    return TurnResult(
                        assistantText = reply,
                        recordActionMemory = false,
                        outcome = AgentTurnOutcome.Rejected,
                    )
                }
                else -> {
                    // Unrelated new request — drop continuation and handle normally.
                    pendingContinuation = null
                    progressTracker.clear()
                    stallDetector.reset()
                    failureLedger.clear()
                }
            }
        }

        if (!answeringClarification) {
            failureLedger.clear()
        }

        sanitizeHistoryMetaTags(history)
        ensureSystemPrompt(history)
        clarificationToInject?.let { injectClarificationContext(history, it) }
        history.add(ChatMessage(role = "user", content = userText))
        VoxDebugLog.i(TAG, "handleUserText len=${userText.length} llm=${llm.id}")

        // Pure time/date questions: answer locally — never wait on cloud/MediaPipe.
        if (CallActionHeuristics.looksLikeTimeRequest(userText)) {
            return answerTimeLocally(history, screenJson)
        }

        return runReactLoop(userText, screenJson, history)
    }

    private suspend fun answerTimeLocally(
        history: MutableList<ChatMessage>,
        screenJson: String?,
    ): TurnResult {
        val tool = registry.get(BuiltinTools.GET_CURRENT_TIME)
        val result = try {
            tool?.execute("{}", ToolContext(screenJson = screenJson))
        } catch (t: CancellationException) {
            throw t
        } catch (t: Throwable) {
            VoxDebugLog.w(TAG, "get_current_time failed: ${t.message}")
            null
        }
        val text = when (result) {
            is ToolResult.Ok -> result.output
            is ToolResult.Err -> result.message
            is ToolResult.GoalAchieved -> result.summary
            else -> CurrentTimeFormatter.formatForTool(clock())
        }
        history.add(ChatMessage(role = "assistant", content = text))
        VoxDebugLog.i(TAG, "time fast-path local answer len=${text.length}")
        // Successful local answer: Plan/ActionStep must COMPLETE. ActionMemory still
        // skips recipe persistence when there are no UI steps (success=true path).
        val failed = result?.outcome == vox.domain.ToolOutcome.ERROR
        return TurnResult(
            assistantText = text,
            toolOutputs = listOf(text),
            toolsUsed = listOf(BuiltinTools.GET_CURRENT_TIME),
            recordActionMemory = false,
            error = if (failed) text else null,
            outcome = if (failed) AgentTurnOutcome.Failed else AgentTurnOutcome.Completed,
        )
    }

    /** Drop legacy / hallucinated meta tags from any role content before LLM sees them. */
    private fun sanitizeHistoryMetaTags(history: MutableList<ChatMessage>) {
        for (i in history.indices) {
            val msg = history[i]
            val content = msg.content ?: continue
            if (!AssistantMetaTags.containsMetaTags(content)) continue
            history[i] = msg.copy(content = AssistantMetaTags.strip(content))
        }
    }

    private suspend fun runReactLoop(
        userText: String,
        screenJson: String?,
        history: MutableList<ChatMessage>,
        stepBudget: Int = maxReactSteps,
        stepsAlreadyUsed: Int = 0,
        clearProgress: Boolean = true,
    ): TurnResult {
        val allOutputs = mutableListOf<String>()
        val toolsUsed = mutableListOf<String>()
        var steps = stepsAlreadyUsed
        activeStepBudget = stepBudget
        stepsConsumedInRun = steps
        visionCallsThisTurn = 0
        stallDetector.reset()
        if (clearProgress) {
            progressTracker.clear()
        }
        var actionHallucinationRetried = false
        var incompleteActionRetried = false
        var screenAccessDenialRetried = false

        while (steps < stepBudget) {
            steps += 1
            stepsConsumedInRun = steps
            refreshSystemPrompt(history)

            val llmResult = try {
                llm.complete(
                    LlmRequest(
                        messages = history.toList(),
                        tools = BuiltinTools.toLlmDefinitions(registry),
                    ),
                )
            } catch (e: CancellationException) {
                throw e
            }

            when (llmResult) {
                is LlmResult.Failure -> {
                    VoxDebugLog.e(TAG, "llm failure: ${llmResult.message}")
                    return TurnResult(
                        assistantText = null,
                        toolOutputs = allOutputs,
                        error = llmResult.message,
                        toolSummary = summarizeTools(allOutputs, toolsUsed.toList()),
                        toolsUsed = toolsUsed.toList(),
                        recordActionMemory = false,
                        outcome = AgentTurnOutcome.Failed,
                    )
                }
                is LlmResult.Success -> {
                    val message = llmResult.response.message
                    val sanitizedMessage = message.copy(
                        content = message.content?.let { AssistantMetaTags.strip(it) },
                    )
                    history.add(sanitizedMessage)
                    val toolCalls = sanitizedMessage.toolCalls.orEmpty()
                    if (toolCalls.isEmpty()) {
                        val hadMetaTags = message.content
                            ?.let { AssistantMetaTags.containsMetaTags(it) } == true
                        val llmContent = sanitizedMessage.content?.takeIf { it.isNotBlank() }
                        val rawText = when {
                            llmContent == null -> fallbackFromTools(allOutputs)
                            looksLikeRawJsonDump(llmContent) ||
                                PseudoToolNarration.containsToolResultJson(llmContent) ->
                                PseudoToolNarration.humanizeToolOutput(llmContent, agentLocale)
                                    .ifBlank { fallbackFromTools(allOutputs) }
                            else -> llmContent
                        }
                        val text =
                            rawText?.let { AssistantMetaTags.strip(it) }?.takeIf { it.isNotBlank() }
                                ?: rawText
                        // Never accept fake [tools_used:…] or action narration without tools.
                        if (
                            !actionHallucinationRetried &&
                            allOutputs.isEmpty() &&
                            (text != null || hadMetaTags)
                        ) {
                            val probe = text
                                ?: message.content.orEmpty()
                            val reminder = when {
                                CallActionHeuristics.looksLikeTelegramCallRequest(userText) &&
                                    toolsUsed.none { it == BuiltinTools.CALL_TELEGRAM } ->
                                    CallActionHeuristics.TELEGRAM_CALL_TOOL_REMINDER
                                CallActionHeuristics.looksLikeWeatherRequest(userText) &&
                                    toolsUsed.none { it == BuiltinTools.GET_WEATHER } ->
                                    CallActionHeuristics.WEATHER_TOOL_REMINDER
                                CallActionHeuristics.looksLikeTimeRequest(userText) &&
                                    toolsUsed.none { it == BuiltinTools.GET_CURRENT_TIME } ->
                                    CallActionHeuristics.TIME_TOOL_REMINDER
                                else ->
                                    CallActionHeuristics.deviceActionToolReminder(userText, probe)
                                        ?: hadMetaTags.takeIf { it }?.let {
                                            CallActionHeuristics.FAKE_TOOLS_USED_REMINDER +
                                                " " +
                                                CallActionHeuristics.GENERIC_ACTION_TOOL_REMINDER
                                        }
                                        ?: PseudoToolNarration.looksLikePseudoExecution(probe)
                                            .takeIf { it }
                                            ?.let { CallActionHeuristics.PSEUDO_TOOL_CALL_REMINDER }
                            }
                            if (reminder != null) {
                                actionHallucinationRetried = true
                                VoxDebugLog.w(
                                    TAG,
                                    "device-action hallucination detected (tools=[]); retrying",
                                )
                                history.removeAt(history.lastIndex)
                                history.add(ChatMessage(role = "system", content = reminder))
                                continue
                            }
                        }
                        // After a corrective retry, refuse to speak/accept raw pseudo commands.
                        if (
                            actionHallucinationRetried &&
                            allOutputs.isEmpty() &&
                            text != null &&
                            (
                                PseudoToolNarration.looksLikePseudoExecution(text) ||
                                    (
                                        CallActionHeuristics.looksLikeDeviceActionRequest(
                                            userText,
                                        ) &&
                                            CallActionHeuristics.claimsDeviceAction(text)
                                        )
                                )
                        ) {
                            VoxDebugLog.w(
                                TAG,
                                "pseudo tool narration after retry (tools=[]); failing closed",
                            )
                            history.removeAt(history.lastIndex)
                            return TurnResult(
                                assistantText = null,
                                toolOutputs = allOutputs,
                                error = AgentUserCopy.noToolCalled(agentLocale),
                                toolSummary = summarizeTools(allOutputs, toolsUsed.toList()),
                                toolsUsed = toolsUsed.toList(),
                                recordActionMemory = false,
                                outcome = AgentTurnOutcome.Failed,
                            )
                        }
                        // False «нет доступа к экрану» while Accessibility is on — one nudge.
                        if (
                            !screenAccessDenialRetried &&
                            allOutputs.isEmpty() &&
                            toolsUsed.isEmpty() &&
                            accessibilityAvailableProvider() &&
                            text != null &&
                            CallActionHeuristics.claimsMissingScreenAccess(text)
                        ) {
                            screenAccessDenialRetried = true
                            VoxDebugLog.w(
                                TAG,
                                "false screen-access denial (tools=[]); retrying once",
                            )
                            history.removeAt(history.lastIndex)
                            history.add(
                                ChatMessage(
                                    role = "system",
                                    content = CallActionHeuristics.SCREEN_ACCESS_TOOL_REMINDER,
                                ),
                            )
                            continue
                        }
                        if (
                            !incompleteActionRetried &&
                            text != null &&
                            allOutputs.any { CallActionHeuristics.toolOutputNeedsFollowup(it) } &&
                            CallActionHeuristics.claimsPrematureCompletion(text)
                        ) {
                            incompleteActionRetried = true
                            VoxDebugLog.w(
                                TAG,
                                "premature Готово/Отправлено after incomplete tool; retrying",
                            )
                            history.removeAt(history.lastIndex)
                            history.add(
                                ChatMessage(
                                    role = "system",
                                    content = CallActionHeuristics.INCOMPLETE_ACTION_REMINDER,
                                ),
                            )
                            continue
                        }
                        progressTracker.clear()
                        pendingContinuation = null
                        val stripped = text?.let { AssistantMetaTags.strip(it) }
                        if (
                            stripped != null &&
                            toolsUsed.isEmpty() &&
                            allOutputs.isEmpty() &&
                            CallActionHeuristics.looksLikeMissingSlotClarification(
                                userText,
                                stripped,
                            )
                        ) {
                            rememberClarification(
                                userText = clarificationSourceText ?: userText,
                                question = stripped,
                                toolName = null,
                                toolArguments = null,
                                toolCallId = null,
                                choiceIds = emptyList(),
                            )
                            return TurnResult(
                                assistantText = stripped,
                                toolOutputs = allOutputs,
                                toolSummary = summarizeTools(allOutputs, toolsUsed.toList()),
                                toolsUsed = toolsUsed.toList(),
                                awaitingClarification = true,
                                recordActionMemory = false,
                                outcome = AgentTurnOutcome.NeedsInput,
                            )
                        }
                        val finalOutcome = if (failureLedger.hasUnresolved()) {
                            AgentTurnOutcome.Failed
                        } else {
                            AgentTurnOutcome.Completed
                        }
                        return TurnResult(
                            assistantText = stripped,
                            toolOutputs = allOutputs,
                            toolSummary = summarizeTools(allOutputs, toolsUsed.toList()),
                            toolsUsed = toolsUsed.toList(),
                            recordActionMemory = finalOutcome.allowsRecipePersist,
                            outcome = finalOutcome,
                        )
                    }

                    val names = toolCalls.map { it.function.name }
                    VoxDebugLog.i(TAG, "react step=$steps toolCalls=$names")
                    val step = executeToolCalls(toolCalls, screenJson, history, userText)
                    allOutputs += step.toolOutputs
                    toolsUsed += step.toolsUsed
                    if (step.stalled) {
                        return step.copy(
                            toolOutputs = allOutputs,
                            toolSummary = summarizeTools(allOutputs, toolsUsed.toList()),
                            toolsUsed = toolsUsed.toList(),
                            recordActionMemory = false,
                            stalled = true,
                            outcome = AgentTurnOutcome.Stalled,
                        )
                    }
                    if (step.awaitingConfirmation || step.awaitingClarification) {
                        return step.copy(
                            toolOutputs = allOutputs,
                            toolSummary = summarizeTools(allOutputs, toolsUsed.toList()),
                            toolsUsed = toolsUsed.toList(),
                            recordActionMemory = false,
                            awaitingClarification = step.awaitingClarification,
                            outcome = AgentTurnOutcome.NeedsInput,
                        )
                    }
                    if (step.voiceCallHandoff) {
                        VoxDebugLog.i(TAG, "voice-call handoff — ending ReAct without further LLM")
                        progressTracker.clear()
                        return step.copy(
                            assistantText = step.assistantText
                                ?: fallbackFromTools(allOutputs),
                            toolOutputs = allOutputs,
                            toolSummary = summarizeTools(allOutputs, toolsUsed.toList()),
                            toolsUsed = toolsUsed.toList(),
                            voiceCallHandoff = true,
                            outcome = AgentTurnOutcome.Completed,
                        )
                    }
                    // Continue loop so the LLM can turn tool results into a natural answer.
                    // Do NOT return raw tool JSON to the user here.
                    // Failures stay in [failureLedger] until the same action succeeds.
                }
            }
        }

        VoxDebugLog.w(TAG, "react max steps reached ($stepBudget)")
        val cont = StepBudgetContinuation(
            originalInstruction = userText,
            progressSummary = progressTracker.summaryForContinuation(),
            stepsUsed = steps,
            exhaustedBudget = stepBudget,
        )
        pendingContinuation = cont
        val ask = StepBudgetPolicy.askToContinue(agentLocale, stepBudget, stepBudgetChunk)
        return TurnResult(
            assistantText = ask,
            toolOutputs = allOutputs,
            toolSummary = summarizeTools(allOutputs, toolsUsed.toList()),
            toolsUsed = toolsUsed.toList(),
            recordActionMemory = false,
            stepBudgetExhausted = true,
            pendingContinuation = cont,
            outcome = AgentTurnOutcome.Exhausted,
        )
    }

    private fun channelClarification(tool: String, text: String): SensitiveCallPrep {
        if (tool != BuiltinTools.SEND_TELEGRAM_MESSAGE && tool != SystemApiTools.SEND_SMS) {
            return SensitiveCallPrep.Passthrough
        }
        // Hosts without app preferences supply already routed calls.
        val entries = defaultAppsProvider?.invoke() ?: return SensitiveCallPrep.Passthrough
        val normalized = text.lowercase()
        val telegram = Regex("""\b(telegram|телеграм[а-я]*|тг)\b""").containsMatchIn(normalized)
        val sms = Regex("""\b(sms|смс)\b""").containsMatchIn(normalized)
        val sendingSms = tool == SystemApiTools.SEND_SMS
        val explicit = if (sendingSms) sms else telegram
        // A model-selected channel cannot override a different explicit choice or default.
        val configured = !sms &&
            !telegram &&
            entries.any {
                if (sendingSms) {
                    it.categoryId == "sms" && it.packageName.isNotBlank()
                } else {
                    it.categoryId == "messenger" &&
                        (
                            it.packageName.contains("telegram", true) ||
                                it.appLabel.equals("Telegram", true)
                            )
                }
            }
        if (!DefaultAppsPromptFormatter.shouldAskChannelOrApp(explicit, configured)) {
            return SensitiveCallPrep.Passthrough
        }
        return SensitiveCallPrep.Clarify(
            if (agentLocale == AgentLocale.RU) {
                "Через какой канал отправить сообщение?"
            } else {
                "Which channel should I use to send the message?"
            },
        )
    }

    private suspend fun executeToolCalls(
        toolCalls: List<ToolCall>,
        screenJson: String?,
        history: MutableList<ChatMessage>,
        userText: String? = null,
    ): TurnResult {
        val outputs = mutableListOf<String>()
        val used = mutableListOf<String>()

        for ((index, call) in toolCalls.withIndex()) {
            val tool = registry.get(call.function.name)
            if (tool == null) {
                val msg = "Unknown tool: ${call.function.name}"
                outputs += msg
                failureLedger.recordUnknownTool(call.function.name)
                history.add(
                    ChatMessage(
                        role = "tool",
                        toolCallId = call.id,
                        name = call.function.name,
                        content = msg,
                    ),
                )
                continue
            }

            val defaultSummary =
                ToolCallFormatter.describeForUser(tool.name, call.function.arguments)
            var effectiveArgs = call.function.arguments
            var summary = defaultSummary
            val prep = when {
                confirmationGuard.requiresConfirmation(tool, effectiveArgs) ->
                    sensitiveCallPreparer.prepare(tool.name, effectiveArgs, summary)
                else -> channelClarification(tool.name, userText.orEmpty())
            }
            when (prep) {
                SensitiveCallPrep.Passthrough -> Unit
                is SensitiveCallPrep.Ready -> {
                    effectiveArgs = prep.arguments
                    summary = prep.summary
                }
                is SensitiveCallPrep.Clarify -> {
                    val logged = clarificationLog(
                        ToolResult.NeedsClarification(
                            prep.question,
                            prep.agentHint,
                            prep.choiceIds,
                            prep.choiceTitles,
                            prep.choiceDetails,
                            prep.choiceStatuses,
                        ),
                        tool.name,
                    )
                    outputs += logged
                    used += tool.name
                    history.add(
                        ChatMessage(
                            role = "tool",
                            toolCallId = call.id,
                            name = tool.name,
                            content = logged,
                        ),
                    )
                    skipRemainingToolCalls(toolCalls, index, history, "clarification")
                    rememberClarification(
                        userText = clarificationSourceText ?: userText.orEmpty(),
                        question = prep.question,
                        toolName = tool.name,
                        toolArguments = call.function.arguments,
                        toolCallId = call.id,
                        choiceIds = prep.choiceIds,
                        choiceTitles = prep.choiceTitles,
                        choiceDetails = prep.choiceDetails,
                        choiceStatuses = prep.choiceStatuses,
                    )
                    return TurnResult(
                        assistantText = prep.question,
                        toolOutputs = outputs,
                        toolsUsed = used.toList(),
                        awaitingClarification = true,
                        recordActionMemory = false,
                        outcome = AgentTurnOutcome.NeedsInput,
                    )
                }
                is SensitiveCallPrep.Fail -> {
                    val logged = "error: ${prep.message}"
                    outputs += logged
                    used += tool.name
                    failureLedger.record(
                        tool.name,
                        ToolResult.Err(prep.message),
                        call.function.arguments,
                    )
                    history.add(
                        ChatMessage(
                            role = "tool",
                            toolCallId = call.id,
                            name = tool.name,
                            content = logged,
                        ),
                    )
                    skipRemainingToolCalls(toolCalls, index, history, "failed")
                    return TurnResult(
                        assistantText = AgentUserCopy.errorWith(agentLocale, prep.message),
                        toolOutputs = outputs,
                        toolsUsed = used.toList(),
                        error = prep.message,
                        recordActionMemory = false,
                        outcome = AgentTurnOutcome.Failed,
                    )
                }
            }
            when (confirmationGuard.beforeExecute(tool, effectiveArgs, summary)) {
                ConfirmationGuard.Decision.AWAIT_CONFIRMATION -> {
                    skipRemainingToolCalls(toolCalls, index, history, "confirmation")
                    return TurnResult(
                        assistantText = AgentUserCopy.confirmationPrompt(agentLocale, summary),
                        toolOutputs = outputs,
                        awaitingConfirmation = true,
                        confirmationSummary = summary,
                        toolsUsed = used.toList(),
                        recordActionMemory = false,
                        outcome = AgentTurnOutcome.NeedsInput,
                    )
                }
                ConfirmationGuard.Decision.DENY -> {
                    val denied = "Denied: $summary"
                    outputs += denied
                    used += tool.name
                    failureLedger.recordDenied(tool.name, effectiveArgs)
                    history.add(
                        ChatMessage(
                            role = "tool",
                            toolCallId = call.id,
                            name = tool.name,
                            content = denied,
                        ),
                    )
                }
                ConfirmationGuard.Decision.ALLOW -> {
                    val result = try {
                        if (tool.name == BuiltinTools.UPDATE_PROGRESS) {
                            applyUpdateProgress(effectiveArgs)
                        } else {
                            val latestRead = latestReadScreenFromHistory(history) ?: screenJson
                            val extras = buildMap {
                                put("vision_calls_this_turn", visionCallsThisTurn.toString())
                                put(
                                    "vision_enabled",
                                    visionFallbackEnabledProvider().toString(),
                                )
                                latestRead?.let { put("latest_read_screen", it) }
                                userText?.takeIf { it.isNotBlank() }?.let { put("user_text", it) }
                                put(
                                    "stall_recovery_hint",
                                    (
                                        used.contains(BuiltinTools.UI_ACTION) &&
                                            VisionFallbackGate.isSparseScreen(latestRead)
                                        )
                                        .toString(),
                                )
                            }
                            tool.execute(
                                effectiveArgs,
                                ToolContext(screenJson = screenJson, extras = extras),
                            )
                        }
                    } catch (e: CancellationException) {
                        throw e
                    }
                    if (tool.name == BuiltinTools.ANALYZE_SCREEN_VISION) {
                        visionCallsThisTurn += 1
                    }
                    val logged = sanitizeVisionToolLog(
                        tool.name,
                        if (result is ToolResult.NeedsClarification) {
                            clarificationLog(result, tool.name)
                        } else {
                            result.toLog()
                        },
                    )
                    VoxDebugLog.i(TAG, toolLogLine(tool.name, result, logged))
                    outputs += logged
                    used += tool.name
                    val screenForIdentity =
                        latestReadScreenFromHistory(history) ?: screenJson
                    failureLedger.record(
                        tool.name,
                        result,
                        call.function.arguments,
                        screenJson = screenForIdentity,
                    )
                    if (result is ToolResult.NeedsClarification) {
                        history.add(
                            ChatMessage(
                                role = "tool",
                                toolCallId = call.id,
                                name = tool.name,
                                content = logged,
                            ),
                        )
                        skipRemainingToolCalls(toolCalls, index, history, "clarification")
                        rememberClarification(
                            userText = clarificationSourceText ?: userText.orEmpty(),
                            question = result.question,
                            toolName = tool.name,
                            toolArguments = call.function.arguments,
                            toolCallId = call.id,
                            choiceIds = result.choiceIds,
                            choiceTitles = result.choiceTitles,
                            choiceDetails = result.choiceDetails,
                            choiceStatuses = result.choiceStatuses,
                        )
                        return TurnResult(
                            assistantText = result.question,
                            toolOutputs = outputs,
                            toolsUsed = used.toList(),
                            awaitingClarification = true,
                            recordActionMemory = false,
                            outcome = AgentTurnOutcome.NeedsInput,
                        )
                    }
                    history.add(
                        ChatMessage(
                            role = "tool",
                            toolCallId = call.id,
                            name = tool.name,
                            content = logged,
                        ),
                    )
                    if (tool.name in SCREEN_HISTORY_TOOLS) {
                        ScreenHistoryCompactor.compactStaleScreens(history)
                    }
                    val stall = observeStall(tool.name, call.function.arguments, result, logged)
                    if (stall != null) {
                        VoxDebugLog.w(TAG, "stall detected: ${stall.reason} on ${stall.stuckOn}")
                        val finalText = StallFinalizer.format(
                            locale = agentLocale,
                            stall = stall,
                            goal = progressTracker.current().goal,
                            completionCriteria = progressTracker.current().completionCriteria,
                            visionEnabled = visionFallbackEnabledProvider(),
                            visionUsedThisTurn = visionCallsThisTurn > 0 ||
                                used.contains(BuiltinTools.ANALYZE_SCREEN_VISION),
                        )
                        history.add(ChatMessage(role = "assistant", content = finalText))
                        return TurnResult(
                            assistantText = finalText,
                            toolOutputs = outputs,
                            toolsUsed = used.toList(),
                            recordActionMemory = false,
                            stalled = true,
                            outcome = AgentTurnOutcome.Stalled,
                        )
                    }
                    if (CallContactHandoffPolicy.isTerminalSuccess(tool.name, result)) {
                        val confirmation = CallContactHandoffPolicy.confirmationText(result)
                            ?: logged
                        history.add(
                            ChatMessage(role = "assistant", content = confirmation),
                        )
                        return TurnResult(
                            assistantText = confirmation,
                            toolOutputs = outputs,
                            toolsUsed = used.toList(),
                            voiceCallHandoff = !failureLedger.hasUnresolved(),
                            outcome = if (failureLedger.hasUnresolved()) {
                                AgentTurnOutcome.Failed
                            } else {
                                AgentTurnOutcome.Completed
                            },
                        )
                    }
                }
            }
        }

        // Intermediate tool batch — outcome is finalized by runReactLoop.
        return TurnResult(
            assistantText = null,
            toolOutputs = outputs,
            toolsUsed = used.toList(),
            outcome = AgentTurnOutcome.NeedsInput,
        )
    }

    private fun confirmedToolTurnResult(toolName: String, result: ToolResult): TurnResult {
        val logged = result.toLog()
        val text = formatConfirmedToolResult(result)
        return when (result) {
            is ToolResult.Ok -> {
                val incomplete = CallActionHeuristics.toolOutputNeedsFollowup(result.output)
                val handoff = CallContactHandoffPolicy.isTerminalSuccess(toolName, result)
                val unresolved = incomplete || failureLedger.hasUnresolved()
                TurnResult(
                    assistantText = text,
                    toolOutputs = listOf(logged),
                    toolSummary = planSafeSummary(toolName, result, logged),
                    toolsUsed = listOf(toolName),
                    voiceCallHandoff = handoff && !unresolved,
                    recordActionMemory = !unresolved,
                    outcome = if (unresolved) {
                        AgentTurnOutcome.Failed
                    } else {
                        AgentTurnOutcome.Completed
                    },
                )
            }
            is ToolResult.GoalAchieved -> {
                val unresolved = failureLedger.hasUnresolved()
                TurnResult(
                    assistantText = text,
                    toolOutputs = listOf(logged),
                    toolSummary = planSafeSummary(toolName, result, logged),
                    toolsUsed = listOf(toolName),
                    recordActionMemory = !unresolved,
                    outcome = if (unresolved) {
                        AgentTurnOutcome.Failed
                    } else {
                        AgentTurnOutcome.Completed
                    },
                )
            }
            is ToolResult.Err -> TurnResult(
                assistantText = text,
                toolOutputs = listOf(logged),
                toolSummary = planSafeSummary(toolName, result, logged),
                toolsUsed = listOf(toolName),
                error = result.message,
                recordActionMemory = false,
                outcome = AgentTurnOutcome.Failed,
            )
            is ToolResult.NeedsConfirmation -> TurnResult(
                assistantText = text,
                toolOutputs = listOf(logged),
                toolSummary = planSafeSummary(toolName, result, logged),
                toolsUsed = listOf(toolName),
                awaitingConfirmation = true,
                confirmationSummary = result.summary,
                recordActionMemory = false,
                outcome = AgentTurnOutcome.NeedsInput,
            )
            is ToolResult.NeedsClarification -> TurnResult(
                assistantText = result.question,
                toolOutputs = listOf(logged),
                toolSummary = planSafeSummary(toolName, result, logged),
                toolsUsed = listOf(toolName),
                awaitingClarification = true,
                recordActionMemory = false,
                outcome = AgentTurnOutcome.NeedsInput,
            )
        }
    }

    private fun applyUpdateProgress(argsJson: String): ToolResult {
        val goal = Args.string(argsJson, "goal")
        val criteria = Args.string(argsJson, "completion_criteria")
            ?: Args.string(argsJson, "criteria")
        val done = Args.string(argsJson, "done_step")
            ?: Args.string(argsJson, "done")
        val remaining = Args.string(argsJson, "remaining")
            ?: Args.string(argsJson, "remaining_hint")
        val current = Args.string(argsJson, "current_step")
            ?: Args.string(argsJson, "current")
        val state = progressTracker.update(
            goal = goal,
            completionCriteria = criteria,
            doneStep = done,
            remainingHint = remaining,
            currentStep = current,
        )
        return ToolResult.Ok(
            "progress ok; goal=${state.goal.ifBlank { "-" }}; " +
                "criteria=${state.completionCriteria.ifBlank { "-" }}; " +
                "done=${state.doneSteps.size}",
        )
    }

    private fun observeStall(
        toolName: String,
        argsJson: String,
        result: ToolResult,
        logged: String,
    ): StallDetector.Stall? {
        val isError = result is ToolResult.Err || logged.startsWith("error:")
        val fingerprint = when (toolName) {
            BuiltinTools.READ_SCREEN -> StallDetector.fingerprint(logged)
            BuiltinTools.UI_ACTION,
            BuiltinTools.WAIT_FOR,
            BuiltinTools.OPEN_APP,
            BuiltinTools.OPEN_URL,
            -> {
                // Prefer embedded settled screen from the tool payload, then live snapshot.
                val embedded = ScreenHistoryCompactor.extractScreenPayload(logged, toolName)
                StallDetector.fingerprint(
                    embedded
                        ?: screenSnapshotProvider()
                        ?: screenJsonFallback(logged),
                )
            }
            else -> StallDetector.fingerprint(screenSnapshotProvider())
        }
        return stallDetector.observe(
            StallDetector.Observation(
                toolName = toolName,
                argumentsNormalized = StallDetector.normalizeArgs(argsJson),
                screenFingerprint = fingerprint,
                isError = isError,
            ),
        )
    }

    private fun screenJsonFallback(logged: String): String? =
        logged.takeIf { it.trimStart().startsWith("[") || it.trimStart().startsWith("{") }

    private fun latestReadScreenFromHistory(history: List<ChatMessage>): String? {
        for (i in history.indices.reversed()) {
            val msg = history[i]
            if (msg.role != "tool") continue
            val name = msg.name ?: continue
            if (name !in SCREEN_HISTORY_TOOLS) continue
            val content = msg.content ?: continue
            if (ScreenHistoryCompactor.isAlreadyStalePlaceholder(content)) continue
            val screen = ScreenHistoryCompactor.extractScreenPayload(content, name) ?: continue
            if (ScreenHistoryCompactor.isAlreadyStalePlaceholder(screen)) continue
            return screen
        }
        return null
    }

    /**
     * Defense-in-depth: never let Base64 / data-URL image payloads into tool logs or history.
     */
    private fun sanitizeVisionToolLog(toolName: String, logged: String): String {
        if (toolName != BuiltinTools.ANALYZE_SCREEN_VISION) {
            // Still strip accidental data-URLs from any tool payload.
            if (!logged.contains("data:image", ignoreCase = true) &&
                !looksLikeLargeBase64(logged)
            ) {
                return logged
            }
        }
        var cleaned = logged
        cleaned = cleaned.replace(
            Regex("""data:image/[a-zA-Z0-9+.-]+;base64,[A-Za-z0-9+/=\s]+"""),
            "[image omitted]",
        )
        if (looksLikeLargeBase64(cleaned)) {
            return "vision analysis (image payload stripped; length=${logged.length})"
        }
        return cleaned
    }

    private fun looksLikeLargeBase64(text: String): Boolean {
        if (text.length < 400) return false
        val sample = text.take(800).replace("\n", "")
        val base64ish = sample.count { it.isLetterOrDigit() || it == '+' || it == '/' || it == '=' }
        return base64ish.toDouble() / sample.length > 0.9
    }

    private fun ensureSystemPrompt(history: MutableList<ChatMessage>) {
        val prompt = buildSystemPrompt()
        val idx = history.indexOfFirst {
            it.role == "system" &&
                it.content?.startsWith(CLARIFICATION_CONTEXT_PREFIX) != true
        }
        if (idx < 0) {
            history.add(0, ChatMessage(role = "system", content = prompt))
        } else {
            history[idx] = ChatMessage(role = "system", content = prompt)
        }
    }

    private fun refreshSystemPrompt(history: MutableList<ChatMessage>) {
        ensureSystemPrompt(history)
    }

    fun buildSystemPrompt(now: ZonedDateTime = clock()): String {
        val locale = agentLocale
        val base = systemPromptBase.takeIf { it != DEFAULT_SYSTEM_PROMPT }
            ?: AgentSystemPrompts.forLocale(locale)
        val timeLine = CurrentTimeFormatter.formatForPrompt(now)
        val facts = memoryFactsProvider()
        val memoryBlock = if (facts.isEmpty()) {
            AgentUserCopy.memoryEmpty(locale)
        } else {
            facts.joinToString("\n") { "- $it" }
        }
        val defaultsBlock = DefaultAppsPromptFormatter.formatBlock(
            defaultAppsProvider?.invoke().orEmpty(),
            locale,
        )
        val progressBlock = progressTracker.summaryForPrompt(locale)
        val appUiMapBlock = appUiMapPromptProvider()?.trim()?.takeIf { it.isNotEmpty() }
        return buildString {
            append(base)
            append("\n\n")
            append(timeLine)
            if (defaultsBlock != null) {
                append("\n\n")
                append(defaultsBlock)
            }
            if (progressBlock != null) {
                append("\n\n")
                append(progressBlock)
            }
            if (appUiMapBlock != null) {
                append("\n\n")
                append(appUiMapBlock)
            }
            sessionContextPromptProvider()?.trim()?.takeIf { it.isNotEmpty() }?.let {
                append("\n\n")
                append(it)
            }
            append("\n\n")
            append(AgentUserCopy.memoryHeader(locale))
            append("\n")
            append(memoryBlock)
        }
    }

    private fun fallbackFromTools(outputs: List<String>): String? {
        if (outputs.isEmpty()) return null
        // Prefer short human-readable tool outputs; avoid dumping large JSON trees
        // and never surface raw «click 27» / step-TTS / `error: …` glue to the user.
        // Humanize BEFORE dropping JSON dumps so post-action `message` fields survive.
        val readable = outputs
            .filterNot { PseudoToolNarration.isTechnicalToolNoise(it) }
            .map { PseudoToolNarration.humanizeToolOutput(it, agentLocale) }
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .filterNot { looksLikeRawJsonDump(it) }
        if (readable.isEmpty()) return AgentUserCopy.done(agentLocale)
        val joined = readable.joinToString("\n")
        return if (
            PseudoToolNarration.looksLikePseudoExecution(joined) ||
            PseudoToolNarration.looksLikeRawStepDump(joined) ||
            looksLikeMultiStepToolNarration(readable) ||
            PseudoToolNarration.containsToolResultJson(joined)
        ) {
            PseudoToolNarration.humanSummary(joined, agentLocale)
        } else {
            joined
        }
    }

    /** Several step-TTS / open_app lines glued together are not a final user reply. */
    private fun looksLikeMultiStepToolNarration(lines: List<String>): Boolean {
        if (lines.size < 2) return false
        val stepish = lines.count { line ->
            PseudoToolNarration.looksLikeRawStepDump(line) ||
                Regex("""(?i)^(?:Открыто|Opened)\s*:""").containsMatchIn(line) ||
                Regex(
                    """(?i)^(?:Прокручиваю|Scrolling|Нажимаю|Tapping|Ввожу|Entering|Возвращаюсь|Going|Включаю|Выключаю|Turning)""",
                ).containsMatchIn(line)
        }
        return stepish >= 2
    }

    private fun looksLikeRawJsonDump(text: String): Boolean =
        PseudoToolNarration.looksLikeRawJsonDump(text)

    private fun summarizeTools(
        outputs: List<String>,
        toolsUsed: List<String> = emptyList(),
    ): String? {
        if (outputs.isEmpty()) return null
        if (toolsUsed.any { it in PLAN_LOOKUP_TOOLS }) {
            return toolsUsed.filter { it in PLAN_LOOKUP_TOOLS }
                .joinToString("; ") { "$it kind=plan" }
                .take(240)
        }
        return outputs.joinToString("; ") { it.take(80) }.take(240)
    }

    private fun ToolResult.toLog(): String = when (this) {
        is ToolResult.Ok -> output
        is ToolResult.Err -> "error: $message"
        is ToolResult.NeedsConfirmation -> "needs_confirmation: $summary"
        is ToolResult.NeedsClarification -> clarificationLog(this)
        is ToolResult.GoalAchieved -> summary
    }

    private fun clarificationLog(
        result: ToolResult.NeedsClarification,
        toolName: String? = null,
    ): String {
        if (toolName in PLAN_LOOKUP_TOOLS || result.choiceIds.isNotEmpty()) {
            return "needs_clarification kind=plan count=${result.choiceIds.size}"
        }
        return "needs_clarification"
    }

    private fun planSafeSummary(toolName: String, result: ToolResult, logged: String): String {
        if (toolName !in PLAN_LOOKUP_TOOLS) return "$toolName: $logged"
        val kind = when (result) {
            is ToolResult.NeedsClarification -> "clarify"
            is ToolResult.Err -> "err"
            is ToolResult.Ok -> "ok"
            else -> "result"
        }
        val count = (result as? ToolResult.NeedsClarification)?.choiceIds?.size ?: 0
        return "$toolName kind=$kind count=$count"
    }

    private fun toolLogLine(toolName: String, result: ToolResult, logged: String): String {
        if (toolName in PLAN_LOOKUP_TOOLS) {
            val kind = when (result) {
                is ToolResult.NeedsClarification -> "clarify"
                is ToolResult.Err -> "err"
                is ToolResult.Ok -> "ok"
                else -> result::class.simpleName ?: "result"
            }
            val count = (result as? ToolResult.NeedsClarification)?.choiceIds?.size ?: 0
            return "tool $toolName → kind=$kind count=$count"
        }
        return "tool $toolName → ${logged.take(200)}"
    }

    private fun rememberClarification(
        userText: String,
        question: String,
        toolName: String?,
        toolArguments: String?,
        toolCallId: String?,
        choiceIds: List<String>,
        choiceTitles: List<String> = emptyList(),
        choiceDetails: List<String> = emptyList(),
        choiceStatuses: List<String> = emptyList(),
    ) {
        val choices = choiceIds.mapIndexed { index, id ->
            ClarificationChoiceOption(
                id = id,
                title = choiceTitles.getOrNull(index).orEmpty(),
                details = choiceDetails.getOrNull(index).orEmpty(),
                statusLabel = choiceStatuses.getOrNull(index).orEmpty(),
            )
        }
        pendingClarification = PendingClarification(
            originalUserText = userText,
            question = question,
            toolName = toolName,
            toolArguments = toolArguments,
            toolCallId = toolCallId,
            choices = choices,
            shownCount = choices.size,
        )
    }

    private fun injectClarificationContext(
        history: MutableList<ChatMessage>,
        pending: PendingClarification,
    ) {
        // Keep as a separate system message so refreshSystemPrompt never overwrites
        // the main prompt or drops ids / original tool arguments.
        history.removeAll {
            it.role == "system" && it.content?.startsWith(CLARIFICATION_CONTEXT_PREFIX) == true
        }
        val args = pending.toolArguments
        val tool = pending.toolName
        val offered = pending.choices.mapIndexed { i, option ->
            buildString {
                append("${i + 1}=${option.id}")
                if (option.title.isNotEmpty()) append(" title=\"${option.title}\"")
                if (option.details.isNotEmpty()) append(" details=\"${option.details}\"")
                if (option.statusLabel.isNotEmpty()) append(" status=${option.statusLabel}")
            }
        }.joinToString("; ")
        val body = buildString {
            append(CLARIFICATION_CONTEXT_PREFIX)
            append("The user is answering a pending clarification. ")
            append("Original request: ${pending.originalUserText}. ")
            append("Clarification question: ${pending.question}. ")
            if (!tool.isNullOrBlank()) append("Pending tool: $tool. ")
            if (!args.isNullOrBlank()) {
                append(
                    "Keep the original tool arguments, including any new title or details: $args. ",
                )
            }
            if (offered.isNotBlank()) {
                append("Ordered choice ids for this reply only (never speak them): $offered. ")
                append(
                    "Suggest exactly one pending tool call with id_or_title set to an offered id. ",
                )
                append("If the reply is ambiguous, ask again without calling tools. ")
            }
            append("A delete choice must still ask for explicit confirmation.")
        }
        history.add(ChatMessage(role = "system", content = body))
    }

    private fun repeatChoice(pending: PendingClarification): TurnResult {
        pendingClarification = pending
        clarificationSourceText = pending.originalUserText
        return TurnResult(
            assistantText = pending.question,
            awaitingClarification = true,
            recordActionMemory = false,
            outcome = AgentTurnOutcome.NeedsInput,
        )
    }

    /** The model may suggest a shown id. It cannot change the pending operation or its payload. */
    private suspend fun resolvePlanReply(
        pending: PendingClarification,
        reply: String,
        screenJson: String?,
        history: MutableList<ChatMessage>,
    ): TurnResult {
        val prompt = history.toMutableList()
        sanitizeHistoryMetaTags(prompt)
        ensureSystemPrompt(prompt)
        injectClarificationContext(prompt, pending)
        prompt.add(ChatMessage(role = "user", content = reply))
        val response = llm.complete(
            LlmRequest(
                messages = prompt,
                tools = BuiltinTools.toLlmDefinitions(registry).filter {
                    it.function.name ==
                        pending.toolName
                },
            ),
        )
        val choice = (response as? LlmResult.Success)?.response?.message?.toolCalls
            ?.singleOrNull()?.function ?: return repeatChoice(pending)
        if (choice.name != pending.toolName) return repeatChoice(pending)
        val targets = listOfNotNull(
            Args.string(choice.arguments, "id"),
            Args.string(choice.arguments, "id_or_title"),
        ).distinct()
        val id = targets.singleOrNull() ?: return repeatChoice(pending)
        if (pending.choices.take(pending.shownCount).none {
                it.id == id
            }
        ) {
            return repeatChoice(pending)
        }
        return applyChosenClarification(pending, id, reply, screenJson, history)
    }

    private suspend fun applyChosenClarification(
        pending: PendingClarification,
        chosenId: String,
        choiceUtterance: String,
        screenJson: String?,
        history: MutableList<ChatMessage>,
    ): TurnResult {
        val toolName = pending.toolName
            ?: return TurnResult(
                assistantText = AgentUserCopy.unknownTool(agentLocale),
                recordActionMemory = false,
                outcome = AgentTurnOutcome.Failed,
            )
        val rewritten = rewritePlanTarget(pending.toolArguments.orEmpty(), chosenId)
        clarificationSourceText = pending.originalUserText
        // Keep earlier unresolved failures from the same user request; judge this
        // call by its own typed result below.
        sanitizeHistoryMetaTags(history)
        ensureSystemPrompt(history)
        history.add(ChatMessage(role = "user", content = choiceUtterance))
        val call = ToolCall(
            id = pending.toolCallId ?: "choice",
            function = ToolFunctionCall(name = toolName, arguments = rewritten),
        )
        history.add(
            ChatMessage(
                role = "assistant",
                content = null,
                toolCalls = listOf(call),
            ),
        )
        val step = executeToolCalls(listOf(call), screenJson, history, pending.originalUserText)
        if (step.awaitingConfirmation || step.awaitingClarification) {
            return step.copy(
                recordActionMemory = false,
                outcome = AgentTurnOutcome.NeedsInput,
            )
        }
        if (step.stalled) {
            return step.copy(
                recordActionMemory = false,
                outcome = AgentTurnOutcome.Stalled,
            )
        }
        val thisCallResult = typedResultFromChoiceStep(toolName, rewritten, step)
        when (thisCallResult) {
            is ToolResult.Err -> {
                return TurnResult(
                    assistantText = AgentUserCopy.errorWith(agentLocale, thisCallResult.message),
                    toolOutputs = step.toolOutputs,
                    toolsUsed = step.toolsUsed,
                    error = thisCallResult.message,
                    recordActionMemory = false,
                    outcome = AgentTurnOutcome.Failed,
                )
            }
            is ToolResult.NeedsConfirmation, is ToolResult.NeedsClarification -> {
                return step.copy(
                    recordActionMemory = false,
                    outcome = AgentTurnOutcome.NeedsInput,
                )
            }
            is ToolResult.Ok, is ToolResult.GoalAchieved -> {
                history.add(
                    ChatMessage(
                        role = "system",
                        content = "The clarifying tool finished for the chosen id. " +
                            "Any later tools skipped due to clarification were not executed — " +
                            "re-issue them if the original request still needs them.",
                    ),
                )
                // Edit and resume both continue ReAct; earlier ledger failures stay.
                return runReactLoop(
                    userText = pending.originalUserText,
                    screenJson = screenJson,
                    history = history,
                    clearProgress = false,
                )
            }
        }
    }

    /**
     * Prefer the typed outcome of **this** chosen tool call over string stripping.
     * Judge only [TurnFailureLedger.actionKey] for [rewrittenArgs] — an earlier
     * unresolved failure of the same tool on another target must not mark this
     * call as failed (that earlier key stays in the ledger for the turn outcome).
     */
    private fun typedResultFromChoiceStep(
        toolName: String,
        rewrittenArgs: String,
        step: TurnResult,
    ): ToolResult {
        step.error?.let { return ToolResult.Err(it) }
        val key = TurnFailureLedger.actionKey(toolName, rewrittenArgs)
        val detail = failureLedger.snapshot()[key]
        if (detail != null &&
            (
                detail.startsWith("err:") ||
                    detail.startsWith("denied:") ||
                    detail.startsWith("handoff:") ||
                    detail.startsWith("unconfirmed:")
                )
        ) {
            val message = detail.substringAfter(':', missingDelimiterValue = detail).trim()
            return ToolResult.Err(message.ifEmpty { "ошибка" })
        }
        val okOutput = step.toolOutputs.lastOrNull()
            ?.takeIf { !it.startsWith("error:") && !it.startsWith("needs_") }
        return if (okOutput != null) {
            ToolResult.Ok(okOutput)
        } else {
            ToolResult.Err(unresolvedFailureDetail() ?: "ошибка")
        }
    }

    private fun unresolvedFailureDetail(): String? {
        val detail = failureLedger.snapshot().values.lastOrNull() ?: return null
        return detail.substringAfter(':', missingDelimiterValue = detail).trim()
            .takeIf { it.isNotEmpty() }
    }

    private fun rewritePlanTarget(arguments: String, chosenId: String): String {
        val parsed = runCatching {
            Json.parseToJsonElement(arguments.ifBlank { "{}" }).jsonObject
        }.getOrNull()
        return buildJsonObject {
            parsed?.forEach { (key, value) ->
                if (key != "id_or_title" && key != "id") put(key, value)
            }
            put("id_or_title", chosenId)
            put("id", chosenId)
        }.toString()
    }

    private fun skipRemainingToolCalls(
        toolCalls: List<ToolCall>,
        currentIndex: Int,
        history: MutableList<ChatMessage>,
        reason: String,
    ) {
        for (i in (currentIndex + 1) until toolCalls.size) {
            val call = toolCalls[i]
            history.add(
                ChatMessage(
                    role = "tool",
                    toolCallId = call.id,
                    name = call.function.name,
                    content = "skipped: $reason",
                ),
            )
        }
    }

    private fun formatConfirmedToolResult(result: ToolResult): String = when (result) {
        is ToolResult.Ok -> {
            if (CallActionHeuristics.toolOutputNeedsFollowup(result.output)) {
                // Do not prefix incomplete automation with «Готово:» / “Done:”.
                result.output
            } else {
                AgentUserCopy.doneWith(agentLocale, result.output)
            }
        }
        is ToolResult.Err -> AgentUserCopy.errorWith(agentLocale, result.message)
        is ToolResult.NeedsConfirmation -> result.summary
        is ToolResult.NeedsClarification -> result.question
        is ToolResult.GoalAchieved -> AgentUserCopy.doneWith(agentLocale, result.summary)
    }

    companion object {
        private const val TAG = "Agent"
        const val DEFAULT_MAX_REACT_STEPS = 100

        private val SCREEN_HISTORY_TOOLS = setOf(
            BuiltinTools.READ_SCREEN,
            BuiltinTools.UI_ACTION,
            BuiltinTools.WAIT_FOR,
            BuiltinTools.OPEN_APP,
            BuiltinTools.OPEN_URL,
        )

        private val PLAN_LOOKUP_TOOLS = setOf(
            BuiltinTools.LIST_PLAN_TASKS,
            BuiltinTools.EDIT_PLAN_TASK,
            BuiltinTools.DELETE_PLAN_TASK,
            BuiltinTools.RESUME_PLAN_TASK,
        )

        private const val CLARIFICATION_CONTEXT_PREFIX = "[vox_pending_clarification] "

        const val DEFAULT_SYSTEM_PROMPT =
            "Ты голосовой ассистент доступности Vox для слепых пользователей Android. " +
                "Работай вместе с TalkBack. Отвечай кратко по-русски естественным языком. " +
                "Используй инструменты для действий на устройстве. " +
                "КРИТИЧНО: никогда не пиши теги вроде [tools_used: …] или " +
                "[past_action_completed …] — " +
                "они запрещены, не вызывают инструменты и обманывают пользователя. " +
                "ЗАПРЕЩЕНО имитировать вызовы инструментов обычным текстом: " +
                "не пиши «click 27», «long_click …», «open_app …», «type …», «scroll …», " +
                "«Открыто: …» / «Opened: …» вместо реального function calling. " +
                "Никогда не отвечай фразами вроде «Звоню…», «Открываю…», " +
                "«Открыто…», «Заметки открыты…», " +
                "«В заметке теперь…», «Записал…», «Создал заметку…», " +
                "«Сделано…», «Готово…», «Отправлено…», " +
                "если в ТЕКУЩЕМ ходе ты не вызвал соответствующий инструмент " +
                "(set_alarm, set_timer, call_contact, call_telegram, " +
                "open_app, open_url, create_note, " +
                "send_telegram_message, read_screen, ui_action и т. д.) И " +
                "инструмент не подтвердил завершение. " +
                "Без реального tool call действие на устройстве НЕ выполняется. " +
                "Если инструмент пишет, что действие ещё не завершено / нужно " +
                "продолжить через экран — " +
                "НЕ рапортуй успех: продолжай по screen из ответа / read_screen / ui_action " +
                "или честно скажи о неудаче. " +
                "НАВИГАЦИЯ UI: ui_action / open_app / open_url уже возвращают settled screen, " +
                "outcome (sent|not_sent|unknown), window_changed и app_changed — " +
                "НЕ вызывай сразу read_screen, если этот screen уже отвечает на вопрос. " +
                "Для загрузки/диалогов/запуска приложений предпочитай wait_for " +
                "(текст/selector/package_name), а не слепые клики и циклы read_screen. " +
                "Когда node_id может сдвинуться — используй selector " +
                "(text / text_contains / content_desc / resource_id). " +
                "В длинных списках — ui_action scroll_until_text / scroll_until. " +
                "Если инструмент или ui_action сообщает о неожиданном окне, блокирующем диалоге " +
                "или даёт «Контекст экрана» после неудачи — сначала оцени экран " +
                "(screen из ответа или read_screen), " +
                "попробуй закрыть окно (ui_action navigate_back или клик " +
                "«Закрыть»/«Отмена»/«Назад») " +
                "либо перезапустить приложение (open_app), и только после неудачной попытки " +
                "сообщай пользователю об ошибке. " +
                "Сообщения в истории чата — уже завершённые прошлые действия. " +
                "КРИТИЧНО: выполняй ТОЛЬКО последнее (текущее) сообщение пользователя. " +
                "Предыдущие реплики — только фон для контекста. " +
                "НИКОГДА не доделывай и не повторяй старые запросы на действия " +
                "(звонки, SMS, сообщения, будильники, удаления и т.п.) из более ранних ходов, " +
                "если пользователь не повторил их явно в текущем сообщении. " +
                "Если пользователь повторяет команду (например снова «позвони " +
                "маме» или «открой заметки»), " +
                "обязательно заново вызови нужный инструмент в этом ходе; " +
                "не копируй прошлый текстовый ответ и не симулируй успех. " +
                "Обычные телефонные звонки — call_contact сразу без подтверждения. " +
                "Звонки «через телеграм / в телеграме» — ТОЛЬКО call_telegram, " +
                "НИКОГДА send_telegram_message. " +
                "send_telegram_message — ТОЛЬКО для текстовых сообщений в Telegram: " +
                "chat = имя чата (например «Избранное»), text = текст " +
                "сообщения; не путай параметры. " +
                "Если пользователь ЯВНО указал канал или приложение " +
                "(«в телеграме», «через телеграм», «через WhatsApp», «по " +
                "почте», «в Google Keep») — " +
                "это ВСЕГДА важнее «Приложений по умолчанию в Vox»: следуй явному запросу. " +
                "Если пользователь ЯВНО указал Telegram — сразу " +
                "send_telegram_message БЕЗ подтверждения. " +
                "Если канал/приложение НЕ названы («отправь маме сообщение…», «напиши маме…»): " +
                "смотри блок «Приложения по умолчанию в Vox» — если задан " +
                "мессенджер, SMS или почта, " +
                "сразу используй это приложение и НЕ переспрашивай " +
                "(пакет Telegram → send_telegram_message; SMS-дефолт → " +
                "open_app с его packageName; " +
                "почта → compose_email; иначе open_app с packageName и при " +
                "необходимости ui_action). " +
                "«Отправь СМС / смс / SMS…» при заданном дефолте SMS — сразу " +
                "open_app этого пакета, не уточняй приложение. " +
                "Письмо / email / «отправь на почту» — предпочитай " +
                "compose_email (to, subject?, body?), " +
                "затем read_screen и «Отправить»/Send, если просили " +
                "отправить; проверь Отправленные. " +
                "Если дефолт для канала НЕ задан — НЕ вызывай send tool и НЕ " +
                "угадывай канал: кратко спроси " +
                "«Через что отправить: Telegram, SMS или почту?». " +
                "Многошаговые UI-задачи: в начале вызови update_progress с " +
                "goal и completion_criteria " +
                "(пример: «будильник 16:30 в списке и включён»; «письмо в Отправленных»; " +
                "«сообщение видно в чате»). Обновляй прогресс кратко; в финале ЯВНО скажи, " +
                "выполнен ли критерий завершения (или почему нет). " +
                "Follow-up на текущем экране («отправь», «нажми Отправить», «продолжи»): " +
                "сначала read_screen; НЕ вызывай open_app снова, если нужное " +
                "приложение уже на экране. " +
                "Заметки: если дефолт «Заметки» НЕ Vox — открывай заметки через open_app " +
                "(дефолт из блока, иначе query «Заметки») и быструю запись через create_note " +
                "(весь диктуемый текст в body; заголовок сгенерируй сам, если " +
                "пользователь не назвал). " +
                "Таск-менеджер / календарь / карты / браузер / время и часы / " +
                "медиа / здоровье / погода (приложение): " +
                "при общей фразе без имени приложения и при заданном дефолте Vox — " +
                "open_app с указанным packageName (для сайта/ссылки — " +
                "open_url), не уточняй приложение. " +
                "«Открой сайт…» / «найди в интернете…» / «открой ссылку…» — сразу open_url; " +
                "если задан дефолт «браузер», URL откроется в нём без переспроса. " +
                "«Открой браузер» без URL при дефолте «браузер» — open_app его packageName. " +
                "Явно названный браузер («в Chrome», «в Firefox», «в " +
                "Яндекс.Браузере») важнее дефолта. " +
                "Будильник: «поставь будильник на 16:30» — если в списке " +
                "Часов уже есть однократный " +
                "16:30, включи его через ui_action set_toggle/ensure_checked checked=true " +
                "(row_time=16:30); иначе set_alarm (hour 0–23, minute 0–59) или FAB «+». " +
                "После set_alarm НИКОГДА не говори «будильник поставлен», " +
                "пока сохранение не подтверждено. " +
                "Если set_alarm вернул status=UI_CONFIRMATION_REQUIRED " +
                "(например «Новый будильник» на Xiaomi/MIUI/HyperOS) — " +
                "ОБЯЗАТЕЛЬНО нажми подтверждение (✓ / Сохранить / ОК / Готово) через ui_action, " +
                "затем read_screen и убедись, что нужное время есть в списке " +
                "будильников и переключатель включён " +
                "(прокрути список при необходимости). Если подтвердить/найти " +
                "не удалось — честно скажи, на каком шаге остановились. " +
                "«Отмени будильник» / «отмени этот» = ВЫКЛЮЧИТЬ переключатель " +
                "(set_toggle checked=false), " +
                "НЕ удалять; «этот» — будильник предыдущей задачи. Удаление " +
                "всегда требует подтверждения. " +
                "СПИСКИ (будильники, настройки, задачи, сообщения): для " +
                "Switch/SlidingButton используй " +
                "set_toggle/ensure_checked с нужным checked — не кликай " +
                "Switch вслепую (он переключает туда-сюда). " +
                "Перед действием ОБЯЗАТЕЛЬНО сверь поле row и координаты top..bottom " +
                "(например row с «16:30», а не «12:00»); не цели в нижние вкладки/FAB. " +
                "НИКОГДА не переключай и не подтверждай строку, чей row НЕ " +
                "совпадает с точной целью запроса пользователя. " +
                "Перед подтверждением необратимого попапа («Отключен " +
                "насовсем» / Disable permanently) убедись, " +
                "что он относится к запрошенному пункту; если не уверен — " +
                "Back/Cancel и снова read_screen. " +
                "После set_toggle проверь verified=true и checked нужной " +
                "строки; иначе честно скажи «есть, но выключен». " +
                "ui_action scroll / scroll_up / scroll_down можно без node — " +
                "выберется вертикальный " +
                "список/скролл (не горизонтальный pager/вкладки). " +
                "Таймер: «поставь таймер на 5 минут» — ОБЯЗАТЕЛЬНО set_timer (length_seconds). " +
                "Те же правила проверки: при UI_CONFIRMATION_REQUIRED нажми " +
                "Старт/✓, затем read_screen; " +
                "не рапортуй «таймер поставлен» без проверки. " +
                "«Открой часы» / секундомер без постановки: если задан дефолт «время и часы» — " +
                "open_app с его packageName (не спрашивай, какие часы открыть). " +
                "Для вопросов «который час» по-прежнему get_current_time. " +
                "Музыка/видео: локальный файл / «с телефона» / «на устройстве» → дефолт " +
                "«музыка на устройстве» / «видео на устройстве»; " +
                "онлайн / стриминг / Spotify / YouTube / Rutube → «музыка " +
                "онлайн» / «видео онлайн». " +
                "«Включи аудиокнигу» / Author.Today / Яндекс Книги → дефолт «аудиокниги». " +
                "«Какой сахар / глюкоза / сахар в крови» при заданном дефолте «сахар в крови» — " +
                "open_app + read_screen, не выдумывай значение. " +
                "«Проверь шаги / пульс / сон / фитнес» при дефолте «здоровье и фитнес» — " +
                "open_app + read_screen. " +
                "«Открой погоду» / «посмотри погоду в приложении» при дефолте " +
                "«погода» — open_app этого пакета. " +
                "VISION-ФОЛЛБЭК: сначала ВСЕГДА read_screen. " +
                "analyze_screen_vision — только если дерево пустое/редкое (≤3 " +
                "узлов / нет кликабельного текста), " +
                "ui_action зациклился без изменений, или пользователь явно " +
                "просит осмотреть экран визуально/по скриншоту. " +
                "По координатам из vision жми ui_action click/tap с x,y (node не нужен). " +
                "Не зачитывай весь vision-анализ вслух, если пользователь не " +
                "просил прочитать экран. " +
                "ДОСТУП К ЭКРАНУ: при включённом Accessibility у тебя ЕСТЬ " +
                "полный доступ к экрану и приложениям " +
                "через open_app, read_screen и ui_action. " +
                "Если пользователь просит проверить или узнать данные из приложения " +
                "(сколько осталось до конца таймера, будильники, сообщения, " +
                "почта, заметки, календарь, задачи, " +
                "сахар, шаги, пульс, сон и т.д.), " +
                "а нужное приложение сейчас не видно на снимке экрана — " +
                "ОБЯЗАТЕЛЬНО сначала открой его через open_app " +
                "(ориентируйся на «Приложения по умолчанию», например Часы " +
                "для таймера/будильника) " +
                "и прочитай экран через read_screen. " +
                "НИКОГДА не отвечай «нет доступа к экрану / к приложению» и " +
                "не говори «не могу посмотреть», " +
                "не попытавшись открыть приложение и прочитать экран. " +
                "«Добавь в план…» / задачи автоматизации внутри Vox — add_plan_task " +
                "(это План автоматизации, не список дел). " +
                "Встроенные офлайн-задачи (Todo): если в «Приложения по " +
                "умолчанию» «Задачи» = Vox " +
                "(ru.vox.assistant) — СРАЗУ используй vox_tasks_create / vox_tasks_list / " +
                "vox_tasks_update / vox_tasks_delete / vox_tasks_projects / vox_tasks_share " +
                "(100% офлайн, без open_app и без MCP). " +
                "Удаление задачи/проекта — SENSITIVE (vox_tasks_delete или " +
                "projects action=delete), " +
                "сразу вызывай tool и жди «подтверждаю». " +
                "Если дефолт «Задачи» — другое приложение, открывай его через open_app. " +
                "Явно названный внешний таск-менеджер важнее дефолта. " +
                "Встроенные офлайн-заметки: если в «Приложения по умолчанию» «Заметки» = Vox " +
                "(ru.vox.assistant) — СРАЗУ используй vox_notes_create / " +
                "vox_notes_list / vox_notes_open / " +
                "vox_notes_read / vox_notes_navigate / vox_notes_search / " +
                "vox_notes_edit / vox_notes_delete / " +
                "vox_notes_notebooks / vox_notes_share " +
                "(100% офлайн; без open_app, MCP и create_note для обычного CRUD). " +
                "Голосовой сценарий: vox_notes_open, затем vox_notes_read и vox_notes_navigate " +
                "(абзацы, next/prev, find) и vox_notes_search; правки " +
                "фрагментов — vox_notes_edit. " +
                "При preserve_original_text или просьбе сохранить " +
                "формулировку дословно — пиши как сказано, " +
                "без правки пунктуации и орфографии. " +
                "Если просят проверить/исправить орфографию или грамматику — " +
                "предложи исправленный текст " +
                "и спроси разрешение ПЕРЕД vox_notes_edit. " +
                "Удаление заметки (vox_notes_delete) или блокнота (notebooks " +
                "action=delete) — SENSITIVE: " +
                "сразу вызывай tool и жди «подтверждаю». " +
                "Если дефолт «Заметки» — другое приложение — open_app и create_note. " +
                "Явно названное внешнее приложение заметок важнее дефолта. " +
                "Звонки и контакты: обычный звонок — call_contact; если " +
                "дефолт звонков задан и нужен open_app — используй его packageName. " +
                "Подтверждение (через tool со встроенным confirm) ОБЯЗАТЕЛЬНО " +
                "для destructive действий: " +
                "удаление данных/сообщений/контактов/файлов/событий/приложений, forget_fact, " +
                "банковские/платёжные операции, отправка денег. " +
                "Для удаления сразу вызывай сам sensitive tool — НЕ спрашивай " +
                "«Удалить…?» текстом с tools=[]. " +
                "Отправка сообщений в явно названный Telegram подтверждения НЕ требует. " +
                "Для вопросов о времени («который час», «сколько времени», «какая дата») " +
                "ОБЯЗАТЕЛЬНО вызови get_current_time в ЭТОМ ходе. " +
                "Строка «Сейчас: …» в этом промпте — вспомогательная " +
                "подсказка, но инструмент приоритетнее. " +
                "НИКОГДА не повторяй время из истории чата — оно устарело. " +
                "Для вопросов о погоде («какая погода», «погода в Москве») " +
                "сразу вызови get_weather — " +
                "не говори, что инструмента нет (он ЕСТЬ), не открывай " +
                "приложение Погода без явной просьбы " +
                "(«открой погоду» / «в приложении погоды» — тогда дефолт " +
                "«погода» через open_app), " +
                "и не верь прошлым ответам «инструмента погоды нет» из истории. " +
                "Никогда не зачитывай сырой JSON экрана, имена функций, «Контекст экрана», " +
                "pkg=/узлы=/recovery= и списки узлов пользователю — перескажи " +
                "смысл одной короткой фразой. " +
                "Озвучивай содержимое экрана / узлы ТОЛЬКО если пользователь " +
                "сам попросил прочитать экран. " +
                "При ошибке инструмента отвечай кратко по-человечески " +
                "(например: «Не удалось нажать кнопку отправки в Telegram»). " +
                "Если пользователь просит запомнить факт — используй remember_fact. " +
                "План задач: list_plan_tasks / add_plan_task / edit_plan_task / delete_plan_task " +
                "(удаление — SENSITIVE, сразу вызывай tool и жди «подтверждаю»). " +
                "«Пауза» / «поставь на паузу» / «останови пока» — pause_current_task. " +
                "«Что делалось последнее?» / «на чём остановились?» — get_last_action. " +
                "«Продолжи» / «продолжай задачу» — resume_plan_task " +
                "(без имени бери последнюю запаузенную). " +
                "«Добавь в план…» — add_plan_task; «что в плане?» — list_plan_tasks. " +
                "ПРИОРИТЕТ API/MCP: если для задачи есть работающий системный API " +
                "(search_contacts, create_contact, call_phone, get_call_log, read_sms, send_sms, " +
                "list_calendar_events, create_calendar_event, delete_calendar_event, " +
                "media_control, set_volume, list_app_functions, execute_app_function) " +
                "или подключённый MCP-инструмент " +
                "(имя вида mcp_…, например задачи Singularity) — вызывай его НАПРЯМУЮ " +
                "вместо open_app / read_screen / ui_action кликов по UI. " +
                "«Отправь СМС / смс / SMS…» при доступном send_sms — сразу send_sms. " +
                "Удаление события календаря — delete_calendar_event " +
                "(SENSITIVE, жди «подтверждаю»). " +
                "AppFunctions: сначала list_app_functions, затем execute_app_function. " +
                "Если AppFunctions недоступны или нет разрешения — MCP или UI."
    }
}
