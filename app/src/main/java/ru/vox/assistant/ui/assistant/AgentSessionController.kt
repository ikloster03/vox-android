package ru.vox.assistant.ui.assistant

import android.content.Context
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import java.util.concurrent.atomic.AtomicLong
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import ru.vox.assistant.data.AutoFactExtractor
import ru.vox.assistant.data.ChatMemoryStore
import ru.vox.assistant.data.actionmemory.ActionRecipeFallbackPrompt
import ru.vox.assistant.data.actionmemory.ActionRecipeMatcher
import ru.vox.assistant.data.actionmemory.ActionRecipeRecorder
import ru.vox.assistant.data.actionmemory.ActionRecipeReplayer
import ru.vox.core.agent.AgentOrchestrator
import ru.vox.core.agent.AgentTurnOutcome
import ru.vox.core.agent.StepBudgetPolicy
import ru.vox.core.agent.VoiceControlPhrases
import ru.vox.core.debug.VoxDebugLog

/**
 * Application-scoped agent runner. Owns the ReAct coroutine so overlay [onStop]
 * after [open_app] cannot cancel multi-step automation. UI observes [state].
 */
class AgentSessionController(
    private val appScope: CoroutineScope,
    private val appContext: Context,
    private val host: AssistRuntime.Host,
    private val runtime: AssistRuntime = AssistRuntime(),
    private val autoFactExtractor: AutoFactExtractor? = null,
    private val actionRecipeRecorder: ActionRecipeRecorder? = null,
    private val actionRecipeMatcher: ActionRecipeMatcher? = null,
    private val actionRecipeReplayer: ActionRecipeReplayer? = null,
    private val defaultAppsProvider: () -> Map<
        ru.vox.assistant.data.defaultapps.DefaultAppCategory,
        ru.vox.assistant.data.defaultapps.DefaultAppSelection,
        > = { emptyMap() },
) {
    data class State(
        val busy: Boolean = false,
        val userPhrase: String = "",
        val responseText: String = "",
        val statusLine: String = "",
        val awaitingConfirmation: Boolean = false,
        val confirmationSummary: String? = null,
        /** Waiting for missing user information — not a yes/no confirmation. */
        val awaitingClarification: Boolean = false,
        val speakSeq: Long = 0L,
        /** Incremented when TTS finishes (or fallback timeout) for [speakSeq]. */
        val speakDoneSeq: Long = 0L,
        /**
         * Last [speakSeq] interrupted by barge-in / «Слушать снова».
         * Auto-listen must ignore done events for seq ≤ this value.
         */
        val interruptedSpeakSeq: Long = 0L,
        val speakText: String = "",
        val speakUtteranceId: String = UTTERANCE_ASSIST,
        val completedSeq: Long = 0L,
        /**
         * Bumped when a successful cellular call hands off to the dialer so
         * [AssistantOverlayActivity] can finish itself without waiting under the call UI.
         */
        val dismissOverlaySeq: Long = 0L,
        /** Explicit outcome of the last finished turn, read by Explorer scenarios. */
        val lastTurnFailed: Boolean = false,
        val lastTurnTools: List<String> = emptyList(),
        /** True while an Explorer scenario owns the turn; disables auto-listen. */
        val scenarioTurn: Boolean = false,
    )

    private val _state = MutableStateFlow(State())
    val state: StateFlow<State> = _state.asStateFlow()

    private val seq = AtomicLong(0L)
    private var agentJob: Job? = null

    // Cancellation returns before provider cleanup and the durable chat marker finish.
    // A replacement may queue immediately, but must not share the old turn's state.
    private val turnMutex = Mutex()

    @Volatile
    private var orchestrator: AgentOrchestrator? = null
    private var tts: TextToSpeech? = null
    private var ttsFallbackJob: Job? = null

    @Volatile
    private var ttsReady = false

    @Volatile
    private var suppressSpeakDone = false

    @Volatile
    var actionTransparency: ActionTransparencyCoordinator? = null

    @Synchronized
    private fun orchestrator(): AgentOrchestrator =
        orchestrator ?: host.createOrchestrator(appContext).also {
            orchestrator = it
        }

    /**
     * Short non-final step narration. Uses QUEUE_ADD so it does not aggressively
     * wipe a pending final reply; barge-in still stops via [stopSpeaking].
     * Retries briefly when TTS is still initializing (unlike a silent drop).
     */
    fun speakStepPhrase(phrase: String) {
        val sanitized = StepTtsDispatch.sanitizeStepPhrase(phrase)
        when (StepTtsDispatch.decide(ttsReady = ttsReady, sanitizedPhrase = sanitized)) {
            StepTtsDispatch.Action.SKIP_BLANK -> {
                VoxDebugLog.w(TAG, "TTS step skip blank raw=${phrase.take(80)}")
                return
            }
            StepTtsDispatch.Action.SPEAK_NOW -> {
                ensureTts()
                enqueueStepSpeech(sanitized)
            }
            StepTtsDispatch.Action.RETRY_WHEN_READY -> {
                ensureTts()
                VoxDebugLog.i(TAG, "TTS step retry — engine not ready phrase=${sanitized.take(80)}")
                appScope.launch {
                    kotlinx.coroutines.delay(StepTtsDispatch.RETRY_DELAY_MS)
                    if (ttsReady) {
                        enqueueStepSpeech(sanitized)
                    } else {
                        VoxDebugLog.w(
                            TAG,
                            "TTS step skip — still not ready phrase=${sanitized.take(80)}",
                        )
                    }
                }
            }
        }
    }

    private fun enqueueStepSpeech(sanitized: String) {
        // Do not advance speakSeq / auto-listen — step chatter must not restart STT mid-run.
        val result = tts?.speak(sanitized, TextToSpeech.QUEUE_ADD, Bundle(), UTTERANCE_STEP)
        VoxDebugLog.i(
            TAG,
            "TTS step speak result=$result phrase=${sanitized.take(80)}",
        )
    }

    fun ensureTts() {
        if (runtime.resources.closed) return
        if (tts != null) {
            applyTtsLanguage()
            return
        }
        tts = TextToSpeech(appContext.applicationContext) { code ->
            if (runtime.resources.closed) return@TextToSpeech
            if (code == TextToSpeech.SUCCESS) {
                applyTtsLanguage()
                ttsReady = true
                attachUtteranceListener()
            } else {
                VoxDebugLog.e(TAG, "TTS init failed code=$code")
            }
        }
    }

    fun applyTtsLanguage() {
        val locale = ru.vox.assistant.i18n.VoxLocale.ttsLocale(appContext)
        val result = tts?.setLanguage(locale)
        VoxDebugLog.i(TAG, "TTS setLanguage=$locale result=$result")
    }

    private fun attachUtteranceListener() {
        val finish = runtime.resources.guard(::markSpeakDone)
        tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(utteranceId: String?) {
                VoxDebugLog.d(TAG, "TTS onStart id=$utteranceId")
            }

            override fun onDone(utteranceId: String?) {
                VoxDebugLog.d(TAG, "TTS onDone id=$utteranceId")
                finish(utteranceId)
            }

            @Deprecated("Deprecated in Java")
            override fun onError(utteranceId: String?) {
                VoxDebugLog.w(TAG, "TTS onError id=$utteranceId")
                finish(utteranceId)
            }

            override fun onError(utteranceId: String?, errorCode: Int) {
                VoxDebugLog.w(TAG, "TTS onError id=$utteranceId code=$errorCode")
                finish(utteranceId)
            }

            override fun onStop(utteranceId: String?, interrupted: Boolean) {
                VoxDebugLog.d(TAG, "TTS onStop id=$utteranceId interrupted=$interrupted")
                // Interrupted stop (user typed / listen-again) must not trigger auto-listen.
                if (!interrupted) {
                    finish(utteranceId)
                }
            }
        })
    }

    private fun markSpeakDone(utteranceId: String?) {
        if (runtime.resources.closed || suppressSpeakDone) return
        // Step narration must never complete the final-reply auto-listen contract.
        if (StepTtsDispatch.shouldIgnoreUtteranceForAutoListen(utteranceId)) {
            VoxDebugLog.d(TAG, "TTS step done ignored for auto-listen id=$utteranceId")
            return
        }
        val current = _state.value
        if (utteranceId != null &&
            current.speakUtteranceId.isNotBlank() &&
            utteranceId != current.speakUtteranceId
        ) {
            return
        }
        val doneFor = current.speakSeq
        if (doneFor <= 0L) return
        if (doneFor <= current.interruptedSpeakSeq) return
        if (current.speakDoneSeq >= doneFor) return
        _state.value = current.copy(speakDoneSeq = doneFor)
    }

    fun isTtsSpeaking(): Boolean = tts?.isSpeaking == true

    /** True after live session TTS finished init successfully (locale applied). */
    fun isTtsReady(): Boolean = ttsReady && tts != null

    @Synchronized
    fun submit(userText: String, planTaskId: String? = null, scenarioTurn: Boolean = false) {
        if (runtime.resources.closed) return
        val trimmed = userText.trim()
        if (trimmed.isEmpty()) return
        ensureTts()
        if (!_state.value.busy) {
            _state.value = _state.value.copy(
                scenarioTurn = scenarioTurn,
                lastTurnFailed = false,
                lastTurnTools = emptyList(),
            )
        }

        val control = VoiceControlPhrases.match(trimmed)
        if (control != null && handleControlPhrase(control, allowWhileBusy = true)) {
            return
        }

        // The IO coroutine may not have published busy yet.
        if (_state.value.busy || agentJob?.isActive == true) {
            VoxDebugLog.w(TAG, "submit ignored — agent busy")
            return
        }
        agentJob = appScope.launch {
            turnMutex.withLock {
                kotlinx.coroutines.withContext(PlanTurn()) {
                    runTurn(trimmed, planTaskId = planTaskId)
                }
            }
        }
    }

    /** Ends a scenario-owned turn and drops any pending confirmation. */
    fun endScenarioTurn() {
        if (!_state.value.scenarioTurn) return
        if (_state.value.busy || agentJob?.isActive == true) cancelActive()
        orchestrator?.clearPending()
        _state.value = _state.value.copy(
            awaitingConfirmation = false,
            confirmationSummary = null,
            awaitingClarification = false,
            scenarioTurn = false,
        )
    }

    @Synchronized
    private fun cancelTurnAndDropConsent() {
        agentJob?.cancel()
        agentJob = null
        // Detach the old runner too. A late provider result must not arm the next session.
        orchestrator?.clearPending()
        orchestrator = null
        _state.value = _state.value.copy(
            busy = false,
            awaitingConfirmation = false,
            confirmationSummary = null,
            awaitingClarification = false,
        )
    }

    /** Cancel only on explicit user dismiss / new conflicting session — not on overlay onStop. */
    fun cancelActive() {
        // Persist any in-flight automation into Plan before dropping the coroutine.
        actionRecipeRecorder?.markInterrupted()
        actionTransparency?.interruptActiveRun(reason = "session_cancel")
        cancelTurnAndDropConsent()
        stopSpeaking()
    }

    /**
     * Explicit Stop from the action-overlay button.
     * Full cancel (CANCELLED), not auto-pause; no follow-up LLM / retry.
     */
    fun stopByUserOverlayButton() {
        val coord = actionTransparency
        VoxDebugLog.i(TAG, "agent stopped by user (overlay button)")
        actionRecipeRecorder?.markInterrupted()
        actionRecipeRecorder?.clear()
        val hadRun = coord?.cancelFromOverlayStop() == true
        cancelTurnAndDropConsent()
        stopSpeaking()
        val stoppedText = appContext.getString(ru.vox.assistant.R.string.assist_stopped)
        val planNotice = coord?.consumeUserNotice()
        val spoken = if (planNotice.isNullOrBlank()) stoppedText else "$stoppedText $planNotice"
        _state.value = _state.value.copy(
            busy = false,
            awaitingConfirmation = false,
            confirmationSummary = null,
            awaitingClarification = false,
            responseText = spoken,
            statusLine = spoken,
            completedSeq = seq.incrementAndGet(),
        )
        if (hadRun || _state.value.responseText.isNotBlank()) {
            emitSpeak(spoken, UTTERANCE_ASSIST)
        }
        // Allow CancellationException handler to see the flag, then clear shortly after.
        appScope.launch {
            try {
                kotlinx.coroutines.delay(50)
            } finally {
                coord?.clearUserOverlayStopFlag()
            }
        }
    }

    private fun handleControlPhrase(
        intent: VoiceControlPhrases.Intent,
        allowWhileBusy: Boolean,
    ): Boolean {
        val coord = actionTransparency ?: return false
        return when (intent) {
            VoiceControlPhrases.Intent.PAUSE -> {
                if (!allowWhileBusy && _state.value.busy) return false
                val result = coord.pauseCurrentTask(cancel = true)
                val pauseNotice = coord.consumeUserNotice()
                val text = when (result) {
                    is ru.vox.core.agent.ToolResult.Ok -> result.output
                    is ru.vox.core.agent.ToolResult.Err -> result.message
                    else -> appContext.getString(ru.vox.assistant.R.string.plan_pause)
                }
                val spoken = if (pauseNotice.isNullOrBlank()) text else "$text $pauseNotice"
                emitSpeak(spoken, UTTERANCE_ASSIST)
                _state.value = _state.value.copy(
                    responseText = spoken,
                    statusLine = if (pauseNotice.isNullOrBlank()) {
                        appContext.getString(ru.vox.assistant.R.string.status_paused)
                    } else {
                        pauseNotice
                    },
                    completedSeq = seq.incrementAndGet(),
                )
                true
            }
            VoiceControlPhrases.Intent.LAST_ACTION -> {
                if (_state.value.busy) return false
                val text = when (val result = coord.getLastAction()) {
                    is ru.vox.core.agent.ToolResult.Ok -> result.output
                    is ru.vox.core.agent.ToolResult.Err -> result.message
                    else -> appContext.getString(ru.vox.assistant.R.string.status_no_data)
                }
                emitSpeak(text, UTTERANCE_ASSIST)
                _state.value = _state.value.copy(
                    responseText = text,
                    statusLine = appContext.getString(ru.vox.assistant.R.string.status_ok),
                    completedSeq = seq.incrementAndGet(),
                )
                true
            }
            VoiceControlPhrases.Intent.RESUME -> {
                // Let the LLM/tool path handle resume when idle so multi-step can continue.
                if (_state.value.busy) return false
                false
            }
        }
    }

    /**
     * Barge-in: stop TTS immediately, cancel the done-fallback job, and mark the
     * current utterance interrupted so it cannot auto-start STT later.
     */
    fun stopSpeaking() {
        ttsFallbackJob?.cancel()
        ttsFallbackJob = null
        val current = _state.value
        val speakSeq = current.speakSeq
        suppressSpeakDone = true
        runCatching { tts?.stop() }
        suppressSpeakDone = false
        if (speakSeq > 0L) {
            _state.value = current.copy(
                interruptedSpeakSeq = maxOf(current.interruptedSpeakSeq, speakSeq),
            )
        }
    }

    fun destroy() {
        cancelActive()
        ttsFallbackJob?.cancel()
        ttsFallbackJob = null
        runCatching { tts?.shutdown() }
        tts = null
        ttsReady = false
    }

    private suspend fun runTurn(text: String, planTaskId: String? = null) {
        // Only a live prompt can turn a reply into a continuation of an existing task.
        val isContinuationAffirmation = orchestrator?.let { agent ->
            agent.pendingStepContinuation() != null &&
                StepBudgetPolicy.isContinueAffirmation(text)
        } == true
        val resumePendingRun = orchestrator?.let { agent ->
            agent.hasPendingConfirmation() ||
                agent.hasPendingClarification() ||
                isContinuationAffirmation
        } == true
        val isPendingReply = orchestrator?.let { agent ->
            agent.hasPendingConfirmation() ||
                agent.hasPendingClarification() ||
                (
                    agent.pendingStepContinuation() != null &&
                        (
                            StepBudgetPolicy.isContinueAffirmation(text) ||
                                StepBudgetPolicy.isDecline(text)
                            )
                    )
        } == true
        _state.value = _state.value.copy(
            busy = true,
            userPhrase = text,
            responseText = "",
            statusLine = appContext.getString(ru.vox.assistant.R.string.assist_executing),
            awaitingConfirmation = false,
            confirmationSummary = null,
            awaitingClarification = false,
        )
        var recordedUserTurn = false
        try {
            val history = host.seedHistory()
            if (!isPendingReply) {
                host.recordTurn(role = ChatMemoryStore.ROLE_USER, text = text)
                recordedUserTurn = true
                when (
                    val begun = actionTransparency?.beginUserTask(
                        text,
                        planTaskId = planTaskId,
                    )
                ) {
                    is ActionTransparencyCoordinator.BeginUserTaskResult.ResumeBlocked -> {
                        emitSpeak(begun.notice, UTTERANCE_ASSIST)
                        _state.value = _state.value.copy(
                            busy = false,
                            responseText = begun.notice,
                            statusLine = begun.notice,
                            completedSeq = seq.incrementAndGet(),
                            lastTurnFailed = true,
                        )
                        return
                    }
                    is ActionTransparencyCoordinator.BeginUserTaskResult.Started -> {
                        // Notice is spoken after the answer so QUEUE_FLUSH cannot cut it.
                    }
                    else -> Unit
                }
                runtime.toggleFlapGuard.reset()
                runtime.alarmContext.beginTask(
                    ActionTransparencyCoordinator.stripResumeAnnotations(text),
                )
            } else if (
                isContinuationAffirmation ||
                orchestrator?.hasPendingConfirmation() == true ||
                orchestrator?.hasPendingClarification() == true
            ) {
                when (val rearmed = actionTransparency?.rearmCurrentRun()) {
                    is ActionTransparencyCoordinator.BeginUserTaskResult.ResumeBlocked -> {
                        emitSpeak(rearmed.notice, UTTERANCE_ASSIST)
                        _state.value = _state.value.copy(
                            busy = false,
                            responseText = rearmed.notice,
                            statusLine = rearmed.notice,
                            completedSeq = seq.incrementAndGet(),
                            lastTurnFailed = true,
                        )
                        return
                    }
                    else -> Unit
                }
                if (planTaskId == null && orchestrator?.hasPendingClarification() == true) {
                    actionTransparency?.activePlanTaskId()?.let {
                        TelegramResumeSendGuard.noteUserText(text, it)
                    }
                }
                runtime.toggleFlapGuard.reset()
                val resumeText = actionTransparency?.currentRunInstruction()
                    ?: text
                runtime.alarmContext.beginTask(
                    ActionTransparencyCoordinator.stripResumeAnnotations(resumeText),
                )
            }
            val clockPackage = defaultAppsProvider()[
                ru.vox.assistant.data.defaultapps.DefaultAppCategory.CLOCKS,
            ]?.packageName

            var agentText = text

            if (!isPendingReply && actionTransparency?.hasUnconfirmedTelegramSend() != true) {
                val match = actionRecipeMatcher?.findMatch(
                    userQuery = text,
                    defaultApps = defaultAppsProvider(),
                )
                if (match != null && actionRecipeReplayer != null) {
                    actionRecipeRecorder?.begin(text, healRecipeId = match.recipe.id)
                    when (
                        val outcome = actionRecipeReplayer.replay(
                            recipe = match.recipe,
                            slotValues = match.slots,
                            userQueryHint = text,
                        )
                    ) {
                        is ActionRecipeReplayer.Outcome.Success -> {
                            actionRecipeRecorder?.clear()
                            val (rawReply, replayCompleted) = runtime.applyAlarmGoalGate(
                                context = appContext,
                                toolsUsed = listOf("action_memory_replay"),
                                proposedReply = "Готово.",
                                proposedMarkCompleted = true,
                                clockPackage = clockPackage,
                            )
                            val replayOutcome = if (replayCompleted) {
                                AgentTurnOutcome.Completed
                            } else {
                                AgentTurnOutcome.Failed
                            }
                            host.recordTurn(
                                role = ChatMemoryStore.ROLE_ASSISTANT,
                                text = rawReply,
                                toolSummary = "action_memory_replay:${match.recipe.id}",
                                toolsUsed = listOf("action_memory_replay"),
                            )
                            emitSpeak(rawReply, UTTERANCE_ASSIST)
                            actionTransparency?.onAgentTurnFinished(replayOutcome)
                            _state.value = _state.value.copy(
                                busy = false,
                                awaitingConfirmation = false,
                                confirmationSummary = null,
                                responseText = rawReply,
                                statusLine = appContext.getString(
                                    ru.vox.assistant.R.string.status_ok,
                                ),
                                completedSeq = seq.incrementAndGet(),
                                lastTurnFailed = replayOutcome.reportsAsFailure,
                                lastTurnTools = listOf("action_memory_replay"),
                            )
                            return
                        }
                        is ActionRecipeReplayer.Outcome.Fallback -> {
                            agentText = ActionRecipeFallbackPrompt.build(
                                originalQuery = text,
                                recipe = match.recipe,
                                completedSteps = outcome.completedSteps,
                                reason = outcome.reason,
                            )
                            // Re-open recorder for LLM heal with the same recipe id.
                            actionRecipeRecorder?.begin(
                                userQuery = text,
                                healRecipeId = match.recipe.id,
                                healingAfterReplayFailure = true,
                            )
                            VoxDebugLog.i(
                                TAG,
                                "ActionMemory fallback → LLM reason=${outcome.reason}",
                            )
                        }
                        is ActionRecipeReplayer.Outcome.Aborted -> {
                            actionRecipeRecorder?.markInterrupted()
                            actionRecipeRecorder?.clear()
                            actionTransparency?.interruptTurn(reason = outcome.reason)
                            // Close the user turn so it cannot poison the next LLM seed.
                            if (recordedUserTurn) {
                                recordCancelledAssistantMarker()
                            }
                            _state.value = _state.value.copy(busy = false, lastTurnFailed = true)
                            return
                        }
                    }
                } else {
                    actionRecipeRecorder?.begin(text)
                }
            }

            val runner = orchestrator()
            currentCoroutineContext().ensureActive()
            val result = kotlinx.coroutines.withContext(AssistRuntime.TelegramTurn()) {
                runner.handleUserText(
                    agentText,
                    screenJson = host.currentScreenJson(),
                    history = history,
                )
            }
            currentCoroutineContext().ensureActive()
            if (result.awaitingClarification) {
                val question = result.assistantText.orEmpty()
                val stale = synchronized(this) { runner !== orchestrator }
                if (stale) return
                // Suspend Plan finish outside the synchronized critical section.
                actionTransparency?.onAgentTurnFinished(AgentTurnOutcome.NeedsInput)
                synchronized(this) {
                    if (runner !== orchestrator) return
                    val spokenQuestion = PlanNoticeSpeech.noticeThenQuestion(
                        actionTransparency?.consumeUserNotice(),
                        question,
                    )
                    emitSpeak(spokenQuestion, UTTERANCE_ASSIST)
                    _state.value = _state.value.copy(
                        busy = false,
                        awaitingConfirmation = false,
                        confirmationSummary = null,
                        awaitingClarification = true,
                        responseText = spokenQuestion,
                        statusLine = appContext.getString(
                            ru.vox.assistant.R.string.status_need_clarification,
                        ),
                        completedSeq = seq.incrementAndGet(),
                        lastTurnFailed = false,
                        lastTurnTools = result.toolsUsed,
                    )
                }
            } else if (result.awaitingConfirmation) {
                // Prefer the orchestrator's human-readable summary / prompt (no JSON / tool names).
                val summary = result.confirmationSummary
                    ?.takeIf { it.isNotBlank() }
                    ?: result.assistantText.orEmpty()
                val locale = ru.vox.assistant.i18n.VoxLocale.agentLocale(appContext)
                val prompt = result.assistantText
                    ?.takeIf { it.isNotBlank() }
                    ?: buildString {
                        append(
                            appContext.getString(
                                ru.vox.assistant.R.string.assist_confirm_prompt_prefix,
                            ),
                        )
                        append(
                            summary.ifBlank {
                                appContext.getString(
                                    ru.vox.assistant.R.string.assist_confirm_prompt_fallback,
                                )
                            },
                        )
                        append(ru.vox.core.agent.AgentUserCopy.confirmHintSuffix(locale))
                    }
                val stale = synchronized(this) { runner !== orchestrator }
                if (stale) return
                // NeedsInput: do not complete Plan / recipes / announce success.
                actionTransparency?.onAgentTurnFinished(AgentTurnOutcome.NeedsInput)
                synchronized(this) {
                    if (runner !== orchestrator) return
                    val spokenPrompt = PlanNoticeSpeech.noticeThenQuestion(
                        actionTransparency?.consumeUserNotice(),
                        prompt,
                    )
                    emitSpeak(spokenPrompt, UTTERANCE_CONFIRM)
                    _state.value = _state.value.copy(
                        busy = false,
                        awaitingConfirmation = true,
                        confirmationSummary = summary,
                        awaitingClarification = false,
                        responseText = summary,
                        statusLine = appContext.getString(
                            ru.vox.assistant.R.string.status_need_confirmation,
                        ),
                        completedSeq = seq.incrementAndGet(),
                        lastTurnFailed = false,
                        lastTurnTools = result.toolsUsed,
                    )
                }
            } else {
                val locale = ru.vox.assistant.i18n.VoxLocale.agentLocale(appContext)
                val modelReply = ru.vox.core.agent.AssistantMetaTags.strip(
                    result.error
                        ?: result.assistantText
                        ?: ru.vox.core.agent.AgentUserCopy.done(locale),
                )
                val handoff = VoiceCallHandoffSessionPolicy.effectsFor(result)
                val applyGoalGate = handoff.markCompleted &&
                    !handoff.suppressPostTurnTts &&
                    (!isPendingReply || resumePendingRun)
                val uncertainSend = actionTransparency?.hasUnconfirmedTelegramSend() == true
                val (rawReply, gatedCompleted) = if (uncertainSend &&
                    result.outcome == AgentTurnOutcome.Completed
                ) {
                    runtime.alarmContext.finishTask(null)
                    "Отправка в Telegram не подтверждена. Проверьте чат." to false
                } else if (applyGoalGate) {
                    runtime.applyAlarmGoalGate(
                        context = appContext,
                        toolsUsed = result.toolsUsed,
                        proposedReply = modelReply,
                        proposedMarkCompleted = handoff.markCompleted,
                        clockPackage = clockPackage,
                    )
                } else {
                    if (!isPendingReply || resumePendingRun) {
                        runtime.alarmContext.finishTask(null)
                    }
                    modelReply to handoff.markCompleted
                }
                val effectiveOutcome = when (val base = result.outcome) {
                    AgentTurnOutcome.Completed ->
                        if (gatedCompleted) AgentTurnOutcome.Completed else AgentTurnOutcome.Failed
                    AgentTurnOutcome.NeedsInput,
                    AgentTurnOutcome.Rejected,
                    AgentTurnOutcome.Failed,
                    AgentTurnOutcome.Stalled,
                    AgentTurnOutcome.Exhausted,
                    -> base
                }
                // Keep full technical context in history for the next ReAct turn / debugging;
                // speak and show a short human summary without ScreenFailureContext dumps.
                val spoken = ru.vox.core.agent.UserFacingSpeechSanitizer.forSpeech(rawReply)
                host.recordTurn(
                    role = ChatMemoryStore.ROLE_ASSISTANT,
                    text = rawReply,
                    toolSummary = result.toolSummary,
                    toolsUsed = result.toolsUsed,
                )
                if (!isPendingReply || resumePendingRun) {
                    autoFactExtractor?.scheduleAfterTurn(
                        userText = text,
                        assistantText = rawReply,
                    )
                    actionRecipeRecorder?.commitIfSuccessful(
                        turnSuccess = effectiveOutcome.allowsRecipePersist,
                    )
                }
                actionTransparency?.onAgentTurnFinished(effectiveOutcome)
                val planNotice = actionTransparency?.consumeUserNotice()
                val spokenWithNotice = PlanNoticeSpeech.answerThenNotice(spoken, planNotice)
                if (handoff.suppressPostTurnTts && effectiveOutcome is AgentTurnOutcome.Completed) {
                    // Dialer owns audio — stop step TTS and never start post-turn speak.
                    stopSpeaking()
                    VoxDebugLog.i(
                        TAG,
                        "voice-call handoff — skip TTS, complete plan, dismiss overlay",
                    )
                } else {
                    emitSpeak(spokenWithNotice, UTTERANCE_ASSIST)
                }
                _state.value = _state.value.copy(
                    busy = false,
                    awaitingConfirmation = false,
                    confirmationSummary = null,
                    awaitingClarification = false,
                    responseText = spokenWithNotice,
                    statusLine = appContext.getString(ru.vox.assistant.R.string.status_ok),
                    completedSeq = seq.incrementAndGet(),
                    lastTurnFailed = effectiveOutcome.reportsAsFailure,
                    lastTurnTools = result.toolsUsed,
                    dismissOverlaySeq = if (
                        handoff.dismissOverlay && effectiveOutcome is AgentTurnOutcome.Completed
                    ) {
                        seq.incrementAndGet()
                    } else {
                        _state.value.dismissOverlaySeq
                    },
                )
            }
        } catch (e: CancellationException) {
            // Auto-pause / user pause / session cancel — ensure Plan keeps the run.
            VoxDebugLog.i(TAG, "agent turn cancelled")
            actionRecipeRecorder?.markInterrupted()
            actionRecipeRecorder?.clear()
            actionTransparency?.interruptTurn(reason = "cancellation")
            actionTransparency?.consumeUserNotice()?.let { notice ->
                emitSpeak(PlanNoticeSpeech.answerThenNotice("", notice), UTTERANCE_ASSIST)
            }
            // Persist a short assistant marker so an unanswered user turn cannot
            // be re-fed to the LLM hours later (orphaned «Позвони моей жене» leak).
            if (recordedUserTurn) {
                recordCancelledAssistantMarker()
            }
            _state.value = _state.value.copy(busy = false)
            throw e
        } catch (e: Exception) {
            VoxDebugLog.e(TAG, "agent turn failed: ${e.message}")
            actionRecipeRecorder?.markInterrupted()
            actionRecipeRecorder?.clear()
            val locale = ru.vox.assistant.i18n.VoxLocale.agentLocale(appContext)
            val detail = e.message ?: e.javaClass.simpleName
            val err = ru.vox.core.agent.AgentUserCopy.errorWith(locale, detail)
            host.recordTurn(role = ChatMemoryStore.ROLE_ASSISTANT, text = err)
            actionTransparency?.onAgentTurnFinished(AgentTurnOutcome.Failed)
            val spokenErr = PlanNoticeSpeech.answerThenNotice(
                err,
                actionTransparency?.consumeUserNotice(),
            )
            emitSpeak(spokenErr, UTTERANCE_ASSIST)
            _state.value = _state.value.copy(
                busy = false,
                responseText = spokenErr,
                statusLine = appContext.getString(ru.vox.assistant.R.string.status_error),
                completedSeq = seq.incrementAndGet(),
                lastTurnFailed = true,
            )
        }
    }

    /**
     * Closes an interrupted user turn in [ChatMemoryStore] so orphaned commands
     * are not treated as open requests on the next seedHistory().
     */
    private suspend fun recordCancelledAssistantMarker() {
        val locale = ru.vox.assistant.i18n.VoxLocale.agentLocale(appContext)
        host.recordTurn(
            role = ChatMemoryStore.ROLE_ASSISTANT,
            text = ru.vox.core.agent.AgentUserCopy.cancelled(locale),
            toolSummary = "cancelled",
        )
    }

    private fun emitSpeak(text: String, utteranceId: String) {
        if (runtime.resources.closed) return
        if (text.isBlank()) return
        val sanitized = ru.vox.core.agent.UserFacingSpeechSanitizer.forSpeech(text)
        if (sanitized.isBlank()) return
        ttsFallbackJob?.cancel()
        val next = seq.incrementAndGet()
        _state.value = _state.value.copy(
            speakSeq = next,
            speakText = sanitized,
            speakUtteranceId = utteranceId,
            // Reset done marker so overlay waits for this utterance.
            speakDoneSeq = 0L,
        )
        if (ttsReady) {
            tts?.speak(sanitized, TextToSpeech.QUEUE_FLUSH, Bundle(), utteranceId)
        } else {
            // TTS may still be initializing; retry shortly, then fall back to "done".
            appScope.launch {
                kotlinx.coroutines.delay(400)
                if (_state.value.speakSeq != next) return@launch
                if (next <= _state.value.interruptedSpeakSeq) return@launch
                if (ttsReady) {
                    tts?.speak(sanitized, TextToSpeech.QUEUE_FLUSH, Bundle(), utteranceId)
                } else {
                    VoxDebugLog.w(TAG, "TTS not ready — fallback speakDone")
                    markSpeakDone(utteranceId)
                    return@launch
                }
            }
        }
        // Safe timeout if TTS never fires onDone (engine bug / disabled).
        // Never fire while TTS is still speaking — poll until idle or absolute max.
        ttsFallbackJob = appScope.launch {
            val timeout = PostTtsAutoListenPolicy.fallbackTimeoutMs(sanitized.length)
            kotlinx.coroutines.delay(timeout)
            var waited = timeout
            while (
                _state.value.speakSeq == next &&
                _state.value.speakDoneSeq < next &&
                next > _state.value.interruptedSpeakSeq &&
                isTtsSpeaking() &&
                waited < PostTtsAutoListenPolicy.TTS_DONE_FALLBACK_MAX_MS
            ) {
                kotlinx.coroutines.delay(PostTtsAutoListenPolicy.TTS_DONE_FALLBACK_SPEAKING_POLL_MS)
                waited += PostTtsAutoListenPolicy.TTS_DONE_FALLBACK_SPEAKING_POLL_MS
            }
            if (
                _state.value.speakSeq == next &&
                _state.value.speakDoneSeq < next &&
                next > _state.value.interruptedSpeakSeq &&
                !isTtsSpeaking()
            ) {
                VoxDebugLog.w(TAG, "TTS done fallback after ${waited}ms id=$utteranceId")
                markSpeakDone(utteranceId)
            } else if (
                _state.value.speakSeq == next &&
                _state.value.speakDoneSeq < next &&
                isTtsSpeaking()
            ) {
                VoxDebugLog.w(
                    TAG,
                    "TTS still speaking after ${waited}ms — skip fallback id=$utteranceId",
                )
            }
        }
    }

    companion object {
        private const val TAG = "AgentSession"
        const val UTTERANCE_ASSIST = "vox-assist"
        const val UTTERANCE_CONFIRM = "vox-confirm"
        const val UTTERANCE_STEP = "vox-step"
    }
}
