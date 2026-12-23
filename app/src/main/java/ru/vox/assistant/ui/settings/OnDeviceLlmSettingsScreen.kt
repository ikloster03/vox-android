package ru.vox.assistant.ui.settings

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ru.vox.assistant.R
import ru.vox.assistant.VoxApp
import ru.vox.assistant.data.LlmFactory
import ru.vox.assistant.data.models.ModelSizeFormatter
import ru.vox.assistant.data.ondevice.MediaPipeOnDeviceLlmEngine
import ru.vox.assistant.data.ondevice.OnDeviceCatalogModel
import ru.vox.assistant.data.ondevice.OnDeviceDownloadStartResult
import ru.vox.assistant.data.ondevice.OnDeviceDownloadState
import ru.vox.assistant.data.ondevice.OnDeviceModelCatalog
import ru.vox.assistant.data.ondevice.OnDeviceModelStore
import ru.vox.assistant.i18n.VoxLocale
import ru.vox.core.llm.LlmConfig
import ru.vox.core.llm.LlmExecutionMode
import ru.vox.core.llm.LlmProviderKind

@Composable
fun OnDeviceLlmSettingsScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val app = context.applicationContext as VoxApp
    val store = remember { app.onDeviceModelStore }
    val settings = remember { app.settingsStore }
    val scope = rememberCoroutineScope()
    val isRu = VoxLocale.agentLocale(context) == ru.vox.core.agent.AgentLocale.RU

    var config by remember { mutableStateOf(settings.loadConfig()) }
    var mode by remember { mutableStateOf(config.executionMode) }
    var maxTokensText by remember { mutableStateOf(config.localMaxTokens.toString()) }
    var temperatureText by remember { mutableStateOf(config.localTemperature.toString()) }
    var hfToken by remember { mutableStateOf(store.huggingFaceToken) }
    var activeId by remember { mutableStateOf(store.activeModelId) }
    var banner by remember { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<OnDeviceCatalogModel?>(null) }
    var pendingDeleteImportedId by remember { mutableStateOf<String?>(null) }
    var importing by remember { mutableStateOf(false) }
    var showAddChooser by remember { mutableStateOf(false) }
    var showCustomUrlDialog by remember { mutableStateOf(false) }
    var customUrlText by remember { mutableStateOf("") }
    var customUrlBusy by remember { mutableStateOf(false) }

    val downloadStates by store.downloadStates.collectAsState()
    val engine = remember { LlmFactory.sharedEngineOrNull() }

    fun refresh() {
        store.refreshStates()
        activeId = store.activeModelId
        config = settings.loadConfig()
    }

    LaunchedEffect(Unit) { refresh() }

    val importLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        importing = true
        scope.launch {
            runCatching {
                val name = uri.lastPathSegment
                val imported = store.importFromUri(uri, name)
                store.select(imported.id)
                refresh()
                banner = context.getString(R.string.on_device_llm_import_success, imported.fileName)
            }.onFailure { err ->
                banner = context.getString(
                    R.string.on_device_llm_import_failure,
                    err.message ?: "error",
                )
            }
            importing = false
        }
    }

    fun saveModeAndParams() {
        val maxTokens = maxTokensText.toIntOrNull() ?: config.localMaxTokens
        val temperature = temperatureText.toDoubleOrNull() ?: config.localTemperature
        val kind = when (mode) {
            LlmExecutionMode.LOCAL_ONLY -> LlmProviderKind.LOCAL
            else -> if (config.kind == LlmProviderKind.LOCAL) {
                LlmProviderKind.DEEPSEEK
            } else {
                config.kind
            }
        }
        val next = config.copy(
            kind = kind,
            executionMode = mode,
            offlineFallbackEnabled = mode == LlmExecutionMode.HYBRID_FALLBACK,
            localMaxTokens = maxTokens,
            localTemperature = temperature,
        )
        settings.saveConfig(next)
        store.huggingFaceToken = hfToken
        config = settings.loadConfig()
        mode = config.executionMode
        maxTokensText = config.localMaxTokens.toString()
        temperatureText = config.localTemperature.toString()
        banner = context.getString(R.string.on_device_llm_saved)
    }

    androidx.compose.foundation.layout.Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .verticalScroll(rememberScrollState())
                .padding(SettingsChrome.ScreenContentPadding),
            verticalArrangement = Arrangement.spacedBy(SettingsChrome.GROUP_SPACING_DP.dp),
        ) {
            Text(
                text = stringResource(R.string.settings_on_device_llm),
                style = MaterialTheme.typography.headlineSmall,
                color = MaterialTheme.colorScheme.onBackground,
                modifier = Modifier.semantics { heading() },
            )
            Text(
                text = stringResource(R.string.on_device_llm_screen_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
            )

            SettingsGroupCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                    Text(
                        text = stringResource(R.string.on_device_llm_mode_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    ModeRow(
                        selected = mode == LlmExecutionMode.CLOUD_ONLY,
                        title = stringResource(R.string.on_device_llm_mode_cloud),
                        onClick = { mode = LlmExecutionMode.CLOUD_ONLY },
                    )
                    ModeRow(
                        selected = mode == LlmExecutionMode.LOCAL_ONLY,
                        title = stringResource(R.string.on_device_llm_mode_local),
                        onClick = { mode = LlmExecutionMode.LOCAL_ONLY },
                    )
                    ModeRow(
                        selected = mode == LlmExecutionMode.HYBRID_FALLBACK,
                        title = stringResource(R.string.on_device_llm_mode_hybrid),
                        onClick = { mode = LlmExecutionMode.HYBRID_FALLBACK },
                    )
                }
            }

            SettingsGroupCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    Text(
                        text = stringResource(R.string.on_device_llm_status_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    val activePath = store.activeModelPath()
                    val statusText = when {
                        activePath == null -> stringResource(R.string.on_device_llm_status_none)
                        engine?.isLoaded == true -> stringResource(R.string.on_device_llm_status_ready)
                        engine?.lastError != null -> stringResource(
                            R.string.on_device_llm_status_error,
                            engine.lastError.orEmpty(),
                        )
                        else -> stringResource(R.string.on_device_llm_status_idle)
                    }
                    Text(
                        text = stringResource(
                            R.string.on_device_llm_status_engine,
                            MediaPipeOnDeviceLlmEngine.ENGINE_ID,
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2,
                    )
                    Text(
                        text = stringResource(
                            R.string.on_device_llm_status_active,
                            activeId ?: "—",
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2,
                    )
                    val sizeLabel = store.activeModelFileName()?.let { name ->
                        val id = activeId
                        val bytes = if (id != null) {
                            store.listDownloadedModels().firstOrNull { it.id == id }?.bytes
                        } else {
                            null
                        }
                        if (bytes != null) {
                            "$name · ${ModelSizeFormatter.formatBytes(bytes)}"
                        } else {
                            name
                        }
                    } ?: "—"
                    Text(
                        text = stringResource(R.string.on_device_llm_status_file, sizeLabel),
                        style = MaterialTheme.typography.bodyMedium,
                        maxLines = 2,
                    )
                    Text(
                        text = statusText,
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.primary,
                        maxLines = 2,
                    )
                }
            }

            SettingsGroupCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.on_device_llm_params_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    OutlinedTextField(
                        value = maxTokensText,
                        onValueChange = { maxTokensText = it.filter { ch -> ch.isDigit() }.take(4) },
                        label = { Text(stringResource(R.string.on_device_llm_max_tokens)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = temperatureText,
                        onValueChange = { temperatureText = it.take(6) },
                        label = { Text(stringResource(R.string.on_device_llm_temperature)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    OutlinedTextField(
                        value = hfToken,
                        onValueChange = { hfToken = it },
                        label = { Text(stringResource(R.string.on_device_llm_hf_token)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics {
                                contentDescription = "Hugging Face token for gated model downloads"
                            },
                    )
                    Text(
                        text = stringResource(R.string.on_device_llm_hf_token_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                    )
                    Button(
                        onClick = { saveModeAndParams() },
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics {
                                contentDescription = context.getString(R.string.on_device_llm_save)
                            },
                    ) {
                        Text(stringResource(R.string.on_device_llm_save))
                    }
                }
            }

            SettingsGroupCard {
                Column(
                    modifier = Modifier.padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = stringResource(R.string.on_device_llm_catalog_title),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Text(
                        text = stringResource(
                            R.string.on_device_llm_storage_free,
                            ModelSizeFormatter.formatBytes(store.freeBytes()),
                        ),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    OnDeviceModelCatalog.entries.forEach { model ->
                        CatalogModelRow(
                            model = model,
                            isRu = isRu,
                            state = downloadStates[model.id] ?: OnDeviceDownloadState.NotDownloaded,
                            selected = activeId == model.id,
                            onDownload = {
                                scope.launch {
                                    when (val result = store.download(model)) {
                                        is OnDeviceDownloadStartResult.Failed -> {
                                            banner = result.message
                                        }
                                        else -> refresh()
                                    }
                                }
                            },
                            onCancel = { store.cancel(model.id) },
                            onSelect = {
                                if (store.select(model.id)) {
                                    refresh()
                                    banner = context.getString(
                                        R.string.on_device_llm_selected,
                                        model.title,
                                    )
                                }
                            },
                            onDelete = { pendingDelete = model },
                        )
                    }

                    val imported = store.listImportedModels().filter { stored ->
                        OnDeviceModelCatalog.find(stored.id) == null
                    }
                    if (imported.isNotEmpty()) {
                        Text(
                            text = stringResource(R.string.on_device_llm_imported_title),
                            style = MaterialTheme.typography.titleSmall,
                        )
                        imported.forEach { stored ->
                            ImportedModelRow(
                                title = stored.fileName,
                                sizeLabel = ModelSizeFormatter.formatBytes(stored.bytes),
                                selected = activeId == stored.id,
                                onSelect = {
                                    if (store.select(stored.id)) {
                                        refresh()
                                    }
                                },
                                onDelete = { pendingDeleteImportedId = stored.id },
                            )
                        }
                    }
                }
            }

            banner?.let {
                Text(
                    text = it,
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodyMedium,
                    maxLines = 2,
                )
            }
        }

        FloatingActionButton(
            onClick = {
                if (!importing && !customUrlBusy) {
                    showAddChooser = true
                }
            },
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp)
                .semantics {
                    contentDescription = context.getString(R.string.on_device_llm_import_a11y)
                },
        ) {
            if (importing || customUrlBusy) {
                CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.dp)
            } else {
                Icon(Icons.Rounded.Add, contentDescription = null)
            }
        }
    }

    if (showAddChooser) {
        AlertDialog(
            onDismissRequest = { showAddChooser = false },
            title = { Text(stringResource(R.string.on_device_llm_add_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = {
                            showAddChooser = false
                            importLauncher.launch(
                                arrayOf(
                                    "application/octet-stream",
                                    "*/*",
                                ),
                            )
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.on_device_llm_add_import))
                    }
                    TextButton(
                        onClick = {
                            showAddChooser = false
                            customUrlText = ""
                            showCustomUrlDialog = true
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) {
                        Text(stringResource(R.string.on_device_llm_add_url))
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showAddChooser = false }) {
                    Text(stringResource(R.string.on_device_llm_delete_cancel))
                }
            },
        )
    }

    if (showCustomUrlDialog) {
        AlertDialog(
            onDismissRequest = {
                if (!customUrlBusy) showCustomUrlDialog = false
            },
            title = { Text(stringResource(R.string.on_device_llm_custom_url_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = customUrlText,
                        onValueChange = { customUrlText = it },
                        label = { Text(stringResource(R.string.on_device_llm_custom_url_label)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Text(
                        text = stringResource(R.string.on_device_llm_custom_url_hint),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 3,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        val url = customUrlText.trim()
                        if (url.isEmpty() || customUrlBusy) return@TextButton
                        store.huggingFaceToken = hfToken
                        customUrlBusy = true
                        scope.launch {
                            when (val result = store.downloadCustomUrl(url)) {
                                is OnDeviceDownloadStartResult.Failed -> {
                                    banner = result.message
                                }
                                else -> {
                                    refresh()
                                    banner = context.getString(
                                        R.string.on_device_llm_selected,
                                        OnDeviceModelStore.fileNameFromUrl(url),
                                    )
                                }
                            }
                            customUrlBusy = false
                            showCustomUrlDialog = false
                        }
                    },
                    enabled = !customUrlBusy && customUrlText.isNotBlank(),
                ) {
                    Text(stringResource(R.string.on_device_llm_custom_url_start))
                }
            },
            dismissButton = {
                TextButton(
                    onClick = { showCustomUrlDialog = false },
                    enabled = !customUrlBusy,
                ) {
                    Text(stringResource(R.string.on_device_llm_delete_cancel))
                }
            },
        )
    }

    pendingDelete?.let { model ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.on_device_llm_delete_title)) },
            text = {
                Text(stringResource(R.string.on_device_llm_delete_body, model.title))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        store.delete(model.id)
                        pendingDelete = null
                        refresh()
                    },
                ) {
                    Text(stringResource(R.string.on_device_llm_delete_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(stringResource(R.string.on_device_llm_delete_cancel))
                }
            },
        )
    }

    pendingDeleteImportedId?.let { id ->
        AlertDialog(
            onDismissRequest = { pendingDeleteImportedId = null },
            title = { Text(stringResource(R.string.on_device_llm_delete_title)) },
            text = { Text(stringResource(R.string.on_device_llm_delete_body, id)) },
            confirmButton = {
                TextButton(
                    onClick = {
                        store.delete(id)
                        pendingDeleteImportedId = null
                        refresh()
                    },
                ) {
                    Text(stringResource(R.string.on_device_llm_delete_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteImportedId = null }) {
                    Text(stringResource(R.string.on_device_llm_delete_cancel))
                }
            },
        )
    }
}

@Composable
private fun ModeRow(
    selected: Boolean,
    title: String,
    onClick: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .semantics { contentDescription = title }
            .padding(vertical = 4.dp),
    ) {
        RadioButton(selected = selected, onClick = onClick)
        Text(
            text = title,
            style = MaterialTheme.typography.bodyLarge,
            maxLines = 2,
            modifier = Modifier.padding(start = 4.dp),
        )
    }
}

@Composable
private fun CatalogModelRow(
    model: OnDeviceCatalogModel,
    isRu: Boolean,
    state: OnDeviceDownloadState,
    selected: Boolean,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onSelect: () -> Unit,
    onDelete: () -> Unit,
) {
    Column(
        verticalArrangement = Arrangement.spacedBy(6.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Text(text = model.title, style = MaterialTheme.typography.titleSmall, maxLines = 2)
        Text(
            text = if (isRu) model.descriptionRu else model.descriptionEn,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 2,
        )
        Text(
            text = stringResource(
                R.string.on_device_llm_size_label,
                ModelSizeFormatter.formatBytes(model.approximateBytes),
            ),
            style = MaterialTheme.typography.bodySmall,
        )
        when (state) {
            is OnDeviceDownloadState.Downloading -> {
                val progress = (state.percent ?: 0) / 100f
                LinearProgressIndicator(
                    progress = { progress.coerceIn(0f, 1f) },
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = stringResource(
                        R.string.on_device_llm_downloading,
                        state.percent ?: 0,
                        ModelSizeFormatter.formatBytes(state.bytesDownloaded),
                    ),
                    style = MaterialTheme.typography.bodySmall,
                )
                OutlinedButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.on_device_llm_cancel))
                }
            }
            is OnDeviceDownloadState.Error -> {
                Text(
                    text = stringResource(R.string.on_device_llm_error, state.message),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                    maxLines = 2,
                )
                Button(onClick = onDownload, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.on_device_llm_download))
                }
            }
            OnDeviceDownloadState.Downloaded -> {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    if (selected) {
                        Text(
                            text = stringResource(R.string.on_device_llm_selected_badge),
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.weight(1f),
                        )
                    } else {
                        Button(onClick = onSelect, modifier = Modifier.weight(1f)) {
                            Text(stringResource(R.string.on_device_llm_select))
                        }
                    }
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier.semantics {
                            contentDescription = "Delete ${model.title}"
                        },
                    ) {
                        Icon(Icons.Rounded.Delete, contentDescription = null)
                    }
                }
            }
            OnDeviceDownloadState.NotDownloaded -> {
                Button(onClick = onDownload, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.on_device_llm_download))
                }
            }
        }
    }
}

@Composable
private fun ImportedModelRow(
    title: String,
    sizeLabel: String,
    selected: Boolean,
    onSelect: () -> Unit,
    onDelete: () -> Unit,
) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(text = title, style = MaterialTheme.typography.bodyLarge, maxLines = 2)
            Text(
                text = sizeLabel,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
        if (selected) {
            Text(
                text = stringResource(R.string.on_device_llm_selected_badge),
                color = MaterialTheme.colorScheme.primary,
            )
        } else {
            TextButton(onClick = onSelect) {
                Text(stringResource(R.string.on_device_llm_select))
            }
        }
        IconButton(onClick = onDelete) {
            Icon(Icons.Rounded.Delete, contentDescription = null)
        }
    }
}
