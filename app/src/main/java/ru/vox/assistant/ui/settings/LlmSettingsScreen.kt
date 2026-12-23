package ru.vox.assistant.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ru.vox.assistant.R
import ru.vox.assistant.VoxApp
import ru.vox.assistant.data.SecureSettingsStore
import ru.vox.core.llm.LlmConfig
import ru.vox.core.llm.LlmConnectionCheckResult
import ru.vox.core.llm.LlmExecutionMode
import ru.vox.core.llm.LlmProviderKind
import ru.vox.core.llm.OpenAiCompatibleProvider

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LlmSettingsScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val store = remember { (context.applicationContext as VoxApp).settingsStore }
    val initial = remember { store.loadConfig() }
    val scope = rememberCoroutineScope()

    var kind by remember { mutableStateOf(initial.kind) }
    var baseUrl by remember { mutableStateOf(initial.baseUrl) }
    var model by remember { mutableStateOf(initial.model) }
    var apiKey by remember { mutableStateOf(initial.apiKey) }
    var headersText by remember { mutableStateOf(store.headersAsText(initial)) }
    var offlineFallback by remember { mutableStateOf(initial.offlineFallbackEnabled) }
    val initialVision = remember { store.loadVisionSettings() }
    var visionEnabled by remember { mutableStateOf(initialVision.enabled) }
    var visionBaseUrl by remember { mutableStateOf(initialVision.baseUrl) }
    var visionModel by remember { mutableStateOf(initialVision.model) }
    var visionApiKey by remember { mutableStateOf(initialVision.apiKey) }
    var expanded by remember { mutableStateOf(false) }
    var savedMessage by remember { mutableStateOf<String?>(null) }
    var checking by remember { mutableStateOf(false) }
    var checkStatus by remember { mutableStateOf<String?>(null) }
    var checkOk by remember { mutableStateOf<Boolean?>(null) }

    fun currentConfig(): LlmConfig {
        val mode = when {
            kind == LlmProviderKind.LOCAL -> LlmExecutionMode.LOCAL_ONLY
            offlineFallback -> LlmExecutionMode.HYBRID_FALLBACK
            else -> LlmExecutionMode.CLOUD_ONLY
        }
        return LlmConfig(
            kind = kind,
            baseUrl = baseUrl,
            model = model,
            apiKey = apiKey,
            extraHeaders = SecureSettingsStore.parseHeaders(headersText),
            offlineFallbackEnabled = offlineFallback,
            executionMode = mode,
            localMaxTokens = initial.localMaxTokens,
            localTemperature = initial.localTemperature,
        )
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(SettingsChrome.ScreenContentPadding),
        verticalArrangement = Arrangement.spacedBy(SettingsChrome.GROUP_SPACING_DP.dp),
    ) {
        val providerLabel = kindLabel(kind)
        SettingsGroupCard {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                ExposedDropdownMenuBox(
                    expanded = expanded,
                    onExpandedChange = { expanded = it },
                ) {
                    OutlinedTextField(
                        value = providerLabel,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(stringResource(R.string.llm_provider)) },
                        trailingIcon = { ExposedDropdownMenuDefaults.TrailingIcon(expanded) },
                        modifier = Modifier
                            .menuAnchor()
                            .fillMaxWidth()
                            .semantics { contentDescription = "Активный провайдер: $providerLabel" },
                    )
                    ExposedDropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                        LlmProviderKind.entries.forEach { option ->
                            DropdownMenuItem(
                                text = { Text(kindLabel(option)) },
                                onClick = {
                                    kind = option
                                    expanded = false
                                    if (option == LlmProviderKind.DEEPSEEK) {
                                        baseUrl = LlmConfig.DEFAULT_DEEPSEEK_BASE_URL
                                        model = LlmConfig.DEFAULT_DEEPSEEK_MODEL
                                    }
                                },
                            )
                        }
                    }
                }

                OutlinedTextField(
                    value = baseUrl,
                    onValueChange = { baseUrl = it },
                    label = { Text(stringResource(R.string.llm_base_url)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = "Base URL LLM" },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = model,
                    onValueChange = { model = it },
                    label = { Text(stringResource(R.string.llm_model)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = "Имя модели" },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = apiKey,
                    onValueChange = { apiKey = it },
                    label = { Text(stringResource(R.string.llm_api_key)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics {
                            contentDescription = "API-ключ, хранится в EncryptedSharedPreferences"
                        },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                )
                OutlinedTextField(
                    value = headersText,
                    onValueChange = { headersText = it },
                    label = { Text(stringResource(R.string.llm_extra_headers)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = "Дополнительные HTTP-заголовки" },
                    minLines = 3,
                )

                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.llm_offline_fallback),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .weight(1f)
                            .semantics { contentDescription = "Офлайн fallback на локальную модель" },
                    )
                    Switch(
                        checked = offlineFallback,
                        onCheckedChange = { offlineFallback = it },
                        modifier = Modifier.semantics {
                            contentDescription = if (offlineFallback) {
                                "Офлайн fallback включён"
                            } else {
                                "Офлайн fallback выключен"
                            }
                        },
                    )
                }
            }
        }

        SettingsGroupCard {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Text(
                    text = stringResource(R.string.vision_section_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.vision_toggle),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = visionEnabled,
                        onCheckedChange = { visionEnabled = it },
                        modifier = Modifier.semantics {
                            contentDescription = if (visionEnabled) {
                                "Vision-фоллбэк включён"
                            } else {
                                "Vision-фоллбэк выключен"
                            }
                        },
                    )
                }
                Text(
                    text = stringResource(R.string.vision_toggle_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                Text(
                    text = stringResource(R.string.vision_fields_optional_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                OutlinedTextField(
                    value = visionBaseUrl,
                    onValueChange = { visionBaseUrl = it },
                    label = { Text(stringResource(R.string.vision_base_url)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = context.getString(R.string.vision_base_url) },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = visionModel,
                    onValueChange = { visionModel = it },
                    label = { Text(stringResource(R.string.vision_model)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = context.getString(R.string.vision_model) },
                    singleLine = true,
                )
                OutlinedTextField(
                    value = visionApiKey,
                    onValueChange = { visionApiKey = it },
                    label = { Text(stringResource(R.string.vision_api_key)) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics {
                            contentDescription = context.getString(R.string.vision_api_key)
                        },
                    singleLine = true,
                    visualTransformation = PasswordVisualTransformation(),
                )
            }
        }

        SettingsGroupCard {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Button(
                    onClick = {
                        store.saveConfig(currentConfig())
                        store.saveVisionSettings(
                            SecureSettingsStore.VisionSettings(
                                enabled = visionEnabled,
                                baseUrl = visionBaseUrl,
                                model = visionModel,
                                apiKey = visionApiKey,
                            ),
                        )
                        savedMessage = context.getString(R.string.llm_saved)
                    },
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = "Сохранить настройки LLM" },
                ) {
                    Text(stringResource(R.string.llm_save))
                }

                savedMessage?.let {
                    Text(it, color = MaterialTheme.colorScheme.primary)
                }

                OutlinedButton(
                    onClick = {
                        if (checking) return@OutlinedButton
                        checking = true
                        checkStatus = null
                        checkOk = null
                        val configSnapshot = currentConfig()
                        scope.launch {
                            val result = OpenAiCompatibleProvider(config = configSnapshot).testConnection()
                            checking = false
                            when (result) {
                                is LlmConnectionCheckResult.Success -> {
                                    checkOk = true
                                    checkStatus = context.getString(
                                        R.string.llm_check_success,
                                        result.latencyMs,
                                    )
                                }
                                is LlmConnectionCheckResult.Failure -> {
                                    checkOk = false
                                    checkStatus = context.getString(
                                        R.string.llm_check_failure,
                                        result.message,
                                    )
                                }
                            }
                        }
                    },
                    enabled = !checking,
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics { contentDescription = "Проверить соединение с LLM" },
                ) {
                    if (checking) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp,
                            )
                            Text(stringResource(R.string.llm_check_in_progress))
                        }
                    } else {
                        Text(stringResource(R.string.llm_check_connection))
                    }
                }

                checkStatus?.let { status ->
                    Card(
                        shape = SettingsChrome.CardShape,
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics {
                                contentDescription = "Результат проверки соединения: $status"
                            },
                        colors = CardDefaults.cardColors(
                            containerColor = if (checkOk == true) {
                                MaterialTheme.colorScheme.primaryContainer
                            } else {
                                MaterialTheme.colorScheme.errorContainer
                            },
                        ),
                    ) {
                        Text(
                            text = status,
                            modifier = Modifier.padding(16.dp),
                            style = MaterialTheme.typography.bodyLarge,
                            color = if (checkOk == true) {
                                MaterialTheme.colorScheme.onPrimaryContainer
                            } else {
                                MaterialTheme.colorScheme.onErrorContainer
                            },
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun kindLabel(kind: LlmProviderKind): String = when (kind) {
    LlmProviderKind.LOCAL -> stringResource(R.string.provider_local)
    LlmProviderKind.DEEPSEEK -> stringResource(R.string.provider_deepseek)
    LlmProviderKind.CUSTOM_OPENAI -> stringResource(R.string.provider_custom)
}
