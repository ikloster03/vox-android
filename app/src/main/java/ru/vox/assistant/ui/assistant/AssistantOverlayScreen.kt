package ru.vox.assistant.ui.assistant

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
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
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import java.util.Locale
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import ru.vox.assistant.R
import ru.vox.core.agent.VoiceConfirmationMatcher
import ru.vox.core.audio.AndroidSpeechRecognizerSttEngine
import ru.vox.core.audio.SttListener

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
    onBindStopMedia: ((() -> Unit) -> Unit)? = null,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val host = remember { AssistRuntime.host }

    var phase by remember { mutableStateOf(AssistUiPhase.Listening) }
    var partial by remember { mutableStateOf("") }
    var userPhrase by remember { mutableStateOf("") }
    var responseText by remember { mutableStateOf("") }
    var confirmationSummary by remember { mutableStateOf<String?>(null) }
    var statusLine by remember { mutableStateOf("") }
    var textMode by remember { mutableStateOf(false) }
    var typedCommand by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var awaitingVoiceConfirmation by remember { mutableStateOf(false) }

    var tts by remember { mutableStateOf<TextToSpeech?>(null) }
    val stt = remember(host) { host?.createStt(context) }
    val orchestrator = remember(host) { host?.createOrchestrator(context) }
    var agentJob by remember { mutableStateOf<Job?>(null) }
    val stopMediaRef = remember { arrayOf<(() -> Unit)?>(null) }
    val bodyScroll = rememberScrollState()

    // Mutable refs so nested listeners can call latest implementations.
    val runAgentRef = remember { arrayOf<suspend (String) -> Unit>({}) }
    val startListeningRef = remember { arrayOf<(Boolean) -> Unit>({}) }
    val speakConfirmRef = remember { arrayOf<(String) -> Unit>({}) }

    fun stopMedia() {
        runCatching { stt?.stopListening() }
        runCatching { tts?.stop() }
        agentJob?.cancel()
        agentJob = null
        busy = false
    }
    stopMediaRef[0] = { stopMedia() }

    fun speak(text: String, utteranceId: String = "vox-assist") {
        if (text.isBlank()) return
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, Bundle(), utteranceId)
    }

    fun speakConfirmationPrompt(summary: String) {
        val prompt = buildString {
            append("Подтвердите действие: ")
            append(summary.ifBlank { "чувствительная операция" })
            append(". Скажите «подтверждаю» или «отмена».")
        }
        confirmationSummary = summary.ifBlank { confirmationSummary }
        statusLine = OverlaySessionController.confirmationStatusHeader(
            context.getString(R.string.assist_confirm_title),
        )
        phase = AssistUiPhase.Confirmation
        awaitingVoiceConfirmation = true
        speak(prompt, utteranceId = "vox-confirm")
    }
    speakConfirmRef[0] = { speakConfirmationPrompt(it) }

    suspend fun runAgent(text: String) {
        val runtime = host
        val agent = orchestrator
        if (runtime == null || agent == null) {
            phase = AssistUiPhase.Response
            responseText = "Среда ассистента не инициализирована."
            statusLine = OverlaySessionController.responseStatusHeader(
                context.getString(R.string.status_ok),
            )
            speak(responseText)
            return
        }
        busy = true
        userPhrase = text
        phase = AssistUiPhase.Thinking
        statusLine = context.getString(R.string.assist_thinking)
        phase = AssistUiPhase.Executing
        statusLine = context.getString(R.string.assist_executing)

        val history = runtime.seedHistory()
        val isConfirmToken =
            VoiceConfirmationMatcher.match(text) != VoiceConfirmationMatcher.Result.UNKNOWN
        if (!isConfirmToken) {
            runtime.recordTurn(role = "user", text = text)
        }

        val result = runCatching {
            agent.handleUserText(text, screenJson = runtime.currentScreenJson(), history = history)
        }.getOrElse {
            busy = false
            phase = AssistUiPhase.Response
            responseText = "Ошибка: ${it.message}"
            statusLine = OverlaySessionController.responseStatusHeader(
                context.getString(R.string.status_ok),
            )
            runtime.recordTurn(role = "assistant", text = responseText)
            speak(responseText)
            return
        }
        busy = false
        if (result.awaitingConfirmation) {
            val summary = result.confirmationSummary ?: result.assistantText.orEmpty()
            confirmationSummary = summary
            speakConfirmationPrompt(summary)
        } else {
            awaitingVoiceConfirmation = false
            phase = AssistUiPhase.Response
            responseText = result.error
                ?: result.assistantText
                ?: "Готово."
            statusLine = OverlaySessionController.responseStatusHeader(
                context.getString(R.string.status_ok),
            )
            runtime.recordTurn(
                role = "assistant",
                text = responseText,
                toolSummary = result.toolSummary,
            )
            speak(responseText)
        }
    }
    runAgentRef[0] = { runAgent(it) }

    fun startListening(forConfirmation: Boolean = false) {
        val engine = stt
        if (engine == null) {
            phase = AssistUiPhase.Response
            responseText = "Распознавание речи недоступно."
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
        runCatching { stt?.stopListening() }
        awaitingVoiceConfirmation = forConfirmation
        if (!forConfirmation) {
            val listening = OverlaySessionController.resetToListening(
                context.getString(R.string.assist_listening),
            )
            phase = listening.phase
            partial = listening.partial
            userPhrase = listening.userPhrase
            responseText = listening.responseText
            confirmationSummary = listening.confirmationSummary
            statusLine = listening.statusLine
            busy = listening.busy
        } else {
            phase = AssistUiPhase.Confirmation
            statusLine = context.getString(R.string.assist_confirm_listen)
            partial = ""
        }
        scope.launch {
            delay(AndroidSpeechRecognizerSttEngine.RESTART_DELAY_MS)
            engine.startListening(object : SttListener {
                override fun onPartialResult(text: String) {
                    partial = text
                    statusLine = text.ifBlank {
                        if (forConfirmation) {
                            context.getString(R.string.assist_confirm_listen)
                        } else {
                            context.getString(R.string.assist_listening)
                        }
                    }
                }

                override fun onFinalResult(text: String) {
                    partial = text
                    val trimmed = text.trim()
                    if (forConfirmation || awaitingVoiceConfirmation) {
                        when (VoiceConfirmationMatcher.match(trimmed)) {
                            VoiceConfirmationMatcher.Result.CONFIRM -> {
                                awaitingVoiceConfirmation = false
                                agentJob = scope.launch { runAgentRef[0]("подтверждаю") }
                            }
                            VoiceConfirmationMatcher.Result.CANCEL -> {
                                awaitingVoiceConfirmation = false
                                agentJob = scope.launch { runAgentRef[0]("отмена") }
                            }
                            VoiceConfirmationMatcher.Result.UNKNOWN -> {
                                statusLine = context.getString(R.string.assist_confirm_again)
                                speakConfirmRef[0](confirmationSummary.orEmpty())
                            }
                        }
                    } else {
                        agentJob = scope.launch { runAgentRef[0](trimmed) }
                    }
                }

                override fun onError(message: String) {
                    if (forConfirmation || awaitingVoiceConfirmation) {
                        statusLine = message
                        return
                    }
                    phase = AssistUiPhase.Response
                    responseText = message
                    statusLine = OverlaySessionController.responseStatusHeader(
                        context.getString(R.string.status_ok),
                    )
                    busy = false
                }
            })
        }
    }
    startListeningRef[0] = { startListening(it) }

    DisposableEffect(Unit) {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context) { code ->
            if (code == TextToSpeech.SUCCESS) {
                engine?.language = Locale("ru", "RU")
                engine?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                    override fun onStart(utteranceId: String?) = Unit
                    override fun onDone(utteranceId: String?) {
                        if (utteranceId == "vox-confirm") {
                            scope.launch { startListeningRef[0](true) }
                        }
                    }
                    @Deprecated("Deprecated in Java")
                    override fun onError(utteranceId: String?) = Unit
                })
            }
        }
        tts = engine
        onBindStopMedia?.invoke { stopMediaRef[0]?.invoke() }
        onDispose {
            runCatching { stt?.stopListening() }
            runCatching { engine?.stop() }
            agentJob?.cancel()
            stt?.destroy()
            engine?.shutdown()
            tts = null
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
        if (hasMicPermission()) {
            startListening()
        } else {
            phase = AssistUiPhase.NeedMicPermission
            statusLine = context.getString(R.string.assist_mic_permission_title)
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(ScrimColor)
            .clickable(onClick = onDismiss)
            .semantics { contentDescription = "Затемнение. Двойное нажатие закрывает ассистента" },
    ) {
        Column(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .fillMaxHeight(0.78f)
                .statusBarsPadding()
                .navigationBarsPadding()
                .imePadding()
                .background(SheetColor, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .padding(horizontal = 20.dp, vertical = 12.dp)
                .clickable(onClick = {})
                .semantics { contentDescription = "Панель цифрового ассистента Vox" },
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = "Vox",
                    style = MaterialTheme.typography.headlineMedium,
                    color = MicPulse,
                    modifier = Modifier.semantics { heading(); contentDescription = "Ассистент Vox" },
                )
                IconButton(
                    onClick = onDismiss,
                    modifier = Modifier.semantics { contentDescription = "Закрыть ассистента" },
                ) {
                    Text("✕", color = Color(0xFFE7F6EF), style = MaterialTheme.typography.titleLarge)
                }
            }

            Text(
                text = statusLine.ifBlank {
                    when (phase) {
                        AssistUiPhase.Listening -> stringResource(R.string.assist_listening)
                        AssistUiPhase.Thinking -> stringResource(R.string.assist_thinking)
                        AssistUiPhase.Executing -> stringResource(R.string.assist_executing)
                        AssistUiPhase.NeedMicPermission -> stringResource(R.string.assist_mic_permission_title)
                        AssistUiPhase.Confirmation -> stringResource(R.string.assist_confirm_title)
                        AssistUiPhase.Response -> stringResource(R.string.status_ok)
                    }
                },
                style = MaterialTheme.typography.titleMedium,
                color = Color(0xFFE7F6EF),
                modifier = Modifier
                    .padding(bottom = 8.dp)
                    .semantics {
                        liveRegion = LiveRegionMode.Assertive
                        contentDescription = statusLine.ifBlank { "Состояние ассистента" }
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
                            onClick = { permissionLauncher.launch(Manifest.permission.RECORD_AUDIO) },
                            modifier = Modifier
                                .fillMaxWidth()
                                .semantics { contentDescription = "Запросить разрешение микрофона" },
                        ) {
                            Text(stringResource(R.string.assist_mic_permission_button))
                        }
                    }

                    AssistUiPhase.Listening -> {
                        PulsingMic()
                        if (partial.isNotBlank()) {
                            Text(
                                text = partial,
                                style = MaterialTheme.typography.bodyLarge,
                                color = Color(0xFFE7F6EF),
                                modifier = Modifier.semantics {
                                    liveRegion = LiveRegionMode.Polite
                                    contentDescription = "Частичная расшифровка: $partial"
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
                                contentDescription =
                                    "Требуется подтверждение: ${confirmationSummary.orEmpty()}"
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
                                contentDescription = "Ответ ассистента: $responseText"
                            },
                        )
                    }
                }

                if (textMode) {
                    OutlinedTextField(
                        value = typedCommand,
                        onValueChange = { typedCommand = it },
                        label = { Text(stringResource(R.string.assist_type_hint)) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { contentDescription = "Поле текстовой команды ассистента" },
                    )
                }
            }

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
                                    awaitingVoiceConfirmation = false
                                    agentJob = scope.launch { runAgent("подтверждаю") }
                                },
                                enabled = !busy,
                                modifier = Modifier.semantics { contentDescription = "Подтвердить действие" },
                            ) {
                                Text(stringResource(R.string.assist_confirm))
                            }
                            OutlinedButton(
                                onClick = {
                                    awaitingVoiceConfirmation = false
                                    agentJob = scope.launch { runAgent("отмена") }
                                },
                                enabled = !busy,
                                modifier = Modifier.semantics { contentDescription = "Отменить действие" },
                            ) {
                                Text(stringResource(R.string.assist_cancel))
                            }
                        }
                    }
                    AssistUiPhase.Response -> {
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Button(
                                onClick = {
                                    stopMedia()
                                    startListening()
                                },
                                modifier = Modifier.semantics { contentDescription = "Слушать снова" },
                            ) {
                                Text(stringResource(R.string.assist_listen_again))
                            }
                            OutlinedButton(
                                onClick = onDismiss,
                                modifier = Modifier.semantics { contentDescription = "Закрыть ассистента" },
                            ) {
                                Text(stringResource(R.string.assist_close))
                            }
                        }
                    }
                    else -> Unit
                }

                TextButton(
                    onClick = { textMode = !textMode },
                    modifier = Modifier.semantics {
                        contentDescription = if (textMode) {
                            "Скрыть ввод текстом"
                        } else {
                            "Ввести команду текстом"
                        }
                    },
                ) {
                    Text(stringResource(R.string.assist_type_toggle))
                }

                if (textMode) {
                    Button(
                        onClick = {
                            val text = typedCommand.trim()
                            if (text.isEmpty() || busy) return@Button
                            stopMedia()
                            agentJob = scope.launch { runAgent(text) }
                        },
                        enabled = !busy && typedCommand.isNotBlank(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { contentDescription = "Отправить текстовую команду" },
                    ) {
                        Text(stringResource(R.string.assist_send_text))
                    }
                }

                if (phase != AssistUiPhase.Response) {
                    OutlinedButton(
                        onClick = onDismiss,
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { contentDescription = "Закрыть ассистента" },
                    ) {
                        Text(stringResource(R.string.assist_close))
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
    Box(
        modifier = Modifier
            .size(72.dp)
            .scale(scale)
            .background(MicPulse.copy(alpha = 0.25f), CircleShape)
            .semantics { contentDescription = "Индикатор прослушивания" },
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .background(MicPulse, CircleShape),
        )
    }
}
