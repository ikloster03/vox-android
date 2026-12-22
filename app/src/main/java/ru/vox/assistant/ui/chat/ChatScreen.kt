package ru.vox.assistant.ui.chat

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import kotlinx.coroutines.launch
import ru.vox.assistant.R
import ru.vox.assistant.VoxApp
import ru.vox.assistant.data.ChatMemoryStore
import ru.vox.assistant.data.ChatTurn
import ru.vox.assistant.data.MemoryFact
import ru.vox.assistant.ui.assistant.AssistRuntime
import ru.vox.core.audio.SttListener

private val BubbleCornerLarge = 18.dp
private val BubbleCornerTail = 6.dp
private val HeaderShape = RoundedCornerShape(28.dp)
private val ComposerShape = RoundedCornerShape(28.dp)
private val DatePillShape = RoundedCornerShape(percent = 50)
private val StatusPillShape = RoundedCornerShape(16.dp)

@Composable
fun ChatScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val app = context.applicationContext as VoxApp
    val host = remember { AssistRuntime.host }
    val agentSession = remember { AssistRuntime.agentSession ?: app.agentSession }
    val memory = remember { app.chatMemoryStore }

    val turns by memory.messages.collectAsState()
    val facts by memory.facts.collectAsState()
    val agentState by agentSession.state.collectAsState()

    var input by remember { mutableStateOf("") }
    var memoryExpanded by remember { mutableStateOf(false) }
    var newFact by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var listening by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    val stt = remember(host) { host?.createStt(context) }
    val busy = agentState.busy
    val timeline = remember(turns) { ChatTimeline.buildItems(turns) }

    DisposableEffect(Unit) {
        onDispose {
            if (stt?.isListening == true) {
                stt.stopListening()
            }
            stt?.destroy()
            listening = false
        }
    }

    LaunchedEffect(timeline.size) {
        if (timeline.isNotEmpty()) {
            listState.animateScrollToItem(timeline.lastIndex)
        }
    }

    LaunchedEffect(agentState.busy, agentState.awaitingConfirmation, agentState.statusLine, listening) {
        if (listening) return@LaunchedEffect
        status = when {
            agentState.busy -> agentState.statusLine.ifBlank { "Думаю…" }
            agentState.awaitingConfirmation ->
                "Нужно подтверждение — скажите «подтверждаю» или «отмена»"
            else -> ""
        }
    }

    val headerStatus = when {
        listening -> status.ifBlank { "Слушаю…" }
        agentState.busy -> agentState.statusLine.ifBlank { "Думаю…" }
        agentState.awaitingConfirmation -> "Ожидает подтверждения"
        status.isNotBlank() -> status
        else -> "Готов"
    }

    val micLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            status = "Микрофон разрешён"
        } else {
            status = "Нет доступа к микрофону"
        }
    }

    fun hasMic(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    fun stopVoiceInputForTyping() {
        if (stt?.isListening == true) {
            runCatching { stt.stopListening() }
        }
        listening = false
        agentSession.stopSpeaking()
    }

    fun sendText(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || busy) return
        stopVoiceInputForTyping()
        if (AssistRuntime.host == null) {
            status = "Среда ассистента не инициализирована."
            return
        }
        agentSession.submit(trimmed)
    }

    fun startVoice() {
        val engine = stt ?: run {
            status = "STT недоступен"
            return
        }
        if (!hasMic()) {
            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        stopVoiceInputForTyping()
        listening = true
        status = "Слушаю…"
        scope.launch {
            engine.startListening(object : SttListener {
                override fun onPartialResult(text: String) {
                    status = text.ifBlank { "Слушаю…" }
                }

                override fun onFinalResult(text: String) {
                    listening = false
                    input = text
                    sendText(text)
                }

                override fun onError(message: String) {
                    listening = false
                    status = message
                }
            })
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        ChatHeaderCapsule(
            status = headerStatus,
            memoryExpanded = memoryExpanded,
            onToggleMemory = { memoryExpanded = !memoryExpanded },
        )

        if (memoryExpanded) {
            MemorySection(
                facts = facts,
                newFact = newFact,
                onNewFactChange = { newFact = it },
                onAdd = {
                    val text = newFact.trim()
                    if (text.isNotEmpty()) {
                        memory.addFact(text)
                        newFact = ""
                    }
                },
                onDelete = { memory.deleteFactById(it) },
                onClearChat = {
                    memory.clearChat()
                    status = "Чат очищен"
                },
            )
        }

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .semantics { contentDescription = "История чата" },
            contentPadding = PaddingValues(vertical = 4.dp),
        ) {
            if (turns.isEmpty()) {
                item(key = "empty") {
                    Text(
                        text = stringResource(R.string.chat_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = 8.dp, vertical = 12.dp),
                    )
                }
            }
            itemsIndexed(
                items = timeline,
                key = { _, item ->
                    when (item) {
                        is ChatTimeline.Item.DateSeparator -> "date-${item.dayKey}"
                        is ChatTimeline.Item.Message -> item.turn.id
                    }
                },
            ) { _, item ->
                when (item) {
                    is ChatTimeline.Item.DateSeparator -> {
                        DateSeparatorPill(
                            label = item.label,
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 8.dp),
                        )
                    }
                    is ChatTimeline.Item.Message -> {
                        val topPad = if (item.isFirstInGroup) 8.dp else 2.dp
                        ChatBubble(
                            turn = item.turn,
                            isLastInGroup = item.isLastInGroup,
                            modifier = Modifier.padding(top = topPad),
                        )
                    }
                }
            }
        }

        if (status.isNotBlank() && !listening && !agentState.busy) {
            StatusPill(
                text = status,
                modifier = Modifier
                    .align(Alignment.CenterHorizontally)
                    .semantics { contentDescription = "Статус чата: $status" },
            )
        }

        ChatComposer(
            value = input,
            onValueChange = {
                if (stt?.isListening == true || listening) {
                    stopVoiceInputForTyping()
                }
                input = it
            },
            enabled = !busy,
            listening = listening,
            onSend = {
                val text = input
                input = ""
                sendText(text)
            },
            onMic = { startVoice() },
        )
    }
}

