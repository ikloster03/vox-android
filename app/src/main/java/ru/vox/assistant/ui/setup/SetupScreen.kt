package ru.vox.assistant.ui.setup

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import android.provider.Settings.Secure
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import ru.vox.assistant.BuildConfig
import ru.vox.assistant.R
import ru.vox.assistant.ui.settings.SettingsChrome
import ru.vox.assistant.ui.settings.SettingsGroupCard
import ru.vox.feature.a11y.VoxAccessibilityService

@Composable
fun SetupScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var micGranted by remember { mutableStateOf(hasMicPermission(context)) }
    var contactsGranted by remember { mutableStateOf(hasContactsPermission(context)) }
    var phoneGranted by remember { mutableStateOf(hasCallPermission(context)) }
    var a11yEnabled by remember { mutableStateOf(isAccessibilityEnabled(context)) }
    var assistantHint by remember { mutableStateOf(readAssistantComponent(context)) }

    val micLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> micGranted = granted }
    val contactsLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> contactsGranted = granted }
    val phoneLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted -> phoneGranted = granted }

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                micGranted = hasMicPermission(context)
                contactsGranted = hasContactsPermission(context)
                phoneGranted = hasCallPermission(context)
                a11yEnabled = isAccessibilityEnabled(context)
                assistantHint = readAssistantComponent(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val assistantOk = assistantHint.contains("vox", ignoreCase = true)
    // HyperOS/battery is advisory (never auto-detected) — exclude from N/M summary.
    val summaryItems = listOf(
        SetupStatus.Item("assistant", assistantOk, assistantHint.ifBlank { null }),
        SetupStatus.Item("a11y", a11yEnabled),
        SetupStatus.Item("mic", micGranted),
        SetupStatus.Item("contacts", contactsGranted),
        SetupStatus.Item("phone", phoneGranted),
    )
    val summary = SetupStatus.summarize(summaryItems)
    val summaryConnected = stringResource(
        R.string.setup_summary_connected,
        summary.connectedCount,
        summary.totalCount,
    )
    val summaryRequired = stringResource(R.string.setup_summary_required, summary.requiredCount)
    val summaryTalkBack = if (summary.requiredCount > 0) {
        "$summaryConnected. $summaryRequired"
    } else {
        summaryConnected
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .navigationBarsPadding()
            .padding(SettingsChrome.ScreenContentPadding)
            .padding(bottom = 8.dp),
        verticalArrangement = Arrangement.spacedBy(SettingsChrome.GROUP_SPACING_DP.dp),
    ) {
        Text(
            text = stringResource(R.string.setup_hint_talkback),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        SettingsGroupCard {
            Column(
                modifier = Modifier
                    .padding(16.dp)
                    .semantics(mergeDescendants = true) {
                        contentDescription = summaryTalkBack
                    },
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                Text(
                    text = summaryConnected,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                )
                if (summary.requiredCount > 0) {
                    Text(
                        text = summaryRequired,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.secondary,
                    )
                }
            }
        }

        PermissionCard(
            title = stringResource(R.string.setup_assistant),
            connected = assistantOk,
            detail = assistantHint.ifBlank { "не задан" },
            enabledWording = false,
            actionLabel = if (assistantOk) {
                stringResource(R.string.setup_action_configure)
            } else {
                stringResource(R.string.setup_open_settings)
            },
            accentAction = !assistantOk,
            onAction = { openVoiceInputSettings(context) },
        )

        PermissionCard(
            title = stringResource(R.string.setup_a11y),
            connected = a11yEnabled,
            detail = null,
            enabledWording = true,
            actionLabel = if (a11yEnabled) {
                stringResource(R.string.setup_action_configure)
            } else {
                stringResource(R.string.setup_open_settings)
            },
            accentAction = !a11yEnabled,
            onAction = {
                context.startActivity(
                    Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                )
            },
            footer = {
                Text(
                    text = stringResource(R.string.setup_a11y_restricted_hint),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.semantics {
                        contentDescription =
                            "Подсказка про ограниченные настройки спецвозможностей на Android 13 и HyperOS"
                    },
                )
                TextButton(
                    onClick = { openAppDetails(context) },
                    modifier = Modifier
                        .heightIn(min = 48.dp)
                        .semantics {
                            contentDescription =
                                "Открыть экран «О приложении» для разрешения настроек с ограниченным доступом"
                        },
                ) {
                    Text(stringResource(R.string.setup_open_app_details))
                }
            },
        )

        PermissionCard(
            title = stringResource(R.string.setup_mic),
            connected = micGranted,
            detail = null,
            actionLabel = if (micGranted) {
                stringResource(R.string.setup_action_configure)
            } else {
                stringResource(R.string.setup_action_request)
            },
            accentAction = !micGranted,
            onAction = {
                if (micGranted) openAppDetails(context)
                else micLauncher.launch(Manifest.permission.RECORD_AUDIO)
            },
        )

        PermissionCard(
            title = stringResource(R.string.setup_contacts),
            connected = contactsGranted,
            detail = null,
            actionLabel = if (contactsGranted) {
                stringResource(R.string.setup_action_configure)
            } else {
                stringResource(R.string.setup_action_request)
            },
            accentAction = !contactsGranted,
            onAction = {
                if (contactsGranted) openAppDetails(context)
                else contactsLauncher.launch(Manifest.permission.READ_CONTACTS)
            },
        )

        PermissionCard(
            title = stringResource(R.string.setup_phone),
            connected = phoneGranted,
            detail = null,
            actionLabel = if (phoneGranted) {
                stringResource(R.string.setup_action_configure)
            } else {
                stringResource(R.string.setup_action_request)
            },
            accentAction = !phoneGranted,
            onAction = {
                if (phoneGranted) openAppDetails(context)
                else phoneLauncher.launch(Manifest.permission.CALL_PHONE)
            },
        )

        PermissionCard(
            title = stringResource(R.string.setup_hyperos),
            connected = false,
            detail = "Разрешите автозапуск и отключите ограничение батареи для Vox",
            actionLabel = stringResource(R.string.setup_open_settings),
            accentAction = true,
            onAction = { openHyperOsHints(context) },
        )

        Text(
            text = "Vox v${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.semantics {
                contentDescription =
                    "Версия приложения Vox ${BuildConfig.VERSION_NAME}, код ${BuildConfig.VERSION_CODE}"
            },
        )
    }
}

