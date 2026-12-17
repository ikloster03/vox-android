package ru.vox.assistant.ui.test

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ru.vox.assistant.R
import ru.vox.assistant.VoxApp
import ru.vox.assistant.data.LlmFactory
import ru.vox.core.agent.AgentOrchestrator
import ru.vox.core.agent.BuiltinTools
import ru.vox.core.agent.ToolResult
import ru.vox.core.audio.AndroidSpeechRecognizerSttEngine
import ru.vox.core.audio.SttListener
import ru.vox.feature.a11y.TelegramAdapter
import ru.vox.feature.a11y.VoxAccessibilityService

@Composable
fun CommandTestScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val app = context.applicationContext as VoxApp

    var input by remember { mutableStateOf("") }
    var output by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }

    val stt = remember {
        AndroidSpeechRecognizerSttEngine(context.applicationContext)
    }
    DisposableEffect(Unit) {
        onDispose { stt.destroy() }
    }

    fun buildOrchestrator(): AgentOrchestrator {
        val config = app.settingsStore.loadConfig()
        val llm = LlmFactory.create(context, config)
        val telegram = TelegramAdapter(context)
        val registry = BuiltinTools.defaultRegistry(
            openApp = { pkg ->
                val launch = context.packageManager.getLaunchIntentForPackage(pkg)
                if (launch != null) {
                    launch.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(launch)
                    ToolResult.Ok("Открыто: $pkg")
                } else {
                    ToolResult.Err("Приложение не найдено: $pkg")
                }
            },
            sendTelegram = { chat, text ->
                val result = telegram.sendMessage(chat, text)
                if (result.ok) ToolResult.Ok(result.message) else ToolResult.Err(result.message)
            },
            uiAction = { args ->
                val service = VoxAccessibilityService.instance
                    ?: return@defaultRegistry ToolResult.Err("A11y сервис не активен")
                // Very small parser: {"action":"click","node":1} or set_text/scroll
                val action = Regex("\"action\"\\s*:\\s*\"(\\w+)\"").find(args)?.groupValues?.get(1)
                val node = Regex("\"node\"\\s*:\\s*(\\d+)").find(args)?.groupValues?.get(1)?.toIntOrNull()
                val text = Regex("\"text\"\\s*:\\s*\"([^\"]*)\"").find(args)?.groupValues?.get(1)
                when (action) {
                    "click" -> {
                        val id = node ?: return@defaultRegistry ToolResult.Err("node required")
                        if (service.performSemanticClick(id)) ToolResult.Ok("click $id")
                        else ToolResult.Err("click failed")
                    }
                    "set_text" -> {
                        val id = node ?: return@defaultRegistry ToolResult.Err("node required")
                        if (service.performSetText(id, text.orEmpty())) ToolResult.Ok("set_text $id")
                        else ToolResult.Err("set_text failed")
                    }
                    "scroll" -> {
                        val id = node ?: return@defaultRegistry ToolResult.Err("node required")
                        if (service.performScrollForward(id)) ToolResult.Ok("scroll $id")
                        else ToolResult.Err("scroll failed")
                    }
                    else -> ToolResult.Err("Unknown action: $action")
                }
            },
            readScreen = { ctx ->
                val json = VoxAccessibilityService.instance?.currentScreenJson()
                    ?: ctx.screenJson
                    ?: "[]"
                ToolResult.Ok(json)
            },
        )
        return AgentOrchestrator(llm = llm, registry = registry)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.test_title),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.semantics { heading(); contentDescription = "Экран теста команд" },
        )

        OutlinedTextField(
            value = input,
            onValueChange = { input = it },
            label = { Text(stringResource(R.string.test_input_hint)) },
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = "Поле текстовой команды" },
            minLines = 2,
        )

        Button(
            onClick = {
                if (busy || input.isBlank()) return@Button
                busy = true
                scope.launch {
                    output = runCatching {
                        val screen = VoxAccessibilityService.instance?.currentScreenJson()
                        val result = buildOrchestrator().handleUserText(input.trim(), screenJson = screen)
                        buildString {
                            appendLine("assistant: ${result.assistantText ?: "—"}")
                            if (result.awaitingConfirmation) {
                                appendLine("awaiting_confirmation: ${result.confirmationSummary}")
                            }
                            if (result.toolOutputs.isNotEmpty()) {
                                appendLine("tools:")
                                result.toolOutputs.forEach { appendLine(" - $it") }
                            }
                            result.error?.let { appendLine("error: $it") }
                            appendLine()
                            appendLine("screen:")
                            append(screen ?: VoxAccessibilityService.instance?.lastDistilledJson ?: "[]")
                        }
                    }.getOrElse { "Ошибка: ${it.message}" }
                    busy = false
                }
            },
            enabled = !busy,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = "Выполнить текстовую команду" },
        ) {
            Text(stringResource(R.string.test_run_text))
        }

        Button(
            onClick = {
                val intent = android.content.Intent(
                    context,
                    ru.vox.assistant.ui.assistant.AssistantOverlayActivity::class.java,
                ).apply {
                    addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                context.startActivity(intent)
            },
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = "Открыть экран ассистента для проверки" },
        ) {
            Text(stringResource(R.string.test_open_assistant_overlay))
        }

        Button(
            onClick = {
                if (busy) return@Button
                busy = true
                output = "Слушаю…"
                scope.launch {
                    stt.startListening(object : SttListener {
                        override fun onPartialResult(text: String) {
                            output = "Частично: $text"
                        }

                        override fun onFinalResult(text: String) {
                            input = text
                            scope.launch {
                                output = runCatching {
                                    val screen = VoxAccessibilityService.instance?.currentScreenJson()
                                    val result = buildOrchestrator().handleUserText(text, screenJson = screen)
                                    buildString {
                                        appendLine("voice: $text")
                                        appendLine("assistant: ${result.assistantText ?: "—"}")
                                        if (result.toolOutputs.isNotEmpty()) {
                                            appendLine("tools:")
                                            result.toolOutputs.forEach { appendLine(" - $it") }
                                        }
                                        result.error?.let { appendLine("error: $it") }
                                    }
                                }.getOrElse { "Ошибка: ${it.message}" }
                                busy = false
                            }
                        }

                        override fun onError(message: String) {
                            output = message
                            busy = false
                        }
                    })
                }
            },
            enabled = !busy,
            modifier = Modifier
                .fillMaxWidth()
                .semantics { contentDescription = "Записать и выполнить голосовую команду" },
        ) {
            Text(stringResource(R.string.test_run_voice))
        }

        Text(
            text = stringResource(R.string.test_output),
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.semantics { heading() },
        )
        Text(
            text = output.ifBlank { "—" },
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 160.dp)
                .semantics { contentDescription = "Результат выполнения команды: ${output.ifBlank { "пусто" }}" },
        )
    }
}