@Composable
private fun ChatHeaderCapsule(
    status: String,
    memoryExpanded: Boolean,
    onToggleMemory: () -> Unit,
) {
    val title = stringResource(R.string.chat_title)
    Surface(
        shape = HeaderShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.96f),
        tonalElevation = 0.dp,
        shadowElevation = 2.dp,
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                contentDescription = "$title. $status"
            },
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(40.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary),
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.SmartToy,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onPrimary,
                    modifier = Modifier.size(22.dp),
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Vox",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = status,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }
            val memoryLabel = if (memoryExpanded) {
                stringResource(R.string.chat_memory_hide)
            } else {
                stringResource(R.string.chat_memory_show)
            }
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(CircleShape)
                    .clickable(onClick = onToggleMemory)
                    .semantics {
                        role = Role.Button
                        contentDescription = memoryLabel
                    },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Rounded.Memory,
                    contentDescription = null,
                    tint = if (memoryExpanded) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    },
                )
            }
        }
    }
}

@Composable
private fun DateSeparatorPill(
    label: String,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .clip(DatePillShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.85f))
                .padding(horizontal = 12.dp, vertical = 4.dp)
                .semantics { contentDescription = "Дата: $label" },
        )
    }
}

@Composable
private fun StatusPill(
    text: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurface,
        modifier = modifier
            .clip(StatusPillShape)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.9f))
            .padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

@Composable
private fun ChatBubble(
    turn: ChatTurn,
    isLastInGroup: Boolean,
    modifier: Modifier = Modifier,
) {
    val isUser = turn.role == ChatMemoryStore.ROLE_USER
    val label = if (isUser) "Вы" else "Vox"
    val time = ChatTimeline.formatTime(turn.timestamp)
    val shape = if (isUser) {
        RoundedCornerShape(
            topStart = BubbleCornerLarge,
            topEnd = BubbleCornerLarge,
            bottomStart = BubbleCornerLarge,
            bottomEnd = if (isLastInGroup) BubbleCornerTail else BubbleCornerLarge,
        )
    } else {
        RoundedCornerShape(
            topStart = BubbleCornerLarge,
            topEnd = BubbleCornerLarge,
            bottomStart = if (isLastInGroup) BubbleCornerTail else BubbleCornerLarge,
            bottomEnd = BubbleCornerLarge,
        )
    }
    val bubbleColor = if (isUser) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.surfaceContainerHigh
    }
    val textColor = if (isUser) {
        MaterialTheme.colorScheme.onPrimary
    } else {
        MaterialTheme.colorScheme.onSurface
    }
    val metaColor = if (isUser) {
        MaterialTheme.colorScheme.onPrimary.copy(alpha = 0.72f)
    } else {
        MaterialTheme.colorScheme.onSurfaceVariant
    }

    Row(
        modifier = modifier.fillMaxWidth(),
        horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth(0.84f)
                .clip(shape)
                .background(bubbleColor)
                .semantics(mergeDescendants = true) {
                    contentDescription = "$label: ${turn.text}. $time"
                }
                .padding(horizontal = 12.dp, vertical = 8.dp),
        ) {
            Text(
                text = turn.text,
                style = MaterialTheme.typography.bodyLarge,
                color = textColor,
            )
            if (!turn.toolSummary.isNullOrBlank()) {
                Text(
                    text = turn.toolSummary,
                    style = MaterialTheme.typography.bodySmall,
                    color = metaColor,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
            Text(
                text = time,
                style = MaterialTheme.typography.labelSmall,
                color = metaColor,
                modifier = Modifier
                    .align(Alignment.End)
                    .padding(top = 2.dp),
            )
        }
    }
}

