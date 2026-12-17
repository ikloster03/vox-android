package ru.vox.assistant.ui.chat

import android.Manifest
import android.content.pm.PackageManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Button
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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

@Composable
fun ChatScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val app = context.applicationContext as VoxApp
    val host = remember { AssistRuntime.host }
    val memory = remember { app.chatMemoryStore }

    val turns by memory.messages.collectAsState()
    val facts by memory.facts.collectAsState()

    var input by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var memoryExpanded by remember { mutableStateOf(false) }
    var newFact by remember { mutableStateOf("") }
    var status by remember { mutableStateOf("") }
    val listState = rememberLazyListState()

    val stt = remember(host) { host?.createStt(context) }
    val orchestrator = remember(host) { host?.createOrchestrator(context) }

    DisposableEffect(Unit) {
        onDispose { stt?.destroy() }
    }

    LaunchedEffect(turns.size) {
        if (turns.isNotEmpty()) {
            listState.animateScrollToItem(turns.lastIndex)
        }
    }

    val micLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        if (granted) status = "Микрофон разрешён" else status = "Нет доступа к микрофону"
    }

    fun hasMic(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    suspend fun sendText(text: String) {
        val trimmed = text.trim()
        if (trimmed.isEmpty() || busy) return
        val runtime = host
        val agent = orchestrator
        if (runtime == null || agent == null) {
            status = "Среда ассистента не инициализирована."
            return
        }
        busy = true
        status = "Думаю…"
        // Seed before recording so handleUserText does not see a duplicated user turn.
        val history = runtime.seedHistory()
        runtime.recordTurn(role = ChatMemoryStore.ROLE_USER, text = trimmed)
        val result = runCatching {
            agent.handleUserText(trimmed, screenJson = runtime.currentScreenJson(), history = history)
        }.getOrElse {
            val err = "Ошибка: ${it.message}"
            runtime.recordTurn(role = ChatMemoryStore.ROLE_ASSISTANT, text = err)
            status = err
            busy = false
            return
        }
        val reply = result.error
            ?: result.assistantText
            ?: if (result.awaitingConfirmation) {
                result.confirmationSummary ?: "Нужно подтверждение"
            } else {
                "Готово."
            }
        runtime.recordTurn(
            role = ChatMemoryStore.ROLE_ASSISTANT,
            text = reply,
            toolSummary = result.toolSummary,
        )
        status = if (result.awaitingConfirmation) {
            "Нужно подтверждение — скажите «подтверждаю» или «отмена»"
        } else {
            ""
        }
        busy = false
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
        status = "Слушаю…"
        scope.launch {
            engine.startListening(object : SttListener {
                override fun onPartialResult(text: String) {
                    status = text.ifBlank { "Слушаю…" }
                }

                override fun onFinalResult(text: String) {
                    input = text
                    scope.launch { sendText(text) }
                }

                override fun onError(message: String) {
                    status = message
                }
            })
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.chat_title),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.semantics { heading() },
        )

        TextButton(
            onClick = { memoryExpanded = !memoryExpanded },
            modifier = Modifier.semantics {
                contentDescription = if (memoryExpanded) "Скрыть память" else "Показать память"
            },
        ) {
            Text(
                if (memoryExpanded) {
                    stringResource(R.string.chat_memory_hide)
                } else {
                    stringResource(R.string.chat_memory_show)
                },
            )
        }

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
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (turns.isEmpty()) {
                item {
                    Text(
                        text = stringResource(R.string.chat_empty),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
            items(turns, key = { it.id }) { turn ->
                ChatBubble(turn)
            }
        }

        if (status.isNotBlank()) {
            Text(
                text = status,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.semantics { contentDescription = "Статус чата: $status" },
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier
                    .weight(1f)
                    .semantics { contentDescription = "Поле сообщения чата" },
                label = { Text(stringResource(R.string.chat_input_hint)) },
                enabled = !busy,
            )
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    val text = input
                    input = ""
                    scope.launch { sendText(text) }
                },
                enabled = !busy && input.isNotBlank(),
                modifier = Modifier.semantics { contentDescription = "Отправить сообщение" },
            ) {
                Text(stringResource(R.string.chat_send))
            }
            OutlinedButton(
                onClick = { startVoice() },
                enabled = !busy,
                modifier = Modifier.semantics { contentDescription = "Голосовой ввод в чате" },
            ) {
                Text(stringResource(R.string.chat_voice))
            }
        }
    }
}

@Composable
private fun ChatBubble(turn: ChatTurn) {
    val isUser = turn.role == ChatMemoryStore.ROLE_USER
    val label = if (isUser) "Вы" else "Vox"
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                contentDescription = "$label: ${turn.text}"
            },
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = if (isUser) {
                MaterialTheme.colorScheme.secondary
            } else {
                MaterialTheme.colorScheme.primary
            },
        )
        Text(
            text = turn.text,
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onBackground,
        )
        if (!turn.toolSummary.isNullOrBlank()) {
            Text(
                text = turn.toolSummary,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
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
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = "Секция памяти" },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(
            text = stringResource(R.string.chat_memory_title),
            style = MaterialTheme.typography.titleMedium,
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
                ) {
                    Text(
                        text = fact.text,
                        style = MaterialTheme.typography.bodyMedium,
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
            modifier = Modifier.fillMaxWidth(),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(onClick = onAdd) {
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
