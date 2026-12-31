package ru.vox.assistant.ui.settings

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch
import ru.vox.assistant.R
import ru.vox.assistant.VoxApp
import ru.vox.assistant.mcp.McpServerMeta
import ru.vox.assistant.mcp.McpStatus
import ru.vox.assistant.ui.common.storageReady
import ru.vox.assistant.ui.components.CompactDeleteIconButton
import ru.vox.assistant.ui.components.CompactListRow
import ru.vox.assistant.ui.components.VoxAbovePillFab
import ru.vox.assistant.ui.components.VoxCompactListStyle
import ru.vox.assistant.ui.navigation.VoxNavigation

@Suppress("LongMethod")
@Composable
fun McpServersScreen(onOpenServer: (String) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val store = (context.applicationContext as VoxApp).mcpServerStore
    if (!storageReady(store.loadState, store::load)) return
    val scope = rememberCoroutineScope()
    val servers by store.servers.collectAsState()
    var pendingDelete by remember { mutableStateOf<McpServerMeta?>(null) }

    Box(modifier = modifier.fillMaxSize()) {
        if (servers.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(SettingsChrome.ScreenContentPadding),
            ) {
                Text(
                    text = stringResource(R.string.settings_mcp_screen_hint),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = stringResource(R.string.settings_mcp_empty),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 24.dp),
                )
            }
        } else {
            LazyColumn(
                modifier = Modifier.fillMaxSize(),
                contentPadding = androidx.compose.foundation.layout.PaddingValues(
                    start = SettingsChrome.SCREEN_HORIZONTAL_DP.dp,
                    end = SettingsChrome.SCREEN_HORIZONTAL_DP.dp,
                    top = 8.dp,
                    bottom = VoxCompactListStyle.LIST_FAB_CLEARANCE_DP.dp,
                ),
            ) {
                item {
                    Text(
                        text = stringResource(R.string.settings_mcp_screen_hint),
                        style = MaterialTheme.typography.bodyLarge,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier
                            .padding(bottom = 12.dp)
                            .semantics { heading() },
                    )
                }
                item {
                    SettingsGroupCard {
                        servers.forEachIndexed { index, server ->
                            val statusText = statusText(server)
                            CompactListRow(
                                title = server.name.ifBlank { server.url },
                                subtitle = statusText,
                                onClick = { onOpenServer(server.id) },
                                rowContentDescription = stringResource(
                                    R.string.settings_mcp_row_a11y,
                                    server.name.ifBlank { server.url },
                                    statusText,
                                ),
                                trailing = {
                                    CompactDeleteIconButton(
                                        itemLabel = server.name.ifBlank { server.url },
                                        onClick = { pendingDelete = server },
                                    )
                                },
                            )
                            if (index < servers.lastIndex) {
                                androidx.compose.material3.HorizontalDivider(
                                    modifier = Modifier.padding(
                                        start = SettingsChrome.DIVIDER_INSET_DP.dp,
                                    ),
                                    color = MaterialTheme.colorScheme.outlineVariant,
                                )
                            }
                        }
                    }
                }
            }
        }

        VoxAbovePillFab(
            onClick = { onOpenServer(VoxNavigation.NEW_ITEM_ID) },
            contentDescription = stringResource(R.string.settings_mcp_add_fab_a11y),
            modifier = Modifier.align(Alignment.BottomEnd),
        )
    }

    pendingDelete?.let { server ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text(stringResource(R.string.settings_mcp_delete_title)) },
            text = {
                Text(
                    stringResource(
                        R.string.settings_mcp_delete_body,
                        server.name.ifBlank { server.url },
                    ),
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        scope.launch { store.delete(server.id) }
                        pendingDelete = null
                    },
                ) {
                    Text(stringResource(R.string.settings_mcp_delete_confirm))
                }
            },
            dismissButton = {
                TextButton(onClick = { pendingDelete = null }) {
                    Text(stringResource(R.string.settings_mcp_delete_cancel))
                }
            },
        )
    }
}

@Composable
private fun statusText(server: McpServerMeta): String = when {
    !server.enabled || server.lastStatus == McpStatus.DISABLED ->
        stringResource(R.string.settings_mcp_status_disabled)
    server.lastStatus == McpStatus.CONNECTED ->
        stringResource(R.string.settings_mcp_status_connected, server.cachedTools.size)
    server.lastStatus == McpStatus.ERROR ->
        stringResource(R.string.settings_mcp_status_error)
    else -> stringResource(R.string.settings_mcp_status_unknown)
}
