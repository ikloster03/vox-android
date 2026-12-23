package ru.vox.assistant.ui.settings

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import ru.vox.assistant.R
import ru.vox.assistant.VoxApp
import ru.vox.assistant.appfunctions.AppFunctionManagerBridge
import ru.vox.assistant.appfunctions.AppFunctionsStatus
import ru.vox.assistant.data.systemapi.SystemApiKind
import ru.vox.assistant.data.systemapi.SystemApiStatus
import ru.vox.assistant.data.systemapi.SystemApiStatusResolver
import ru.vox.assistant.ui.components.CompactListRow
import ru.vox.feature.a11y.VoxAccessibilityService

@Composable
fun SystemApisScreen(
    onOpenAppFunctions: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val app = context.applicationContext as VoxApp
    val prefs = app.systemApiPreferences
    val enabledMap by prefs.enabled.collectAsState()
    val lifecycleOwner = LocalLifecycleOwner.current
    var refreshTick by remember { mutableIntStateOf(0) }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions(),
    ) {
        refreshTick++
    }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) refreshTick++
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    @Suppress("UNUSED_EXPRESSION")
    refreshTick

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(SettingsChrome.ScreenContentPadding),
        verticalArrangement = Arrangement.spacedBy(SettingsChrome.GROUP_SPACING_DP.dp),
    ) {
        Text(
            text = stringResource(R.string.settings_system_apis_screen_hint),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.semantics { heading() },
        )

        SettingsGroupCard {
            SystemApiKind.entries.forEachIndexed { index, kind ->
                val enabled = enabledMap[kind] ?: true
                val granted = isPermissionGranted(context, kind)
                val unavailable = kind == SystemApiKind.APP_FUNCTIONS &&
                    AppFunctionsStatus.isUnavailable(
                        sdkInt = android.os.Build.VERSION.SDK_INT,
                        managerAvailable = AppFunctionManagerBridge.isManagerAvailable(context),
                    )
                val status = SystemApiStatusResolver.resolve(
                    kind = kind,
                    enabled = enabled,
                    permissionGranted = granted,
                    unavailable = unavailable,
                )
                val title = titleFor(kind)
                val statusLabel = statusLabel(status)
                val a11y = stringResource(R.string.system_api_row_a11y, title, statusLabel)
                val toggleA11y = if (enabled) {
                    stringResource(R.string.system_api_toggle_a11y_on, title)
                } else {
                    stringResource(R.string.system_api_toggle_a11y_off, title)
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CompactListRow(
                        title = title,
                        subtitle = statusLabel,
                        onClick = {
                            if (kind == SystemApiKind.APP_FUNCTIONS) {
                                onOpenAppFunctions()
                            } else {
                                when (status) {
                                    SystemApiStatus.NO_PERMISSION -> {
                                        when (kind) {
                                            SystemApiKind.ACCESSIBILITY ->
                                                context.startActivity(
                                                    Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                                                )
                                            SystemApiKind.MEDIA, SystemApiKind.CLOCKS ->
                                                openAppDetails(context)
                                            else -> {
                                                val perms = kind.runtimePermissions.toTypedArray()
                                                if (perms.isNotEmpty()) {
                                                    permissionLauncher.launch(perms)
                                                } else {
                                                    openAppDetails(context)
                                                }
                                            }
                                        }
                                    }
                                    SystemApiStatus.WORKING -> {
                                        Toast.makeText(
                                            context,
                                            context.getString(R.string.system_api_check_ok, title),
                                            Toast.LENGTH_SHORT,
                                        ).show()
                                    }
                                    else -> Unit
                                }
                            }
                        },
                        rowContentDescription = a11y,
                        modifier = Modifier.weight(1f),
                    )
                    Switch(
                        checked = enabled,
                        onCheckedChange = { prefs.setEnabled(kind, it) },
                        modifier = Modifier
                            .padding(end = 8.dp)
                            .semantics { contentDescription = toggleA11y },
                    )
                }
                if (index < SystemApiKind.entries.lastIndex) {
                    HorizontalDivider(
                        modifier = Modifier.padding(start = SettingsChrome.DIVIDER_INSET_DP.dp),
                        color = MaterialTheme.colorScheme.outlineVariant,
                    )
                }
            }
        }
    }
}

@Composable
private fun titleFor(kind: SystemApiKind): String = stringResource(
    when (kind) {
        SystemApiKind.CONTACTS -> R.string.system_api_contacts
        SystemApiKind.CALLS -> R.string.system_api_calls
        SystemApiKind.SMS -> R.string.system_api_sms
        SystemApiKind.CALENDAR -> R.string.system_api_calendar
        SystemApiKind.MEDIA -> R.string.system_api_media
        SystemApiKind.CLOCKS -> R.string.system_api_clocks
        SystemApiKind.ACCESSIBILITY -> R.string.system_api_accessibility
        SystemApiKind.APP_FUNCTIONS -> R.string.system_api_app_functions
    },
)

@Composable
private fun statusLabel(status: SystemApiStatus): String = stringResource(
    when (status) {
        SystemApiStatus.WORKING -> R.string.system_api_status_working
        SystemApiStatus.NO_PERMISSION -> R.string.system_api_status_no_permission
        SystemApiStatus.DISABLED -> R.string.system_api_status_disabled
        SystemApiStatus.UNAVAILABLE -> R.string.system_api_status_unavailable
    },
)

private fun isPermissionGranted(context: Context, kind: SystemApiKind): Boolean = when (kind) {
    SystemApiKind.MEDIA, SystemApiKind.CLOCKS -> true
    SystemApiKind.ACCESSIBILITY -> isAccessibilityEnabled(context)
    SystemApiKind.APP_FUNCTIONS ->
        ru.vox.assistant.appfunctions.AppFunctionsCatalog.hasPermission(context)
    else -> kind.runtimePermissions.all { perm ->
        ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
    }
}

private fun isAccessibilityEnabled(context: Context): Boolean {
    if (VoxAccessibilityService.instance != null) return true
    val expected = "${context.packageName}/${VoxAccessibilityService::class.java.name}"
    val enabled = Settings.Secure.getString(
        context.contentResolver,
        Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
    ).orEmpty()
    return enabled.split(':').any { it.equals(expected, ignoreCase = true) }
}

private fun openAppDetails(context: Context) {
    val intent = Intent(
        Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
        Uri.fromParts("package", context.packageName, null),
    ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
    context.startActivity(intent)
}
