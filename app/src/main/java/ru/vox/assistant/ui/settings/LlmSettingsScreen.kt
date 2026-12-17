package ru.vox.assistant.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import ru.vox.assistant.R
import ru.vox.assistant.VoxApp
import ru.vox.assistant.data.SecureSettingsStore
import ru.vox.core.llm.LlmConfig
import ru.vox.core.llm.LlmProviderKind

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LlmSettingsScreen() {
    val context = LocalContext.current
    val store = remember { (context.applicationContext as VoxApp).settingsStore }
    val initial = remember { store.loadConfig() }

    var kind by remember { mutableStateOf(initial.kind) }
    var baseUrl by remember { mutableStateOf(initial.baseUrl) }
    var model by remember { mutableStateOf(initial.model) }
    var apiKey by remember { mutableStateOf(initial.apiKey) }
    var headersText by remember { mutableStateOf(store.headersAsText(initial)) }
    var offlineFallback by remember { mutableStateOf(initial.offlineFallbackEnabled) }
    var expanded by remember { mutableStateOf(false) }
    var savedMessage by remember { mutableStateOf<String?>(null) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.llm_title),
            style = MaterialTheme.typography.headlineMedium,
            color = MaterialTheme.colorScheme.onBackground,
            modifier = Modifier.semantics { heading(); contentDescription = "Настройки провайдера LLM" },
        )

        val providerLabel = kindLabel(kind)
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
                .semantics { contentDescription = "API-ключ, хранится в EncryptedSharedPreferences" },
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

        androidx.compose.foundation.layout.Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth(),
        ) {
            Text(
                text = stringResource(R.string.llm_offline_fallback),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onBackground,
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

        Button(
            onClick = {
                val config = LlmConfig(
                    kind = kind,
                    baseUrl = baseUrl,
                    model = model,
                    apiKey = apiKey,
                    extraHeaders = SecureSettingsStore.parseHeaders(headersText),
                    offlineFallbackEnabled = offlineFallback,
                )
                store.saveConfig(config)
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
    }
}

@Composable
private fun kindLabel(kind: LlmProviderKind): String = when (kind) {
    LlmProviderKind.LOCAL -> stringResource(R.string.provider_local)
    LlmProviderKind.DEEPSEEK -> stringResource(R.string.provider_deepseek)
    LlmProviderKind.CUSTOM_OPENAI -> stringResource(R.string.provider_custom)
}
