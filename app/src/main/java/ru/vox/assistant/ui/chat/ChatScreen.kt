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
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.SmartToy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.platform.LocalLifecycleOwner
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
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import java.util.Locale
import kotlinx.coroutines.launch
import ru.vox.assistant.R
import ru.vox.assistant.VoxApp
import ru.vox.assistant.data.ChatMemoryStore
import ru.vox.assistant.data.ChatTurn
import ru.vox.assistant.ui.assistant.AssistRuntime
import ru.vox.assistant.ui.assistant.SttListenGate
import ru.vox.assistant.ui.common.storageReady
import ru.vox.assistant.ui.navigation.AssistantMenu
import ru.vox.assistant.ui.navigation.AssistantMenuAction
import ru.vox.core.audio.SttListener
import ru.vox.core.debug.VoxDebugLog

private const val TAG = "ChatScreen"

private val BubbleCornerLarge = 18.dp
private val BubbleCornerTail = 6.dp
private val HeaderShape = RoundedCornerShape(28.dp)
private val ComposerShape = RoundedCornerShape(28.dp)
private val DatePillShape = RoundedCornerShape(percent = 50)
private val StatusPillShape = RoundedCornerShape(16.dp)

@Suppress("LongMethod", "CyclomaticComplexMethod")
@Composable
fun ChatScreen(onOpenMemory: () -> Unit = {}, onOpenPlan: () -> Unit = {}) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val app = context.applicationContext as VoxApp
    val host = remember { AssistRuntime.host }
    val agentSession = remember { AssistRuntime.agentSession ?: app.agentSession }
    val memory = remember { app.chatMemoryStore }
    if (!storageReady(memory.loadState, memory::load)) return

    val turns by memory.messages.collectAsState()
    val agentState by agentSession.state.collectAsState()

    var input by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    var listening by remember { mutableStateOf(false) }
    var pendingClearChat by remember { mutableStateOf(false) }
    val listState = rememberLazyListState()

    val stt = remember(host) { host?.createStt(context) }
    val listenGate = remember { SttListenGate() }
    val busy = agentState.busy
    val locale = Locale.getDefault()
    val todayLabel = stringResource(R.string.chat_day_today)
    val yesterdayLabel = stringResource(R.string.chat_day_yesterday)
    val timeline = remember(turns, locale, todayLabel, yesterdayLabel) {
        ChatTimeline.buildItems(
            turns = turns,
            locale = locale,
            todayLabel = todayLabel,
            yesterdayLabel = yesterdayLabel,
        )
    }

    fun releaseMic(reason: String) {
        listenGate.invalidate(reason)
        listening = false
        if (stt != null) {
            runCatching { stt.stopListening() }
            VoxDebugLog.i(TAG, "STT: stop reason=$reason")
        }
    }

    DisposableEffect(lifecycleOwner, stt) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) {
                releaseMic(reason = "chat-${event.name.lowercase()}")
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose {
            lifecycleOwner.lifecycle.removeObserver(observer)
            releaseMic(reason = "chat-dispose")
            runCatching { stt?.destroy() }
            VoxDebugLog.i(TAG, "STT: destroy")
        }
    }

    LaunchedEffect(timeline.size) {
        if (timeline.isNotEmpty()) {
            listState.animateScrollToItem(timeline.lastIndex)
        }
    }

    LaunchedEffect(
        agentState.busy,
        agentState.awaitingConfirmation,
        agentState.awaitingClarification,
        agentState.statusLine,
        listening,
    ) {
        if (listening) return@LaunchedEffect
        status = when {
            agentState.busy -> agentState.statusLine.ifBlank {
                context.getString(R.string.chat_status_thinking)
            }
            agentState.awaitingConfirmation ->
                context.getString(R.string.chat_status_need_confirmation)
            agentState.awaitingClarification ->
                context.getString(R.string.chat_status_need_clarification)
            else -> ""
        }
    }

    val listeningStatus = stringResource(R.string.chat_status_listening)
    val thinkingStatus = stringResource(R.string.chat_status_thinking)
    val awaitingStatus = stringResource(R.string.chat_status_awaiting_confirmation)
    val awaitingClarificationStatus = stringResource(R.string.chat_status_awaiting_clarification)
    val readyStatus = stringResource(R.string.chat_status_ready)
    val headerStatus = when {
        listening -> status.ifBlank { listeningStatus }
        agentState.busy -> agentState.statusLine.ifBlank { thinkingStatus }
        agentState.awaitingConfirmation -> awaitingStatus
        agentState.awaitingClarification -> awaitingClarificationStatus
        status.isNotBlank() -> status
        else -> readyStatus
    }

    val micLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) {
            status = context.getString(R.string.chat_mic_granted)
        } else {
            status = context.getString(R.string.chat_mic_denied)
        }
    }

    fun hasMic(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    fun stopVoiceInputForTyping() {
        releaseMic(reason = "typing")
        agentSession.stopSpeaking()
    }

    fun sendText(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || busy) return
        // Phrase accepted → mic off immediately; never listen during/after the turn.
        releaseMic(reason = "phrase-accepted")
        agentSession.stopSpeaking()
        if (AssistRuntime.host == null) {
            status = context.getString(R.string.chat_runtime_missing)
            return
        }
        agentSession.submit(trimmed)
    }

    fun startVoice() {
        val engine = stt ?: run {
            status = context.getString(R.string.chat_stt_unavailable)
            return
        }
        if (!hasMic()) {
            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
            return
        }
        stopVoiceInputForTyping()
        val listenToken = listenGate.begin(reason = "chat-mic")
        listening = true
        status = context.getString(R.string.chat_status_listening)
        scope.launch {
            if (!listenGate.shouldAccept(listenToken)) return@launch
            engine.startListening(object : SttListener {
                override fun onPartialResult(text: String) {
                    if (!listenGate.shouldAccept(listenToken)) {
                        VoxDebugLog.d(TAG, "STT: drop late result kind=partial")
                        return
                    }
                    status = text.ifBlank { context.getString(R.string.chat_status_listening) }
                }

                override fun onFinalResult(text: String) {
                    if (!listenGate.shouldAccept(listenToken)) {
                        VoxDebugLog.d(TAG, "STT: drop late result kind=final")
                        return
                    }
                    listening = false
                    input = text
                    sendText(text)
                }

                override fun onError(message: String) {
                    if (!listenGate.shouldAccept(listenToken)) {
                        VoxDebugLog.d(TAG, "STT: drop late result kind=error")
                        return
                    }
                    releaseMic(reason = "stt-error")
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
        verticalArrangement = Arrangement.spacedBy(ChatLayoutMetrics.COMPOSER_GAP_DP.dp),
    ) {
        ChatHeaderCapsule(
            status = headerStatus,
            onClearChat = { pendingClearChat = true },
            onOpenMemory = onOpenMemory,
            onOpenPlan = onOpenPlan,
        )

        LazyColumn(
            state = listState,
            modifier = Modifier
                .weight(1f)
                .fillMaxWidth()
                .semantics { contentDescription = context.getString(R.string.chat_a11y_history) },
            contentPadding = PaddingValues(
                top = ChatLayoutMetrics.LIST_TOP_PADDING_DP.dp,
                bottom = ChatLayoutMetrics.LIST_BOTTOM_PADDING_DP.dp,
            ),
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
                        val topPad = ChatLayoutMetrics.topPaddingForMessage(item.isFirstInGroup).dp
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
                    .semantics {
                        contentDescription = context.getString(R.string.chat_a11y_status, status)
                    },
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

    if (pendingClearChat) {
        AlertDialog(
            onDismissRequest = { pendingClearChat = false },
            title = { Text(stringResource(R.string.chat_clear_confirm_title)) },
            text = { Text(stringResource(R.string.chat_clear_confirm_body)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch {
                            memory.clearChat()
                            status = context.getString(R.string.chat_cleared)
                        }
                        pendingClearChat = false
                    },
                    modifier = Modifier.semantics {
                        contentDescription = context.getString(R.string.chat_a11y_confirm_clear)
                    },
                ) {
                    Text(stringResource(R.string.chat_clear_confirm))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { pendingClearChat = false },
                    modifier = Modifier.semantics {
                        contentDescription = context.getString(R.string.chat_a11y_cancel_clear)
                    },
                ) {
                    Text(stringResource(R.string.memory_cancel))
                }
            },
        )
    }
}

@Composable
private fun ChatHeaderCapsule(
    status: String,
    onClearChat: () -> Unit,
    onOpenMemory: () -> Unit,
    onOpenPlan: () -> Unit,
) {
    val title = stringResource(R.string.chat_title)
    val menuA11y = stringResource(R.string.assistant_menu_a11y)
    var menuExpanded by remember { mutableStateOf(false) }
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
                    text = stringResource(R.string.app_name),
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
            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.semantics {
                        role = Role.Button
                        contentDescription = menuA11y
                    },
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    AssistantMenu.actions.forEach { action ->
                        val label = when (action) {
                            AssistantMenuAction.CLEAR_CHAT ->
                                stringResource(R.string.chat_clear)
                            AssistantMenuAction.MEMORY ->
                                stringResource(R.string.nav_memory)
                            AssistantMenuAction.PLAN ->
                                stringResource(R.string.assistant_menu_plan)
                        }
                        DropdownMenuItem(
                            text = { Text(label) },
                            onClick = {
                                menuExpanded = false
                                when (action) {
                                    AssistantMenuAction.CLEAR_CHAT -> onClearChat()
                                    AssistantMenuAction.MEMORY -> onOpenMemory()
                                    AssistantMenuAction.PLAN -> onOpenPlan()
                                }
                            },
                            modifier = Modifier.semantics {
                                contentDescription = label
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun DateSeparatorPill(label: String, modifier: Modifier = Modifier) {
    val dateA11y = stringResource(R.string.chat_a11y_date, label)
    Box(modifier = modifier, contentAlignment = Alignment.Center) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier
                .clip(DatePillShape)
                .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.85f))
                .padding(horizontal = 12.dp, vertical = 4.dp)
                .semantics { contentDescription = dateA11y },
        )
    }
}

@Composable
private fun StatusPill(text: String, modifier: Modifier = Modifier) {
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

@Suppress("LongMethod")
@Composable
private fun ChatBubble(turn: ChatTurn, isLastInGroup: Boolean, modifier: Modifier = Modifier) {
    val isUser = turn.role == ChatMemoryStore.ROLE_USER
    val label = if (isUser) {
        stringResource(R.string.chat_a11y_you)
    } else {
        stringResource(R.string.app_name)
    }
    val time = ChatTimeline.formatTime(turn.timestamp, locale = Locale.getDefault())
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
    val inputA11y = stringResource(R.string.chat_a11y_input)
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
                        .semantics { contentDescription = inputA11y },
                )
            }
        }

        val actionDescription = when {
            showSend -> stringResource(R.string.chat_a11y_send)
            listening -> stringResource(R.string.chat_a11y_voice_active)
            else -> stringResource(R.string.chat_a11y_voice)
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
