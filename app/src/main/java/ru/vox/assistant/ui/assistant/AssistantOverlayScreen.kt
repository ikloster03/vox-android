package ru.vox.assistant.ui.assistant

import android.Manifest
import android.content.pm.PackageManager
import android.speech.tts.TextToSpeech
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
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
import kotlinx.coroutines.launch
import ru.vox.assistant.R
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

    var tts by remember { mutableStateOf<TextToSpeech?>(null) }
    val stt = remember(host) { host?.createStt(context) }
    val orchestrator = remember(host) { host?.createOrchestrator(context) }
    var agentJob by remember { mutableStateOf<Job?>(null) }
    val stopMediaRef = remember { arrayOf<(() -> Unit)?>(null) }

    fun stopMedia() {
        runCatching { stt?.stopListening() }
        runCatching { tts?.stop() }
        agentJob?.cancel()
        agentJob = null
        busy = false
    }
    stopMediaRef[0] = { stopMedia() }

    DisposableEffect(Unit) {
        var engine: TextToSpeech? = null
        engine = TextToSpeech(context) { code ->
            if (code == TextToSpeech.SUCCESS) {
                engine?.language = Locale("ru", "RU")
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

    fun speak(text: String) {
        if (text.isBlank()) return
        tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "vox-assist")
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
        } else {
            phase = AssistUiPhase.NeedMicPermission
            statusLine = context.getString(R.string.assist_mic_permission_title)
        }
    }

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
        val result = runCatching {
            agent.handleUserText(text, screenJson = runtime.currentScreenJson())
        }.getOrElse {
            busy = false
            phase = AssistUiPhase.Response
            responseText = "Ошибка: ${it.message}"
            statusLine = OverlaySessionController.responseStatusHeader(
                context.getString(R.string.status_ok),
            )
            speak(responseText)
            return
        }
        busy = false
        if (result.awaitingConfirmation) {
            phase = AssistUiPhase.Confirmation
            confirmationSummary = result.confirmationSummary ?: result.assistantText
            statusLine = OverlaySessionController.confirmationStatusHeader(
                context.getString(R.string.assist_confirm_title),
            )
            speak(confirmationSummary.orEmpty())
        } else {
            phase = AssistUiPhase.Response
            responseText = result.error
                ?: result.assistantText
                ?: result.toolOutputs.joinToString("\n").ifBlank { "Готово." }
            statusLine = OverlaySessionController.responseStatusHeader(
                context.getString(R.string.status_ok),
            )
            speak(responseText)
        }
    }

    fun startListening() {
        val engine = stt
        if (engine == null) {
            phase = AssistUiPhase.Response
            responseText = "Распознавание речи недоступно."
            statusLine = OverlaySessionController.responseStatusHeader(
                context.getString(R.string.status_ok),
            )
            return
        }
        if (!hasMicPermission()) {
            phase = AssistUiPhase.NeedMicPermission
            statusLine = context.getString(R.string.assist_mic_permission_title)
            return
        }
        stopMedia()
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
        scope.launch {
            engine.startListening(object : SttListener {
                override fun onPartialResult(text: String) {
                    partial = text
                    statusLine = text.ifBlank { context.getString(R.string.assist_listening) }
                }

                override fun onFinalResult(text: String) {
                    partial = text
                    agentJob = scope.launch { runAgent(text.trim()) }
                }

                override fun onError(message: String) {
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
                .background(SheetColor, RoundedCornerShape(topStart = 24.dp, topEnd = 24.dp))
                .navigationBarsPadding()
                .padding(horizontal = 20.dp, vertical = 16.dp)
                .clickable(onClick = {})
                .semantics { contentDescription = "Панель цифрового ассистента Vox" },
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
                text = "Vox",
                style = MaterialTheme.typography.headlineMedium,
                color = MicPulse,
                modifier = Modifier.semantics { heading(); contentDescription = "Ассистент Vox" },
            )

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
                style = MaterialTheme.typography.titleLarge,
                color = Color(0xFFE7F6EF),
                modifier = Modifier.semantics {
                    liveRegion = LiveRegionMode.Assertive
                    contentDescription = statusLine.ifBlank { "Состояние ассистента" }
                },
            )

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
                            contentDescription = "Требуется подтверждение: ${confirmationSummary.orEmpty()}"
                        },
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                agentJob = scope.launch { runAgent("да") }
                            },
                            enabled = !busy,
                            modifier = Modifier.semantics { contentDescription = "Подтвердить действие" },
                        ) {
                            Text(stringResource(R.string.assist_confirm))
                        }
                        OutlinedButton(
                            onClick = {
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
                    Text(
                        text = stringResource(R.string.assist_response),
                        style = MaterialTheme.typography.titleMedium,
                        color = MicPulse,
                        modifier = Modifier.semantics { heading() },
                    )
                    Text(
                        text = responseText,
                        style = MaterialTheme.typography.headlineMedium,
                        color = Color(0xFFE7F6EF),
                        modifier = Modifier.semantics {
                            liveRegion = LiveRegionMode.Assertive
                            contentDescription = "Ответ ассистента: $responseText"
                        },
                    )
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
                OutlinedTextField(
                    value = typedCommand,
                    onValueChange = { typedCommand = it },
                    label = { Text(stringResource(R.string.assist_type_hint)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = "Поле текстовой команды ассистента" },
                )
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
