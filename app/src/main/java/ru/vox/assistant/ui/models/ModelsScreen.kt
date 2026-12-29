package ru.vox.assistant.ui.models

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExposedDropdownMenuBox
import androidx.compose.material3.ExposedDropdownMenuDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Switch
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
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ru.vox.assistant.R
import ru.vox.assistant.VoxApp
import ru.vox.assistant.data.models.CatalogModel
import ru.vox.assistant.data.models.DownloadStartResult
import ru.vox.assistant.data.models.ModelCatalog
import ru.vox.assistant.data.models.ModelDownloadState
import ru.vox.assistant.data.models.ModelGroup
import ru.vox.assistant.data.models.ModelSizeFormatter
import ru.vox.assistant.data.models.ModelSource
import ru.vox.assistant.data.models.SttEngineResolver
import ru.vox.assistant.ui.settings.SettingsChrome
import ru.vox.assistant.ui.settings.SettingsGroupCard
import ru.vox.core.audio.AndroidSpeechRecognizerSttEngine
import ru.vox.core.audio.RecognitionServiceSelector

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ModelsScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val app = context.applicationContext as VoxApp
    val manager = remember { app.modelDownloadManager }
    val prefs = remember { app.modelPreferences }
    val storage = remember { app.modelStorage }
    val scope = rememberCoroutineScope()

    var wifiOnly by remember { mutableStateOf(prefs.wifiOnly) }
    var activeStt by remember { mutableStateOf(prefs.activeSttModelId) }
    var activeLlm by remember { mutableStateOf(prefs.activeLlmModelId) }
    var freeBytes by remember { mutableStateOf(storage.freeBytes()) }
    var usedBytes by remember { mutableStateOf(storage.usedByVoxModelsBytes()) }
    var banner by remember { mutableStateOf<String?>(null) }
    var customUrlExpanded by remember { mutableStateOf<Set<String>>(emptySet()) }
    var preferredRecognition by remember { mutableStateOf(prefs.preferredRecognitionService) }
    var recognitionMenuExpanded by remember { mutableStateOf(false) }
    var recognitionCandidates by remember {
        mutableStateOf<List<RecognitionServiceSelector.ServiceCandidate>>(emptyList())
    }
    var customUrls by remember {
        mutableStateOf(
            ModelCatalog.entries
                .filter { it.source is ModelSource.Downloadable }
                .associate { it.id to (prefs.customUrl(it.id) ?: "") },
        )
    }

    val states by manager.downloadStates.collectAsState()

    LaunchedEffect(Unit) {
        // If user previously selected Whisper/GigaAM, snap back to working Android STT.
        activeStt = SttEngineResolver.resolveActiveSttModelId(prefs, storage)
        manager.refreshStates()
        freeBytes = storage.freeBytes()
        usedBytes = storage.usedByVoxModelsBytes()
        recognitionCandidates = RecognitionServiceSelector.rank(
            ownPackage = context.packageName,
            candidates = AndroidSpeechRecognizerSttEngine.queryRecognitionServices(context),
        )
    }

    fun refreshStorage() {
        freeBytes = storage.freeBytes()
        usedBytes = storage.usedByVoxModelsBytes()
        activeStt = prefs.activeSttModelId
        activeLlm = prefs.activeLlmModelId
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(SettingsChrome.ScreenContentPadding),
        verticalArrangement = Arrangement.spacedBy(SettingsChrome.GROUP_SPACING_DP.dp),
    ) {
        val modelsNote = stringResource(R.string.models_note)
        Text(
            text = modelsNote,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.semantics {
                contentDescription = modelsNote
            },
        )

        SettingsGroupCard {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = stringResource(R.string.models_wifi_only),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier
                            .weight(1f)
                            .semantics {
                                contentDescription = "Скачивать только по Wi-Fi"
                            },
                    )
                    Switch(
                        checked = wifiOnly,
                        onCheckedChange = {
                            wifiOnly = it
                            prefs.wifiOnly = it
                        },
                        modifier = Modifier.semantics {
                            contentDescription = if (wifiOnly) {
                                "Ограничение Wi-Fi включено"
                            } else {
                                "Ограничение Wi-Fi выключено"
                            }
                        },
                    )
                }
                Text(
                    text = stringResource(
                        R.string.models_storage_summary,
                        ModelSizeFormatter.formatBytes(freeBytes),
                        ModelSizeFormatter.formatBytes(usedBytes),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics {
                        contentDescription = "Свободно ${ModelSizeFormatter.formatBytes(freeBytes)}, " +
                            "модели Vox занимают ${ModelSizeFormatter.formatBytes(usedBytes)}"
                    },
                )
            }
        }

        banner?.let { message ->
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.semantics {
                    liveRegion = LiveRegionMode.Polite
                    contentDescription = message
                },
            )
        }

        SettingsGroupCard {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.models_recognition_service_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics {
                        heading()
                        contentDescription = "Системный RecognitionService"
                    },
                )
                Text(
                    text = stringResource(R.string.models_recognition_service_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val autoLabel = stringResource(R.string.models_recognition_service_auto)
                val selectedLabel = if (preferredRecognition.isBlank()) {
                    autoLabel
                } else {
                    recognitionCandidates
                        .firstOrNull {
                            it.componentFlattened.equals(preferredRecognition, ignoreCase = true) ||
                                it.packageName.equals(preferredRecognition, ignoreCase = true)
                        }
                        ?.let { "${RecognitionServiceSelector.friendlyLabel(it)} (${it.packageName})" }
                        ?: preferredRecognition
                }
                ExposedDropdownMenuBox(
                    expanded = recognitionMenuExpanded,
                    onExpandedChange = { recognitionMenuExpanded = it },
                ) {
                    OutlinedTextField(
                        value = selectedLabel,
                        onValueChange = {},
                        readOnly = true,
                        label = { Text(stringResource(R.string.models_recognition_service_title)) },
                        trailingIcon = {
                            ExposedDropdownMenuDefaults.TrailingIcon(expanded = recognitionMenuExpanded)
                        },
                        modifier = Modifier
                            .menuAnchor()
                            .fillMaxWidth()
                            .semantics {
                                contentDescription = "Выбор RecognitionService: $selectedLabel"
                            },
                    )
                    ExposedDropdownMenu(
                        expanded = recognitionMenuExpanded,
                        onDismissRequest = { recognitionMenuExpanded = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text(autoLabel) },
                            onClick = {
                                preferredRecognition = ""
                                prefs.preferredRecognitionService = ""
                                recognitionMenuExpanded = false
                            },
                        )
                        recognitionCandidates.forEach { candidate ->
                            val label =
                                "${RecognitionServiceSelector.friendlyLabel(candidate)} " +
                                    "(${candidate.packageName})"
                            DropdownMenuItem(
                                text = { Text(label) },
                                onClick = {
                                    preferredRecognition = candidate.componentFlattened
                                    prefs.preferredRecognitionService = candidate.componentFlattened
                                    recognitionMenuExpanded = false
                                },
                            )
                        }
                    }
                }
            }
        }

        ModelGroupSection(
            title = stringResource(R.string.models_group_stt),
            models = ModelCatalog.sttModels(),
            states = states,
            activeId = activeStt,
            customUrlExpanded = customUrlExpanded,
            customUrls = customUrls,
            onToggleCustomUrl = { id ->
                customUrlExpanded = if (id in customUrlExpanded) {
                    customUrlExpanded - id
                } else {
                    customUrlExpanded + id
                }
            },
            onCustomUrlChange = { id, value ->
                customUrls = customUrls + (id to value)
                prefs.setCustomUrl(id, value)
            },
            onDownload = { model ->
                scope.launch {
                    when (val result = manager.download(model)) {
                        DownloadStartResult.BlockedByWifiGuard -> {
                            banner = context.getString(R.string.models_wifi_blocked)
                        }
                        is DownloadStartResult.Failed -> {
                            banner = result.message
                            refreshStorage()
                        }
                        else -> {
                            banner = null
                            refreshStorage()
                        }
                    }
                }
            },
            onCancel = { manager.cancel(it.id) },
            onDelete = {
                manager.delete(it)
                refreshStorage()
            },
            onSelect = { model ->
                val ok = manager.select(model)
                if (!ok) {
                    banner = context.getString(R.string.models_stt_runtime_pending)
                }
                refreshStorage()
            },
        )

        ModelGroupSection(
            title = stringResource(R.string.models_group_llm),
            models = ModelCatalog.llmModels(),
            states = states,
            activeId = activeLlm,
            customUrlExpanded = customUrlExpanded,
            customUrls = customUrls,
            onToggleCustomUrl = { id ->
                customUrlExpanded = if (id in customUrlExpanded) {
                    customUrlExpanded - id
                } else {
                    customUrlExpanded + id
                }
            },
            onCustomUrlChange = { id, value ->
                customUrls = customUrls + (id to value)
                prefs.setCustomUrl(id, value)
            },
            onDownload = { model ->
                scope.launch {
                    when (val result = manager.download(model)) {
                        DownloadStartResult.BlockedByWifiGuard -> {
                            banner = context.getString(R.string.models_wifi_blocked)
                        }
                        is DownloadStartResult.Failed -> {
                            banner = result.message
                            refreshStorage()
                        }
                        else -> {
                            banner = null
                            refreshStorage()
                        }
                    }
                }
            },
            onCancel = { manager.cancel(it.id) },
            onDelete = {
                manager.delete(it)
                refreshStorage()
            },
            onSelect = {
                manager.select(it)
                refreshStorage()
            },
        )
    }
}

