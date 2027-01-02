package ru.vox.assistant.ui.assistant

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import kotlinx.coroutines.delay
import ru.vox.assistant.R
import ru.vox.core.debug.VoxDebugLog

private val ScrimColor = Color(0xCC000000)
private val SheetColor = Color(0xFF0B1C17)
private val MicPulse = Color(0xFF3DDC97)

enum class AssistUiPhase {
    NeedMicPermission,
    Listening,
    Thinking,
    Executing,
    Response,
    Confirmation,
}

@Composable
fun AssistantOverlayScreen(
    onDismiss: () -> Unit,
    onBindStopMedia: (((bargeIn: Boolean) -> Unit) -> Unit)? = null,
    /** When true (new assist session), stop TTS then start a single clean STT. */
    bargeInOnStart: Boolean = false,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val (runtime, restoring) = LocalOverlayHost.current
    val host = remember { runtime.host }
    val agentSession = remember { runtime.agentSession }
    val keyboardController = LocalSoftwareKeyboardController.current
    val textFieldFocus = remember { FocusRequester() }

    val agentState by (
        agentSession?.state
            ?: kotlinx.coroutines.flow.MutableStateFlow(AgentSessionController.State())
        ).collectAsState()

    var phase by remember { mutableStateOf(AssistUiPhase.Listening) }
    var partial by remember { mutableStateOf("") }
    var userPhrase by remember { mutableStateOf("") }
    var responseText by remember { mutableStateOf("") }
    var confirmationSummary by remember { mutableStateOf<String?>(null) }
    var statusLine by remember { mutableStateOf("") }
    var textMode by remember { mutableStateOf(false) }
    var typedCommand by remember { mutableStateOf("") }
    // Seed from current seq so a remount after a prior call-handoff does not instantly re-dismiss.
    var lastHandledDismissOverlaySeq by remember { mutableStateOf(agentState.dismissOverlaySeq) }

    val priorSpeech = remember { if (restoring) agentState.speakSeq else 0L }
    val stt = remember(host) { host?.createStt(context) }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    val voiceSession = remember(stt, scope, lifecycle) {
        OverlayVoiceSession(
            scope = scope,
            stt = stt,
            canListen = {
                !runtime.resources.closed &&
                    !textMode &&
                    lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED) &&
                    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
                    PackageManager.PERMISSION_GRANTED
            },
        )
    }
    // Mic-lifecycle flags live only in OverlayVoiceSession (single source of truth).
    val voiceFlags by voiceSession.flags.collectAsState()
    val stopMediaRef = remember { arrayOf<((Boolean) -> Unit)?>(null) }
    val bodyScroll = rememberScrollState()

    fun stopListeningIfNeeded(reason: String = "stop") {
        voiceSession.stopListeningIfNeeded(reason)
    }

    /** Entering text input must cancel STT and any pending voice-confirm re-listen. */
    fun stopVoiceInputForTyping() {
        voiceSession.onTypingStarted()
        agentSession?.stopSpeaking()
    }

    /**
     * Called from Activity onStop / onDestroy / finish / onNewIntent.
     * [bargeIn]=false (open_app background): stop STT only, keep TTS.
     * [bargeIn]=true (re-invoke / dismiss / listen-again prep): also stop TTS.
     * Must NOT cancel the application-scoped agent job.
     */
    fun stopOverlayMedia(bargeIn: Boolean) {
        stopListeningIfNeeded(reason = if (bargeIn) "dismiss-or-barge-in" else "overlay-onStop")
        if (bargeIn) {
            agentSession?.stopSpeaking()
            VoxDebugLog.i("Overlay", "barge-in: TTS stopped")
        }
    }
    stopMediaRef[0] = { bargeIn -> stopOverlayMedia(bargeIn) }

    fun submitAccepted(trimmed: String) {
        userPhrase = trimmed
        phase = AssistUiPhase.Executing
        statusLine = context.getString(R.string.assist_executing)
        agentSession?.submit(trimmed)
    }

    fun submitToAgent(text: String) {
        voiceSession.acceptAndStop(text)?.let(::submitAccepted)
    }

    fun submitTypedCommand() {
        val text = typedCommand.trim()
        if (text.isEmpty() || agentState.busy) return
        typedCommand = ""
        keyboardController?.hide()
        submitToAgent(text)
    }

    // Mirror application-scoped agent state into overlay UI (mic starts after TTS — see below).
    LaunchedEffect(
        agentState.completedSeq,
        agentState.busy,
        agentState.awaitingConfirmation,
        agentState.awaitingClarification,
    ) {
        if (agentState.busy) {
            voiceSession.onAgentBusy()
            phase = AssistUiPhase.Executing
            userPhrase = agentState.userPhrase.ifBlank { userPhrase }
            statusLine = agentState.statusLine.ifBlank {
                context.getString(R.string.assist_executing)
            }
            return@LaunchedEffect
        }
        if (agentState.awaitingConfirmation) {
            voiceSession.setAwaitingConfirmation(true)
            confirmationSummary = agentState.confirmationSummary
            phase = AssistUiPhase.Confirmation
            statusLine = OverlaySessionController.confirmationStatusHeader(
                context.getString(R.string.assist_confirm_title),
            )
            return@LaunchedEffect
        }
        if (agentState.awaitingClarification) {
            voiceSession.onConfirmationResolved()
            phase = AssistUiPhase.Response
            responseText = agentState.responseText
            statusLine = agentState.statusLine.ifBlank {
                context.getString(R.string.status_need_clarification)
            }
            return@LaunchedEffect
        }
        if (agentState.completedSeq > 0L && agentState.responseText.isNotBlank()) {
            voiceSession.onConfirmationResolved()
            phase = AssistUiPhase.Response
            responseText = agentState.responseText
            statusLine = OverlaySessionController.responseStatusHeader(
                context.getString(R.string.status_ok),
            )
        }
    }

    // Successful cellular call → dialer owns the UI; finish the sheet immediately.
    LaunchedEffect(agentState.dismissOverlaySeq) {
        val dismissSeq = agentState.dismissOverlaySeq
        if (dismissSeq <= 0L || dismissSeq == lastHandledDismissOverlaySeq) return@LaunchedEffect
        lastHandledDismissOverlaySeq = dismissSeq
        VoxDebugLog.i("Overlay", "dismiss requested seq=$dismissSeq (voice-call handoff)")
        onDismiss()
    }

    val overlaySttUi = object : OverlayVoiceSession.Ui {
        override fun onPartial(text: String, forConfirmation: Boolean) {
            partial = text
            statusLine = text.ifBlank {
                if (forConfirmation) {
                    context.getString(R.string.assist_confirm_listen)
                } else {
                    context.getString(R.string.assist_listening)
                }
            }
        }

        override fun onListeningStarted(forConfirmation: Boolean, fromAutoAfterTts: Boolean) {
            if (!forConfirmation) {
                val listening = OverlaySessionController.resetToListening(
                    context.getString(R.string.assist_listening),
                )
                phase = listening.phase
                partial = listening.partial
                userPhrase = listening.userPhrase
                if (!fromAutoAfterTts) {
                    responseText = listening.responseText
                    confirmationSummary = listening.confirmationSummary
                }
                statusLine = listening.statusLine
            } else {
                phase = AssistUiPhase.Confirmation
                statusLine = context.getString(R.string.assist_confirm_listen)
                partial = ""
            }
        }

        override fun onFinalAccepted(text: String) {
            submitAccepted(text)
        }

        override fun onDismissFromAutoListen() {
            onDismiss()
        }

        override fun onSttError(message: String, keepConfirmation: Boolean) {
            if (keepConfirmation) {
                statusLine = message
                return
            }
            phase = AssistUiPhase.Response
            responseText = message
            statusLine = OverlaySessionController.responseStatusHeader(
                context.getString(R.string.status_ok),
            )
        }

        override fun onBenignNoMatch() {
            // Session already cleared autoListenAfterTts.
        }
    }

    fun startListening(
        forConfirmation: Boolean = false,
        fromAutoAfterTts: Boolean = false,
        preDelayMs: Long = 0L,
    ) {
        val engine = stt
        if (engine == null) {
            phase = AssistUiPhase.Response
            responseText = context.getString(R.string.assist_stt_unavailable)
            statusLine = OverlaySessionController.responseStatusHeader(
                context.getString(R.string.status_ok),
            )
            return
        }
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            phase = AssistUiPhase.NeedMicPermission
            statusLine = context.getString(R.string.assist_mic_permission_title)
            return
        }
        voiceSession.startListening(
            forConfirmation = forConfirmation,
            fromAutoAfterTts = fromAutoAfterTts,
            ui = overlaySttUi,
            preDelayMs = preDelayMs,
        )
    }

    // Confirmation-only: start STT after confirmation TTS (+ short pause). Never after final reply.
    LaunchedEffect(
        agentState.speakDoneSeq,
        agentState.speakSeq,
        agentState.scenarioTurn,
        agentState.interruptedSpeakSeq,
        agentState.awaitingConfirmation,
        agentState.awaitingClarification,
        textMode,
        agentState.busy,
    ) {
        if (agentState.scenarioTurn || agentState.speakSeq <= priorSpeech) return@LaunchedEffect
        voiceSession.maybeAutoListenAfterTts(
            state = { agentSession?.state?.value ?: agentState },
            textMode = textMode,
            ui = overlaySttUi,
        )
    }

    DisposableEffect(Unit) {
        onBindStopMedia?.invoke { bargeIn -> stopMediaRef[0]?.invoke(bargeIn) }
        onDispose {
            stopListeningIfNeeded(reason = "overlay-dispose")
            runCatching { stt?.destroy() }
            VoxDebugLog.i("Overlay", "STT: destroy")
            onBindStopMedia?.invoke { }
        }
    }

    fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            phase = AssistUiPhase.Listening
            statusLine = context.getString(R.string.assist_listening)
            startListening()
        } else {
            phase = AssistUiPhase.NeedMicPermission
            statusLine = context.getString(R.string.assist_mic_permission_title)
        }
    }

    LaunchedEffect(Unit) {
        if (restoring || runtime.resources.closed) return@LaunchedEffect
        if (bargeInOnStart) {
            agentSession?.stopSpeaking()
            voiceSession.clearAutoListenAfterTts()
        }
        // Open assistant → one listen for the user task. Barge-in pause is owned by
        // OverlayVoiceSession.listenJob so onStop cancels it (no mic after close).
        if (hasMicPermission()) {
            startListening(
                forConfirmation = false,
                fromAutoAfterTts = false,
                preDelayMs = if (bargeInOnStart) {
                    PostTtsAutoListenPolicy.POST_BARGE_IN_PAUSE_MS
                } else {
                    0L
                },
            )
        } else {
            phase = AssistUiPhase.NeedMicPermission
            statusLine = context.getString(R.string.assist_mic_permission_title)
        }
    }

    LaunchedEffect(textMode) {
        if (textMode) {
            stopVoiceInputForTyping()
            // Wait a frame so the field is in the composition before requesting focus.
            delay(64)
            runCatching { textFieldFocus.requestFocus() }
        }
    }

    val busy = agentState.busy
    val confirmToken = stringResource(R.string.assist_confirm_token)
    val cancelToken = stringResource(R.string.assist_cancel_token)

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ScrimColor)
            .clickable(onClick = onDismiss)
            .semantics { contentDescription = context.getString(R.string.assist_a11y_scrim) },
    ) {
        // Inset the layout bounds first so fillMaxHeight is a fraction of the space
        // above the keyboard — not of the full screen with the field collapsed to 0 px.
        Box(
            modifier = Modifier
                .fillMaxSize()
                .windowInsetsPadding(
                    WindowInsets.ime
                        .union(WindowInsets.navigationBars)
                        .union(WindowInsets.statusBars),
                ),
        ) {
            Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .then(
                        if (textMode) {
                            Modifier.fillMaxHeight(0.92f)
                        } else {
                            Modifier.fillMaxHeight(0.78f)
                        },
                    )
                    .background(SheetColor, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                    .padding(horizontal = 20.dp, vertical = 12.dp)
                    .clickable(onClick = {})
                    .semantics {
                        contentDescription = context.getString(R.string.assist_a11y_panel)
                    },
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(
                        text = stringResource(R.string.app_name),
                        style = MaterialTheme.typography.headlineMedium,
                        color = MicPulse,
                        modifier = Modifier.semantics {
                            heading()
                            contentDescription = context.getString(R.string.assist_a11y_heading)
                        },
                    )
                    IconButton(
                        onClick = onDismiss,
                        modifier = Modifier.semantics {
                            contentDescription = context.getString(R.string.assist_a11y_close)
                        },
                    ) {
                        Text(
                            "✕",
                            color = Color(0xFFE7F6EF),
                            style = MaterialTheme.typography.titleLarge,
                        )
                    }
                }

                val fallbackStatus = when (phase) {
                    AssistUiPhase.Listening -> stringResource(R.string.assist_listening)
                    AssistUiPhase.Thinking -> stringResource(R.string.assist_thinking)
                    AssistUiPhase.Executing -> stringResource(R.string.assist_executing)
                    AssistUiPhase.NeedMicPermission -> stringResource(
                        R.string.assist_mic_permission_title,
                    )
                    AssistUiPhase.Confirmation -> stringResource(R.string.assist_confirm_title)
                    AssistUiPhase.Response -> stringResource(R.string.status_ok)
                }
                val displayedStatus = statusLine.ifBlank { fallbackStatus }
                Text(
                    text = displayedStatus,
                    style = MaterialTheme.typography.titleMedium,
                    color = Color(0xFFE7F6EF),
                    modifier = Modifier
                        .padding(bottom = 8.dp)
                        .semantics {
                            liveRegion = LiveRegionMode.Assertive
                            contentDescription = if (statusLine.isNotBlank()) {
                                context.getString(R.string.assist_a11y_status, statusLine)
                            } else {
                                displayedStatus.ifBlank {
                                    context.getString(R.string.assist_a11y_status_fallback)
                                }
                            }
                        },
                )

                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .verticalScroll(bodyScroll),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    when (phase) {
                        AssistUiPhase.NeedMicPermission -> {
                            Text(
                                text = stringResource(R.string.assist_mic_permission_body),
                                style = MaterialTheme.typography.bodyLarge,
                                color = Color(0xFFB7D7C8),
                            )
                            Button(
                                onClick = {
                                    permissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .semantics {
                                        contentDescription =
                                            context.getString(R.string.assist_a11y_mic_permission)
                                    },
                            ) {
                                Text(stringResource(R.string.assist_mic_permission_button))
                            }
                        }

                        AssistUiPhase.Listening -> {
                            // Hide the large mic pulse in text mode — frees space above the keyboard.
                            if (!textMode) {
                                PulsingMic()
                            }
                            if (partial.isNotBlank()) {
                                Text(
                                    text = partial,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = Color(0xFFE7F6EF),
                                    modifier = Modifier.semantics {
                                        liveRegion = LiveRegionMode.Polite
                                        contentDescription = context.getString(
                                            R.string.assist_a11y_partial,
                                            partial,
                                        )
                                    },
                                )
                            }
                        }

                        AssistUiPhase.Thinking, AssistUiPhase.Executing -> {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                            ) {
                                CircularProgressIndicator(
                                    modifier = Modifier.size(28.dp),
                                    color = MicPulse,
                                    strokeWidth = 3.dp,
                                )
                                Text(
                                    text = userPhrase,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = Color(0xFFE7F6EF),
                                )
                            }
                        }

                        AssistUiPhase.Confirmation -> {
                            Text(
                                text = confirmationSummary.orEmpty(),
                                style = MaterialTheme.typography.bodyLarge,
                                color = Color(0xFFE7F6EF),
                                modifier = Modifier.semantics {
                                    liveRegion = LiveRegionMode.Assertive
                                    contentDescription = context.getString(
                                        R.string.assist_a11y_confirm_needed,
                                        confirmationSummary.orEmpty(),
                                    )
                                },
                            )
                            if (partial.isNotBlank()) {
                                Text(
                                    text = partial,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = Color(0xFFB7D7C8),
                                )
                            }
                        }

                        AssistUiPhase.Response -> {
                            Text(
                                text = stringResource(R.string.assist_response),
                                style = MaterialTheme.typography.titleMedium,
                                color = MicPulse,
                                modifier = Modifier.semantics { heading() },
                            )
                            Text(
                                text = responseText,
                                style = MaterialTheme.typography.bodyLarge,
                                color = Color(0xFFE7F6EF),
                                modifier = Modifier.semantics {
                                    liveRegion = LiveRegionMode.Assertive
                                    contentDescription = context.getString(
                                        R.string.assist_a11y_response,
                                        responseText,
                                    )
                                },
                            )
                        }
                    }
                }

                if (textMode) {
                    // Priority block pinned above the keyboard: field + Send must stay visible.
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .heightIn(min = 132.dp)
                            .padding(top = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            TextButton(
                                onClick = {
                                    textMode = false
                                    keyboardController?.hide()
                                    when (phase) {
                                        AssistUiPhase.Confirmation -> {
                                            startListening(forConfirmation = true)
                                        }
                                        AssistUiPhase.Listening, AssistUiPhase.Response ->
                                            startListening()
                                        else -> Unit
                                    }
                                },
                                modifier = Modifier.semantics {
                                    contentDescription =
                                        context.getString(R.string.assist_a11y_back_to_voice)
                                },
                            ) {
                                Text(stringResource(R.string.assist_voice_toggle))
                            }
                            if (phase != AssistUiPhase.Response) {
                                TextButton(
                                    onClick = onDismiss,
                                    modifier = Modifier.semantics {
                                        contentDescription =
                                            context.getString(R.string.assist_a11y_close)
                                    },
                                ) {
                                    Text(stringResource(R.string.assist_close))
                                }
                            }
                        }

                        OutlinedTextField(
                            value = typedCommand,
                            onValueChange = {
                                if (stt?.isListening == true ||
                                    voiceFlags.awaitingVoiceConfirmation
                                ) {
                                    stopVoiceInputForTyping()
                                }
                                typedCommand = it
                            },
                            label = { Text(stringResource(R.string.assist_type_hint)) },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                            keyboardActions = KeyboardActions(onSend = { submitTypedCommand() }),
                            modifier = Modifier
                                .fillMaxWidth()
                                .focusRequester(textFieldFocus)
                                .semantics {
                                    contentDescription =
                                        context.getString(R.string.assist_a11y_text_field)
                                },
                        )

                        Button(
                            onClick = { submitTypedCommand() },
                            enabled = !busy && typedCommand.isNotBlank(),
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics {
                                    contentDescription =
                                        context.getString(R.string.assist_a11y_send_text)
                                },
                        ) {
                            Text(stringResource(R.string.assist_send_text))
                        }
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        when (phase) {
                            AssistUiPhase.Confirmation -> {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = {
                                            voiceSession.setAwaitingConfirmation(false)
                                            submitToAgent(confirmToken)
                                        },
                                        enabled = !busy,
                                        modifier = Modifier.semantics {
                                            contentDescription =
                                                context.getString(
                                                    R.string.assist_a11y_confirm_action,
                                                )
                                        },
                                    ) {
                                        Text(stringResource(R.string.assist_confirm))
                                    }
                                    OutlinedButton(
                                        onClick = {
                                            voiceSession.setAwaitingConfirmation(false)
                                            submitToAgent(cancelToken)
                                        },
                                        enabled = !busy,
                                        modifier = Modifier.semantics {
                                            contentDescription =
                                                context.getString(
                                                    R.string.assist_a11y_cancel_action,
                                                )
                                        },
                                    ) {
                                        Text(stringResource(R.string.assist_cancel))
                                    }
                                }
                            }
                            AssistUiPhase.Response -> {
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    Button(
                                        onClick = {
                                            stopOverlayMedia(bargeIn = true)
                                            // Delay must live under OverlayVoiceSession.listenJob —
                                            // rememberCoroutineScope survives onStop and could reopen
                                            // the mic after close if the delay finished mid-stop.
                                            startListening(
                                                forConfirmation = false,
                                                fromAutoAfterTts = false,
                                                preDelayMs =
                                                PostTtsAutoListenPolicy.POST_BARGE_IN_PAUSE_MS,
                                            )
                                        },
                                        modifier = Modifier.semantics {
                                            contentDescription =
                                                context.getString(R.string.assist_a11y_listen_again)
                                        },
                                    ) {
                                        Text(stringResource(R.string.assist_listen_again))
                                    }
                                    OutlinedButton(
                                        onClick = onDismiss,
                                        modifier = Modifier.semantics {
                                            contentDescription =
                                                context.getString(R.string.assist_a11y_close)
                                        },
                                    ) {
                                        Text(stringResource(R.string.assist_close))
                                    }
                                }
                            }
                            else -> Unit
                        }

                        TextButton(
                            onClick = {
                                stopVoiceInputForTyping()
                                textMode = true
                            },
                            modifier = Modifier.semantics {
                                contentDescription =
                                    context.getString(R.string.assist_a11y_type_toggle)
                            },
                        ) {
                            Text(stringResource(R.string.assist_type_toggle))
                        }

                        if (phase != AssistUiPhase.Response) {
                            OutlinedButton(
                                onClick = onDismiss,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .semantics {
                                        contentDescription =
                                            context.getString(R.string.assist_a11y_close)
                                    },
                            ) {
                                Text(stringResource(R.string.assist_close))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun PulsingMic() {
    val transition = rememberInfiniteTransition(label = "micPulse")
    val scale by transition.animateFloat(
        initialValue = 0.9f,
        targetValue = 1.15f,
        animationSpec = infiniteRepeatable(
            animation = tween(700),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "micScale",
    )
    val listeningIndicatorA11y = stringResource(R.string.assist_a11y_listening_indicator)
    Box(
        modifier = Modifier
            .size(72.dp)
            .scale(scale)
            .background(MicPulse.copy(alpha = 0.25f), CircleShape)
            .semantics {
                contentDescription = listeningIndicatorA11y
            },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .background(MicPulse, CircleShape),
        )
    }
}