@Composable
private fun ChatComposer(
    value: String,
    onValueChange: (String) -> Unit,
    enabled: Boolean,
    listening: Boolean,
    onSend: () -> Unit,
    onMic: () -> Unit,
) {
    val canSend = enabled && value.isNotBlank()
    val showSend = value.isNotBlank()
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.Bottom,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Surface(
            shape = ComposerShape,
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            modifier = Modifier
                .weight(1f)
                .defaultMinSize(minHeight = 48.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                if (value.isEmpty()) {
                    Text(
                        text = stringResource(R.string.chat_input_hint),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                BasicTextField(
                    value = value,
                    onValueChange = onValueChange,
                    enabled = enabled,
                    textStyle = MaterialTheme.typography.bodyLarge.copy(
                        color = MaterialTheme.colorScheme.onSurface,
                    ),
                    cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
                    maxLines = 5,
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            if (canSend) onSend()
                        },
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 24.dp)
                        .semantics { contentDescription = "Поле сообщения чата" },
                )
            }
        }

        val actionDescription = when {
            showSend -> "Отправить сообщение"
            listening -> "Идёт голосовой ввод"
            else -> "Голосовой ввод в чате"
        }
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(
                    if (enabled || listening) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.primary.copy(alpha = 0.4f)
                    },
                )
                .clickable(
                    enabled = if (showSend) canSend else enabled,
                    onClick = {
                        if (showSend) onSend() else onMic()
                    },
                )
                .semantics {
                    role = Role.Button
                    contentDescription = actionDescription
                },
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                imageVector = if (showSend) {
                    Icons.AutoMirrored.Rounded.Send
                } else {
                    Icons.Rounded.Mic
                },
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onPrimary,
                modifier = Modifier.size(22.dp),
            )
        }
    }
}

@Composable
private fun MemorySection(
    facts: List<MemoryFact>,
    newFact: String,
    onNewFactChange: (String) -> Unit,
    onAdd: () -> Unit,
    onDelete: (String) -> Unit,
    onClearChat: () -> Unit,
) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = "Секция памяти" },
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = stringResource(R.string.chat_memory_title),
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { heading() },
            )
            if (facts.isEmpty()) {
                Text(
                    text = stringResource(R.string.chat_memory_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            } else {
                facts.forEach { fact ->
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = fact.text,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f),
                        )
                        TextButton(
                            onClick = { onDelete(fact.id) },
                            modifier = Modifier.semantics {
                                contentDescription = "Удалить факт: ${fact.text}"
                            },
                        ) {
                            Text(stringResource(R.string.chat_memory_delete))
                        }
                    }
                }
            }
            OutlinedTextField(
                value = newFact,
                onValueChange = onNewFactChange,
                label = { Text(stringResource(R.string.chat_memory_add_hint)) },
                modifier = Modifier
                    .fillMaxWidth()
                    .semantics { contentDescription = "Поле нового факта памяти" },
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onAdd,
                    modifier = Modifier.semantics { contentDescription = "Добавить факт в память" },
                ) {
                    Text(stringResource(R.string.chat_memory_add))
                }
                OutlinedButton(
                    onClick = onClearChat,
                    modifier = Modifier.semantics { contentDescription = "Очистить чат" },
                ) {
                    Text(stringResource(R.string.chat_clear))
                }
            }
        }
    }
}