@Composable
private fun ModelGroupSection(
    title: String,
    models: List<CatalogModel>,
    states: Map<String, ModelDownloadState>,
    activeId: String?,
    customUrlExpanded: Set<String>,
    customUrls: Map<String, String>,
    onToggleCustomUrl: (String) -> Unit,
    onCustomUrlChange: (String, String) -> Unit,
    onDownload: (CatalogModel) -> Unit,
    onCancel: (CatalogModel) -> Unit,
    onDelete: (CatalogModel) -> Unit,
    onSelect: (CatalogModel) -> Unit,
) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleLarge,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.semantics { heading(); contentDescription = title },
    )
    models.forEach { model ->
        ModelCard(
            model = model,
            state = states[model.id] ?: defaultState(model),
            selected = activeId == model.id,
            customUrlExpanded = model.id in customUrlExpanded,
            customUrl = customUrls[model.id].orEmpty(),
            onToggleCustomUrl = { onToggleCustomUrl(model.id) },
            onCustomUrlChange = { onCustomUrlChange(model.id, it) },
            onDownload = { onDownload(model) },
            onCancel = { onCancel(model) },
            onDelete = { onDelete(model) },
            onSelect = { onSelect(model) },
        )
    }
}

private fun defaultState(model: CatalogModel): ModelDownloadState =
    if (model.source is ModelSource.Builtin) {
        ModelDownloadState.Downloaded
    } else {
        ModelDownloadState.NotDownloaded
    }

