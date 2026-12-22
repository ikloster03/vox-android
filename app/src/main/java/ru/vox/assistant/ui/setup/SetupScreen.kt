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
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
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

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(SettingsChrome.ScreenContentPadding),
        verticalArrangement = Arrangement.spacedBy(SettingsChrome.GROUP_SPACING_DP.dp),
    ) {
        Text(
            text = stringResource(R.string.setup_hint_talkback),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        SettingsGroupCard {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                StatusRow(
                    title = stringResource(R.string.setup_assistant),
                    ok = assistantHint.contains("vox", ignoreCase = true),
                    detail = assistantHint.ifBlank { "не задан" },
                    actionLabel = stringResource(R.string.setup_open_settings),
                    onAction = { openVoiceInputSettings(context) },
                )
                StatusRow(
                    title = stringResource(R.string.setup_a11y),
                    ok = a11yEnabled,
                    detail = if (a11yEnabled) {
                        stringResource(R.string.status_ok)
                    } else {
                        stringResource(R.string.status_missing)
                    },
                    actionLabel = stringResource(R.string.setup_open_settings),
                    onAction = {
                        context.startActivity(
                            Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
                        )
                    },
                )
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
                    modifier = Modifier.semantics {
                        contentDescription =
                            "Открыть экран «О приложении» для разрешения настроек с ограниченным доступом"
                    },
                ) {
                    Text(stringResource(R.string.setup_open_app_details))
                }
            }
        }

        SettingsGroupCard {
            Column(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp),
            ) {
                StatusRow(
                    title = stringResource(R.string.setup_mic),
                    ok = micGranted,
                    detail = if (micGranted) {
                        stringResource(R.string.status_ok)
                    } else {
                        stringResource(R.string.status_missing)
                    },
                    actionLabel = if (micGranted) {
                        stringResource(R.string.setup_open_settings)
                    } else {
                        "Запросить"
                    },
                    onAction = {
                        if (micGranted) {
                            openAppDetails(context)
                        } else {
                            micLauncher.launch(Manifest.permission.RECORD_AUDIO)
                        }
                    },
                )
                StatusRow(
                    title = stringResource(R.string.setup_contacts),
                    ok = contactsGranted,
                    detail = if (contactsGranted) {
                        stringResource(R.string.status_ok)
                    } else {
                        stringResource(R.string.status_missing)
                    },
                    actionLabel = if (contactsGranted) {
                        stringResource(R.string.setup_open_settings)
                    } else {
                        "Запросить"
                    },
                    onAction = {
                        if (contactsGranted) {
                            openAppDetails(context)
                        } else {
                            contactsLauncher.launch(Manifest.permission.READ_CONTACTS)
                        }
                    },
                )
                StatusRow(
                    title = stringResource(R.string.setup_phone),
                    ok = phoneGranted,
                    detail = if (phoneGranted) {
                        stringResource(R.string.status_ok)
                    } else {
                        stringResource(R.string.status_missing)
                    },
                    actionLabel = if (phoneGranted) {
                        stringResource(R.string.setup_open_settings)
                    } else {
                        "Запросить"
                    },
                    onAction = {
                        if (phoneGranted) {
                            openAppDetails(context)
                        } else {
                            phoneLauncher.launch(Manifest.permission.CALL_PHONE)
                        }
                    },
                )
                StatusRow(
                    title = stringResource(R.string.setup_hyperos),
                    ok = false,
                    detail = "Разрешите автозапуск и отключите ограничение батареи для Vox",
                    actionLabel = stringResource(R.string.setup_open_settings),
                    onAction = { openHyperOsHints(context) },
                )
            }
        }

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
private fun StatusRow(
    title: String,
    ok: Boolean,
    detail: String,
    actionLabel: String,
    onAction: () -> Unit,
) {
    val statusText = if (ok) stringResource(R.string.status_ok) else stringResource(R.string.status_missing)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .semantics(mergeDescendants = true) {
                contentDescription = "$title. Статус: $statusText. $detail"
            },
    ) {
        Text(title, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onSurface)
        Spacer(Modifier.height(4.dp))
        Text(
            text = "$statusText — $detail",
            style = MaterialTheme.typography.bodyMedium,
            color = if (ok) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary,
        )
        TextButton(
            onClick = onAction,
            modifier = Modifier.semantics { contentDescription = "$actionLabel: $title" },
        ) {
            Text(actionLabel)
        }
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
