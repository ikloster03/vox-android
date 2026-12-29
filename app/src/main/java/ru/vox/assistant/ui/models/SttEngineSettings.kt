package ru.vox.assistant.ui.models

import android.text.format.Formatter
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ru.vox.assistant.R
import ru.vox.assistant.VoxApp
import ru.vox.assistant.data.models.CatalogModel
import ru.vox.assistant.data.models.DownloadStartResult
import ru.vox.assistant.data.models.ModelCatalog
import ru.vox.assistant.data.models.ModelDownloadErrorKind
import ru.vox.assistant.data.models.ModelDownloadState
import ru.vox.assistant.data.models.SttEngineResolver
import ru.vox.assistant.data.models.TinyAsrModelPack
import ru.vox.assistant.ui.components.CompactActionIconButton
import ru.vox.assistant.ui.components.CompactDeleteIconButton
import ru.vox.assistant.ui.components.VoxCompactListStyle
import ru.vox.assistant.ui.settings.SettingsChrome
import ru.vox.assistant.ui.settings.SettingsGroupCard
import ru.vox.core.debug.VoxDebugLog

private const val TINYASR_SOURCE_URL = "https://github.com/dkaraush/tinyasr"

/** Models shown by [SttEngineSettings] instead of the generic catalog cards. */
internal val STT_ENGINE_CHOICES = setOf(ModelCatalog.SYSTEM_STT_ID, TinyAsrModelPack.MODEL_ID)