@Composable
private fun PermissionCard(
    title: String,
    connected: Boolean,
    detail: String?,
    actionLabel: String,
    accentAction: Boolean,
    onAction: () -> Unit,
    enabledWording: Boolean = false,
    footer: (@Composable () -> Unit)? = null,
) {
    val context = LocalContext.current
    val strings: (Int) -> String = { id -> context.getString(id) }
    val status = SetupStatus.statusLabel(connected, enabledWording, strings)
    val talkBack = SetupStatus.talkBackDescription(
        title,
        connected,
        detail,
        enabledWording,
        strings,
    )
    val statusOk = stringResource(R.string.status_ok)
    val statusMissing = stringResource(R.string.status_missing)
    SettingsGroupCard(
        modifier = Modifier.semantics(mergeDescendants = true) {
            contentDescription = talkBack
        },
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleLarge,
                color = MaterialTheme.colorScheme.onSurface,
            )
            StatusBadge(connected = connected, label = status)
            if (!detail.isNullOrBlank() &&
                !detail.equals(status, ignoreCase = true) &&
                detail != statusOk &&
                detail != statusMissing
            ) {
                Text(
                    text = detail,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
            if (accentAction) {
                Button(
                    onClick = onAction,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .semantics { contentDescription = "$actionLabel: $title" },
                ) {
                    Text(actionLabel)
                }
            } else {
                OutlinedButton(
                    onClick = onAction,
                    modifier = Modifier
                        .fillMaxWidth()
                        .heightIn(min = 48.dp)
                        .semantics { contentDescription = "$actionLabel: $title" },
                ) {
                    Text(actionLabel)
                }
            }
            footer?.invoke()
        }
    }
}

@Composable
private fun StatusBadge(
    connected: Boolean,
    label: String,
) {
    val bg = if (connected) {
        MaterialTheme.colorScheme.primary.copy(alpha = 0.18f)
    } else {
        MaterialTheme.colorScheme.error.copy(alpha = 0.16f)
    }
    val fg = if (connected) {
        MaterialTheme.colorScheme.primary
    } else {
        MaterialTheme.colorScheme.error
    }
    val icon = if (connected) Icons.Rounded.CheckCircle else Icons.Rounded.Warning
    Row(
        modifier = Modifier
            .clip(RoundedCornerShape(percent = 50))
            .background(bg)
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = fg,
            modifier = Modifier.size(18.dp),
        )
        Text(
            text = label,
            style = MaterialTheme.typography.labelLarge,
            color = fg,
        )
    }
}

private fun hasMicPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
        PackageManager.PERMISSION_GRANTED

private fun hasContactsPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
        PackageManager.PERMISSION_GRANTED

private fun hasCallPermission(context: Context): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.CALL_PHONE) ==
        PackageManager.PERMISSION_GRANTED

private fun isAccessibilityEnabled(context: Context): Boolean {
    if (VoxAccessibilityService.instance != null) return true
    val enabled = Secure.getString(context.contentResolver, Secure.ENABLED_ACCESSIBILITY_SERVICES).orEmpty()
    return enabled.contains(context.packageName, ignoreCase = true) &&
        enabled.contains("VoxAccessibilityService", ignoreCase = true)
}

private fun readAssistantComponent(context: Context): String {
    val keys = listOf("voice_interaction_service", "assistant", "voice_assistant")
    for (key in keys) {
        val value = runCatching { Secure.getString(context.contentResolver, key) }.getOrNull()
        if (!value.isNullOrBlank()) return value
    }
    return ""
}

private fun openVoiceInputSettings(context: Context) {
    val intents = listOf(
        Intent("android.settings.VOICE_INPUT_SETTINGS"),
        Intent(Settings.ACTION_VOICE_INPUT_SETTINGS),
        Intent(Settings.ACTION_MANAGE_DEFAULT_APPS_SETTINGS),
    )
    for (intent in intents) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (intent.resolveActivity(context.packageManager) != null) {
            context.startActivity(intent)
            return
        }
    }
    openAppDetails(context)
}

private fun openAppDetails(context: Context) {
    context.startActivity(
        Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.fromParts("package", context.packageName, null),
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
    )
}

private fun openHyperOsHints(context: Context) {
    val candidates = listOf(
        Intent().setClassName(
            "com.miui.securitycenter",
            "com.miui.permcenter.autostart.AutoStartManagementActivity",
        ),
        Intent("miui.intent.action.OP_AUTO_START").addCategory(Intent.CATEGORY_DEFAULT),
        Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS),
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null)),
    )
    for (intent in candidates) {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (intent.resolveActivity(context.packageManager) != null) {
            runCatching { context.startActivity(intent) }
            return
        }
    }
}
