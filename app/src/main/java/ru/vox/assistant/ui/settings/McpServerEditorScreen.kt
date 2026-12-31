package ru.vox.assistant.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import java.util.UUID
import kotlinx.coroutines.launch
import ru.vox.assistant.R
import ru.vox.assistant.VoxApp
import ru.vox.assistant.mcp.McpResult
import ru.vox.assistant.mcp.McpServerMeta
import ru.vox.assistant.mcp.McpStatus
import ru.vox.assistant.mcp.McpToolBridge
import ru.vox.assistant.ui.common.storageReady
import ru.vox.assistant.ui.navigation.VoxNavigation

@Suppress("LongMethod", "CyclomaticComplexMethod")
@Composable
fun McpServerEditorScreen(serverId: String?, onDone: () -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val app = context.applicationContext as VoxApp
    val store = app.mcpServerStore
    if (!storageReady(store.loadState, store::load)) return
    val scope = rememberCoroutineScope()

    val isNew = serverId.isNullOrBlank() || serverId == VoxNavigation.NEW_ITEM_ID
    val existing = if (isNew) null else store.get(serverId!!)

    var name by remember {
        mutableStateOf(existing?.name.orEmpty())
    }
    var url by remember {
        mutableStateOf(existing?.url.orEmpty())
    }
    var enabled by remember {
        mutableStateOf(existing?.enabled ?: true)
    }
    var authHeader by remember {
        mutableStateOf(existing?.authHeaderName ?: "Authorization")
    }
    var token by remember {
        mutableStateOf(if (existing != null) store.tokenFor(existing.id).orEmpty() else "")
    }
    var probeBusy by remember { mutableStateOf(false) }
    var probeMessage by remember { mutableStateOf<String?>(null) }
    var toolsPreview by remember {
        mutableStateOf(existing?.cachedTools.orEmpty())
    }
    var savedId by remember {
        mutableStateOf(existing?.id)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(SettingsChrome.ScreenContentPadding),
        verticalArrangement = Arrangement.spacedBy(SettingsChrome.GROUP_SPACING_DP.dp),
    ) {
        SettingsGroupCard {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.settings_mcp_name)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = { Text(stringResource(R.string.settings_mcp_url)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = stringResource(R.string.settings_mcp_enabled),
                        style = MaterialTheme.typography.bodyLarge,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = enabled,
                        onCheckedChange = { enabled = it },
                        modifier = Modifier.semantics {
                            contentDescription = context.getString(R.string.settings_mcp_enabled)
                        },
                    )
                }
                OutlinedTextField(
                    value = authHeader,
                    onValueChange = { authHeader = it },
                    label = { Text(stringResource(R.string.settings_mcp_auth_header)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = token,
                    onValueChange = { token = it },
                    label = { Text(stringResource(R.string.settings_mcp_auth_token)) },
                    placeholder = { Text(stringResource(R.string.settings_mcp_auth_token_hint)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                Button(
                    onClick = {
                        if (url.isBlank()) return@Button
                        val id = savedId ?: UUID.randomUUID().toString()
                        val meta = McpServerMeta(
                            id = id,
                            name = name.ifBlank { url },
                            url = url.trim(),
                            enabled = enabled,
                            authHeaderName = authHeader.ifBlank { "Authorization" },
                            cachedTools = toolsPreview,
                            lastStatus = if (enabled) {
                                existing?.lastStatus ?: McpStatus.UNKNOWN
                            } else {
                                McpStatus.DISABLED
                            },
                            lastError = existing?.lastError,
                            lastCheckedAt = existing?.lastCheckedAt,
                        )
                        scope.launch {
                            store.upsert(meta, token = token)
                            savedId = id
                            onDone()
                        }
                    },
                    enabled = url.isNotBlank(),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(stringResource(R.string.settings_mcp_save))
                }
                Button(
                    onClick = {
                        if (url.isBlank() || probeBusy) return@Button
                        scope.launch {
                            probeBusy = true
                            probeMessage = null
                            val id = savedId ?: UUID.randomUUID().toString()
                            val meta = McpServerMeta(
                                id = id,
                                name = name.ifBlank { url },
                                url = url.trim(),
                                enabled = enabled,
                                authHeaderName = authHeader.ifBlank { "Authorization" },
                                cachedTools = toolsPreview,
                            )
                            store.upsert(meta, token = token)
                            savedId = id
                            when (val result = McpToolBridge.probeAndCache(store, id)) {
                                is McpResult.Ok -> {
                                    toolsPreview = result.value
                                    probeMessage = context.getString(
                                        R.string.settings_mcp_status_connected,
                                        result.value.size,
                                    )
                                }
                                is McpResult.Err -> {
                                    probeMessage = result.message
                                    toolsPreview = store.get(id)?.cachedTools.orEmpty()
                                }
                            }
                            probeBusy = false
                        }
                    },
                    enabled = url.isNotBlank() && !probeBusy,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        if (probeBusy) {
                            stringResource(R.string.settings_mcp_probe_running)
                        } else {
                            stringResource(R.string.settings_mcp_probe)
                        },
                    )
                }
                probeMessage?.let { msg ->
                    Text(
                        text = msg,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
            }
        }

        SettingsGroupCard {
            Column(
                modifier = Modifier.padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(
                        R.string.settings_mcp_tools_heading,
                        toolsPreview.size,
                    ),
                    style = MaterialTheme.typography.titleMedium,
                )
                if (toolsPreview.isEmpty()) {
                    Text(
                        text = stringResource(R.string.settings_mcp_tools_empty),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                } else {
                    toolsPreview.forEach { tool ->
                        Text(
                            text = tool.name,
                            style = MaterialTheme.typography.bodyLarge,
                        )
                        if (tool.description.isNotBlank()) {
                            Text(
                                text = tool.description,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                    }
                }
            }
        }
    }
}