/** Compact STT engine selector with the TinyASR model download row. */
@Composable
internal fun SttEngineSettings(
    app: VoxApp,
    onChanged: () -> Unit,
) {
    val context = LocalContext.current
    val uriHandler = LocalUriHandler.current
    val manager = app.modelDownloadManager
    val prefs = app.modelPreferences
    val storage = app.modelStorage
    val system = remember { ModelCatalog.find(ModelCatalog.SYSTEM_STT_ID)!! }
    val tinyAsr = remember { ModelCatalog.find(TinyAsrModelPack.MODEL_ID)!! }
    val runtimeReady = remember { SttEngineResolver.isSelectableAsActiveStt(tinyAsr.id) }

    val states by manager.downloadStates.collectAsState()
    val state = states[tinyAsr.id] ?: ModelDownloadState.NotDownloaded
    val downloaded = state is ModelDownloadState.Downloaded
    val downloading = state is ModelDownloadState.Downloading

    var active by remember { mutableStateOf(SttEngineResolver.resolveActiveSttModelId(prefs, storage)) }
    var blockedByWifi by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }

    LaunchedEffect(downloaded, downloading) {
        active = SttEngineResolver.resolveActiveSttModelId(prefs, storage)
        onChanged()
    }

    fun select(model: CatalogModel) {
        manager.select(model)
        active = prefs.activeSttModelId
        onChanged()
    }

    fun download() {
        blockedByWifi = !manager.canStartDownload()
        if (blockedByWifi) return
        // Keeps downloading when the user leaves this screen.
        app.applicationScope.launch {
            blockedByWifi = manager.download(tinyAsr) == DownloadStartResult.BlockedByWifiGuard
        }
    }

    val sizeLabel = remember(downloaded) {
        val bytes = if (downloaded) TinyAsrModelPack.bytesOnDisk(storage) else tinyAsr.approximateBytes
        Formatter.formatShortFileSize(context, bytes)
    }

    Text(
        text = stringResource(R.string.stt_engine_title),
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onBackground,
        modifier = Modifier.semantics { heading() },
    )

    SettingsGroupCard {
        Column(Modifier.selectableGroup()) {
            EngineOption(
                title = stringResource(R.string.stt_engine_system),
                subtitle = stringResource(R.string.stt_engine_system_hint),
                selected = active == system.id,
                enabled = true,
                onSelect = { select(system) },
            )
            EngineDivider()
            EngineOption(
                title = stringResource(R.string.stt_engine_tinyasr),
                subtitle = stringResource(
                    when {
                        !runtimeReady -> R.string.stt_engine_tinyasr_unavailable
                        downloaded -> R.string.stt_engine_tinyasr_hint
                        else -> R.string.stt_engine_tinyasr_needs_model
                    },
                ),
                selected = active == tinyAsr.id,
                enabled = runtimeReady && downloaded,
                onSelect = { select(tinyAsr) },
            )
        }

        if (runtimeReady || downloaded || downloading) {
            EngineDivider()
            val modelTitle = stringResource(R.string.stt_model_title, TinyAsrModelPack.MODEL_NAME)
            val error = (state as? ModelDownloadState.Error)?.kind
            val status = when {
                state is ModelDownloadState.Downloading -> stringResource(
                    R.string.stt_model_status,
                    stringResource(R.string.models_status_downloading, state.percent ?: 0),
                    sizeLabel,
                )
                downloaded -> stringResource(
                    R.string.stt_model_status,
                    stringResource(R.string.models_status_downloaded),
                    sizeLabel,
                )
                blockedByWifi -> stringResource(R.string.stt_model_wifi_required)
                error != null -> stringResource(
                    when (error) {
                        ModelDownloadErrorKind.CANCELLED -> R.string.stt_model_cancelled
                        ModelDownloadErrorKind.INTEGRITY -> R.string.stt_model_error_integrity
                        ModelDownloadErrorKind.STORAGE -> R.string.stt_model_error_storage
                        ModelDownloadErrorKind.HTTP, ModelDownloadErrorKind.OTHER ->
                            R.string.stt_model_error_network
                    },
                )
                else -> stringResource(
                    R.string.stt_model_status,
                    stringResource(R.string.models_status_not_downloaded),
                    sizeLabel,
                )
            }
            Row(
                modifier = rowModifier(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                RowText(
                    title = modelTitle,
                    subtitle = status,
                    modifier = Modifier
                        .weight(1f)
                        .semantics(mergeDescendants = true) {
                            // Announce settled states only; per-percent progress would flood TalkBack.
                            if (!downloading) liveRegion = LiveRegionMode.Polite
                        },
                )
                when {
                    downloading -> CompactActionIconButton(
                        icon = Icons.Rounded.Close,
                        contentDescription = stringResource(R.string.on_device_llm_cancel),
                        onClick = { manager.cancel(tinyAsr.id) },
                    )
                    downloaded -> CompactDeleteIconButton(
                        itemLabel = modelTitle,
                        contentDescriptionPrefix = stringResource(R.string.models_action_delete),
                        onClick = { confirmDelete = true },
                    )
                    else -> CompactActionIconButton(
                        icon = if (error != null) Icons.Rounded.Refresh else Icons.Rounded.Download,
                        contentDescription = stringResource(R.string.stt_model_download_a11y, modelTitle),
                        onClick = ::download,
                    )
                }
            }
            if (state is ModelDownloadState.Downloading) {
                LinearProgressIndicator(
                    progress = { (state.percent ?: 0) / 100f },
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(start = 16.dp, end = 16.dp, bottom = 12.dp),
                )
            }
        }

        EngineDivider()
        Row(modifier = rowModifier(), verticalAlignment = Alignment.CenterVertically) {
            RowText(
                title = stringResource(R.string.stt_tinyasr_license_title),
                subtitle = stringResource(R.string.stt_tinyasr_license_hint),
                modifier = Modifier
                    .weight(1f)
                    .semantics(mergeDescendants = true) {},
            )
            CompactActionIconButton(
                icon = Icons.AutoMirrored.Rounded.OpenInNew,
                contentDescription = stringResource(R.string.stt_tinyasr_source_a11y),
                onClick = {
                    try {
                        uriHandler.openUri(TINYASR_SOURCE_URL)
                    } catch (e: IllegalArgumentException) {
                        VoxDebugLog.w("Models", "cannot open link: ${e.stackTraceToString()}")
                    }
                },
            )
        }
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.on_device_llm_delete_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.on_device_llm_delete_body,
                        stringResource(R.string.stt_model_title, TinyAsrModelPack.MODEL_NAME),
                    ),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    if (!manager.delete(tinyAsr)) VoxDebugLog.w("Models", "delete failed id=${tinyAsr.id}")
                    active = prefs.activeSttModelId
                    onChanged()
                }) {
                    Text(stringResource(R.string.on_device_llm_delete_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) {
                    Text(stringResource(R.string.on_device_llm_delete_cancel))
                }
            },
        )
    }
}

private fun rowModifier(): Modifier = Modifier
    .fillMaxWidth()
    .defaultMinSize(minHeight = VoxCompactListStyle.MIN_TOUCH_DP.dp)
    .padding(
        horizontal = VoxCompactListStyle.ROW_HORIZONTAL_DP.dp,
        vertical = VoxCompactListStyle.ROW_VERTICAL_DP.dp,
    )

@Composable
private fun EngineOption(
    title: String,
    subtitle: String,
    selected: Boolean,
    enabled: Boolean,
    onSelect: () -> Unit,
) {
    Row(
        modifier = Modifier
            .selectable(selected = selected, enabled = enabled, role = Role.RadioButton, onClick = onSelect)
            .then(rowModifier()),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        RadioButton(selected = selected, onClick = null, enabled = enabled)
        RowText(title, subtitle, Modifier.weight(1f))
    }
}

@Composable
private fun RowText(title: String, subtitle: String, modifier: Modifier = Modifier) {
    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Text(
            text = title,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun EngineDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(start = SettingsChrome.DIVIDER_INSET_DP.dp),
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}