@Composable
private fun ModelCard(
    model: CatalogModel,
    state: ModelDownloadState,
    selected: Boolean,
    customUrlExpanded: Boolean,
    customUrl: String,
    onToggleCustomUrl: () -> Unit,
    onCustomUrlChange: (String) -> Unit,
    onDownload: () -> Unit,
    onCancel: () -> Unit,
    onDelete: () -> Unit,
    onSelect: () -> Unit,
) {
    val badge = statusBadge(state)
    val sizeLabel = if (model.approximateBytes > 0L) {
        ModelSizeFormatter.formatBytes(model.approximateBytes)
    } else {
        stringResource(R.string.models_size_builtin)
    }

    Card(
        shape = SettingsChrome.CardShape,
        colors = CardDefaults.cardColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        ),
        elevation = CardDefaults.cardElevation(defaultElevation = 0.dp),
        modifier = Modifier
            .fillMaxWidth()
            .semantics {
                contentDescription = "${model.title}. $badge. Размер $sizeLabel"
            },
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = model.title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            Text(
                text = model.description,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = stringResource(R.string.models_size_label, sizeLabel),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Text(
                text = badge,
                style = MaterialTheme.typography.labelLarge,
                color = when (state) {
                    is ModelDownloadState.Error -> MaterialTheme.colorScheme.secondary
                    ModelDownloadState.Downloaded -> MaterialTheme.colorScheme.primary
                    else -> MaterialTheme.colorScheme.onSurface
                },
                modifier = Modifier.semantics {
                    liveRegion = LiveRegionMode.Polite
                    contentDescription = "Статус модели: $badge"
                },
            )

            if (state is ModelDownloadState.Downloading) {
                val progress = (state.percent ?: 0) / 100f
                LinearProgressIndicator(
                    progress = { if (state.percent != null) progress else 0f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .semantics {
                            contentDescription = "Прогресс загрузки ${state.percent ?: 0} процентов"
                        },
                )
            }

            if (model.source is ModelSource.Downloadable) {
                TextButton(onClick = onToggleCustomUrl) {
                    Text(
                        text = stringResource(
                            if (customUrlExpanded) R.string.models_custom_url_hide
                            else R.string.models_custom_url_show,
                        ),
                    )
                }
                AnimatedVisibility(visible = customUrlExpanded) {
                    OutlinedTextField(
                        value = customUrl,
                        onValueChange = onCustomUrlChange,
                        label = { Text(stringResource(R.string.models_custom_url_label)) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .semantics { contentDescription = "Свой URL для модели ${model.title}" },
                        singleLine = true,
                    )
                }
            }

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier.fillMaxWidth(),
            ) {
                when (state) {
                    is ModelDownloadState.Downloading -> {
                        OutlinedButton(
                            onClick = onCancel,
                            modifier = Modifier.semantics {
                                contentDescription = "Отменить загрузку ${model.title}"
                            },
                        ) {
                            Text(stringResource(R.string.models_action_cancel))
                        }
                    }
                    ModelDownloadState.NotDownloaded, is ModelDownloadState.Error -> {
                        if (model.source is ModelSource.Downloadable) {
                            Button(
                                onClick = onDownload,
                                modifier = Modifier.semantics {
                                    contentDescription = "Скачать ${model.title}"
                                },
                            ) {
                                Text(stringResource(R.string.models_action_download))
                            }
                        }
                    }
                    ModelDownloadState.Downloaded -> {
                        if (model.source is ModelSource.Downloadable) {
                            OutlinedButton(
                                onClick = onDelete,
                                modifier = Modifier.semantics {
                                    contentDescription = "Удалить ${model.title}"
                                },
                            ) {
                                Text(stringResource(R.string.models_action_delete))
                            }
                        }
                        val sttRuntimeReady = model.group != ModelGroup.STT ||
                            (
                                SttEngineResolver.isSelectableAsActiveStt(model.id, storage = null) &&
                                    (
                                        model.id == ModelCatalog.SYSTEM_STT_ID ||
                                            model.id == ModelCatalog.TINYASR_EN_RU_UK_ID
                                        )
                                )
                        if (model.group == ModelGroup.STT && !sttRuntimeReady) {
                            val pendingLabel = stringResource(R.string.models_stt_runtime_pending)
                            Text(
                                text = pendingLabel,
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.semantics {
                                    contentDescription = pendingLabel
                                },
                            )
                            Button(
                                onClick = {},
                                enabled = false,
                                modifier = Modifier.semantics {
                                    contentDescription =
                                        "Активация ${model.title} недоступна: движок в разработке"
                                },
                            ) {
                                Text(stringResource(R.string.models_action_select_unavailable))
                            }
                        } else {
                            Button(
                                onClick = onSelect,
                                enabled = !selected,
                                modifier = Modifier.semantics {
                                    contentDescription = if (selected) {
                                        "Модель ${model.title} уже выбрана"
                                    } else {
                                        "Выбрать ${model.title}"
                                    }
                                },
                            ) {
                                Text(
                                    text = if (selected) {
                                        stringResource(R.string.models_action_selected)
                                    } else {
                                        stringResource(R.string.models_action_select)
                                    },
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun statusBadge(state: ModelDownloadState): String = when (state) {
    ModelDownloadState.NotDownloaded -> stringResource(R.string.models_status_not_downloaded)
    is ModelDownloadState.Downloading -> stringResource(
        R.string.models_status_downloading,
        state.percent ?: 0,
    )
    ModelDownloadState.Downloaded -> stringResource(R.string.models_status_downloaded)
    is ModelDownloadState.Error -> stringResource(R.string.models_status_error)
}
