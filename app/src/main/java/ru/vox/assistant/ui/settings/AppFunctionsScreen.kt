package ru.vox.assistant.ui.settings

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import ru.vox.assistant.R
import ru.vox.assistant.VoxApp
import ru.vox.assistant.appfunctions.AppFunctionApp
import ru.vox.assistant.appfunctions.AppFunctionsCatalog
import ru.vox.assistant.appfunctions.AppFunctionsSnapshot
import ru.vox.assistant.appfunctions.AppFunctionsStatus
import ru.vox.assistant.data.systemapi.SystemApiKind
import ru.vox.assistant.data.systemapi.SystemApiStatus
import ru.vox.assistant.ui.components.CompactListRow

@Composable
fun AppFunctionsScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val app = context.applicationContext as VoxApp
    val enabledMap by app.systemApiPreferences.enabled.collectAsState()
    val enabled = enabledMap[SystemApiKind.APP_FUNCTIONS] ?: true
    var refreshTick by remember { mutableIntStateOf(0) }
    var scanning by remember { mutableStateOf(true) }
    var snapshot by remember { mutableStateOf<AppFunctionsSnapshot?>(null) }
    var details by remember { mutableStateOf<AppFunctionApp?>(null) }

    LaunchedEffect(refreshTick) {
        scanning = true
        snapshot = withContext(Dispatchers.IO) {
            AppFunctionsCatalog.scan(context.applicationContext)
        }
        scanning = false
    }

    val current = snapshot
    val status = if (current == null) {
        null
    } else {
        AppFunctionsStatus.resolve(
            enabled = enabled,
            sdkInt = current.sdkInt,
            managerAvailable = current.managerAvailable,
            permissionGranted = current.permissionGranted,
        )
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
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                Text(
                    text = stringResource(R.string.app_functions_status_heading),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.semantics { heading() },
                )
                Text(
                    text = statusHeadline(status, scanning),
                    style = MaterialTheme.typography.bodyLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                Text(
                    text = statusDetails(current, scanning),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
                val refreshA11y = stringResource(R.string.app_functions_refresh_a11y)
                Button(
                    onClick = { refreshTick++ },
                    enabled = !scanning,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .semantics { contentDescription = refreshA11y },
                ) {
                    Text(stringResource(R.string.app_functions_refresh))
                }
            }
        }

        Text(
            text = stringResource(R.string.app_functions_list_heading),
            style = MaterialTheme.typography.titleSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.semantics { heading() },
        )

        val apps = current?.apps.orEmpty()
        if (!scanning && apps.isEmpty()) {
            Text(
                text = stringResource(R.string.app_functions_empty),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else if (apps.isNotEmpty()) {
            SettingsGroupCard {
                apps.forEachIndexed { index, item ->
                    val subtitle = item.packageName
                    val a11y = stringResource(
                        R.string.app_functions_row_a11y,
                        item.appLabel,
                        item.packageName,
                    )
                    CompactListRow(
                        title = item.appLabel,
                        subtitle = subtitle,
                        onClick = { details = item },
                        rowContentDescription = a11y,
                    )
                    if (index < apps.lastIndex) {
                        HorizontalDivider(
                            modifier = Modifier.padding(start = SettingsChrome.DIVIDER_INSET_DP.dp),
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                    }
                }
            }
        }
    }

    details?.let { item ->
        val functionsText = if (item.functions.isEmpty()) {
            stringResource(R.string.app_functions_details_no_functions)
        } else {
            item.functions.joinToString("\n") { fn ->
                if (fn.description.isBlank()) fn.id else "${fn.id} — ${fn.description}"
            }
        }
        AlertDialog(
            onDismissRequest = { details = null },
            title = { Text(item.appLabel) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        text = stringResource(R.string.app_functions_details_package, item.packageName),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.app_functions_details_service, item.serviceName),
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                    Text(
                        text = stringResource(R.string.app_functions_details_functions),
                        style = MaterialTheme.typography.titleSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        text = functionsText,
                        color = MaterialTheme.colorScheme.onSurface,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { details = null },
                    modifier = Modifier.heightIn(min = 48.dp),
                ) {
                    Text(stringResource(R.string.app_functions_details_close))
                }
            },
        )
    }
}

@Composable
private fun statusHeadline(status: SystemApiStatus?, scanning: Boolean): String {
    if (scanning && status == null) return stringResource(R.string.app_functions_scanning)
    return stringResource(
        when (status) {
            SystemApiStatus.WORKING -> R.string.system_api_status_working
            SystemApiStatus.NO_PERMISSION -> R.string.system_api_status_no_permission
            SystemApiStatus.DISABLED -> R.string.system_api_status_disabled
            SystemApiStatus.UNAVAILABLE, null -> R.string.system_api_status_unavailable
        },
    )
}

@Composable
private fun statusDetails(snapshot: AppFunctionsSnapshot?, scanning: Boolean): String {
    if (snapshot == null) {
        return stringResource(
            if (scanning) R.string.app_functions_scanning else R.string.app_functions_empty,
        )
    }
    val sdkOk = snapshot.sdkInt >= AppFunctionsStatus.MIN_SDK
    val sdkLine = stringResource(
        if (sdkOk) R.string.app_functions_status_sdk_ok else R.string.app_functions_status_sdk_low,
        snapshot.sdkInt,
    )
    val managerLine = stringResource(
        if (snapshot.managerAvailable) {
            R.string.app_functions_status_manager_yes
        } else {
            R.string.app_functions_status_manager_no
        },
    )
    val permissionLine = stringResource(
        if (snapshot.permissionGranted) {
            R.string.app_functions_status_permission_yes
        } else {
            R.string.app_functions_status_permission_no
        },
    )
    val countLine = stringResource(R.string.app_functions_status_count, snapshot.apps.size)
    return listOf(sdkLine, managerLine, permissionLine, countLine).joinToString("\n")
}
