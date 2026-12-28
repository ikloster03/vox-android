package ru.vox.assistant.ui.settings.selfcheck

import android.os.Build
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
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import java.util.Locale
import java.util.TimeZone
import ru.vox.assistant.BuildConfig
import ru.vox.assistant.R
import ru.vox.assistant.VoxApp
import ru.vox.assistant.data.defaultapps.DefaultAppCategory
import ru.vox.assistant.data.defaultapps.VoxBuiltInApps
import ru.vox.assistant.data.selfcheck.SelfCheckDefaultAppsPolicy
import ru.vox.assistant.data.selfcheck.SelfCheckReportExporter
import ru.vox.assistant.device.InstalledAppsCatalog
import ru.vox.assistant.ui.settings.SettingsChrome
import ru.vox.assistant.ui.settings.SettingsGroupCard
import ru.vox.core.debug.LastCrashStore
import ru.vox.core.debug.SelfCheckItem
import ru.vox.core.debug.SelfCheckReportHeader
import ru.vox.core.debug.SelfCheckStatus
import ru.vox.core.debug.VoxDebugLog

@Composable
fun SelfCheckScreen(
    modifier: Modifier = Modifier,
    onOpenDefaultApps: () -> Unit = {},
) {
    val context = LocalContext.current
    val app = remember { context.applicationContext as VoxApp }
    val session = remember(app) {
        app.selfCheckSession
    }
    val state by session.state.collectAsState()
    val defaultAppsSelections by app.defaultAppsStore.selections.collectAsState()
    val preflight = remember(defaultAppsSelections) {
        evaluateDefaultAppsPreflight(app)
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(SettingsChrome.ScreenContentPadding),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            text = stringResource(R.string.settings_self_check_hint_screen),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        if (preflight.showPreflight) {
            DefaultAppsPreflightBanner(
                slugSummary = SelfCheckDefaultAppsPolicy.preflightSlugSummary(
                    missing = preflight.missing,
                    uninstalled = preflight.uninstalled,
                ),
                onConfigure = onOpenDefaultApps,
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (state.running) {
                Button(
                    onClick = { session.stop() },
                    modifier = Modifier.semantics {
                        contentDescription = context.getString(R.string.settings_self_check_stop)
                    },
                ) {
                    Text(stringResource(R.string.settings_self_check_stop))
                }
            } else {
                Button(
                    onClick = { session.start() },
                    modifier = Modifier.semantics {
                        contentDescription = context.getString(R.string.settings_self_check_run)
                    },
                ) {
                    Text(stringResource(R.string.settings_self_check_run))
                }
            }
            if (state.finished && !state.running) {
                OutlinedButton(
                    onClick = {
                        val file = SelfCheckReportExporter.write(
                            cacheDir = context.cacheDir,
                            header = buildHeader(),
                            items = state.items,
                            logTail = VoxDebugLog.formatLines(),
                            lastCrashSection = LastCrashStore.formatSection(),
                        )
                        shareSelfCheckReport(context, file)
                    },
                    modifier = Modifier.semantics {
                        contentDescription = context.getString(R.string.settings_self_check_share)
                    },
                ) {
                    Text(stringResource(R.string.settings_self_check_share))
                }
            }
        }

        if (state.finished) {
            val summary = state.summary
            val summaryText = stringResource(
                R.string.settings_self_check_summary,
                summary.pass,
                summary.warn,
                summary.fail,
                summary.skip,
            )
            Text(
                text = summaryText,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.semantics { contentDescription = summaryText },
            )
        }

        SettingsGroupCard {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 4.dp),
            ) {
                state.items.forEach { item ->
                    SelfCheckRow(item)
                }
            }
        }
    }
}

@Composable
private fun DefaultAppsPreflightBanner(
    slugSummary: String,
    onConfigure: () -> Unit,
) {
    val context = LocalContext.current
    val body = stringResource(R.string.settings_self_check_preflight_defaults, slugSummary)
    val action = stringResource(R.string.settings_self_check_preflight_configure)
    SettingsGroupCard {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Text(
                text = body,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.tertiary,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.semantics { contentDescription = body },
            )
            OutlinedButton(
                onClick = onConfigure,
                modifier = Modifier.semantics {
                    contentDescription = context.getString(
                        R.string.settings_self_check_preflight_configure_a11y,
                    )
                },
            ) {
                Text(action)
            }
        }
    }
}

@Composable
private fun SelfCheckRow(item: SelfCheckItem) {
    val statusLabel = statusLabel(item.status)
    val duration = item.durationMs?.let { "${it}ms" } ?: "—"
    val line1 = "${item.title} · $statusLabel · $duration"
    val line2 = item.note.ifBlank { "—" }
    val a11y = stringResource(
        R.string.settings_self_check_row_a11y,
        item.title,
        statusLabel,
        duration,
        line2,
    )
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 10.dp)
            .semantics { contentDescription = a11y },
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        Text(
            text = line1,
            style = MaterialTheme.typography.bodyLarge,
            color = statusColor(item.status),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Text(
            text = line2,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun statusColor(status: SelfCheckStatus) = when (status) {
    SelfCheckStatus.PASS -> MaterialTheme.colorScheme.primary
    SelfCheckStatus.WARN -> MaterialTheme.colorScheme.tertiary
    SelfCheckStatus.FAIL -> MaterialTheme.colorScheme.error
    SelfCheckStatus.RUNNING -> MaterialTheme.colorScheme.secondary
    SelfCheckStatus.SKIP, SelfCheckStatus.PENDING -> MaterialTheme.colorScheme.onSurfaceVariant
}

@Composable
private fun statusLabel(status: SelfCheckStatus): String = when (status) {
    SelfCheckStatus.PENDING -> stringResource(R.string.settings_self_check_status_pending)
    SelfCheckStatus.RUNNING -> stringResource(R.string.settings_self_check_status_running)
    SelfCheckStatus.PASS -> stringResource(R.string.settings_self_check_status_pass)
    SelfCheckStatus.WARN -> stringResource(R.string.settings_self_check_status_warn)
    SelfCheckStatus.FAIL -> stringResource(R.string.settings_self_check_status_fail)
    SelfCheckStatus.SKIP -> stringResource(R.string.settings_self_check_status_skip)
}

private fun evaluateDefaultAppsPreflight(app: VoxApp): SelfCheckDefaultAppsPolicy.Evaluation {
    val store = app.defaultAppsStore
    val installed = runCatching {
        InstalledAppsCatalog.fromContext(app).installedPackageNames()
    }.getOrDefault(emptySet())
    val resolvedInstalled = linkedSetOf<String>()
    val storedUninstalled = linkedSetOf<String>()
    for (category in DefaultAppCategory.entries) {
        val stored = store.stored(category)
        val effective = store.get(category)
        when {
            effective != null &&
                (
                    VoxBuiltInApps.isVoxPackage(effective.packageName) ||
                        installed.any { it.equals(effective.packageName, ignoreCase = true) }
                    ) -> resolvedInstalled.add(category.id)
            stored != null &&
                !VoxBuiltInApps.isVoxPackage(stored.packageName) &&
                installed.none { it.equals(stored.packageName, ignoreCase = true) } ->
                storedUninstalled.add(category.id)
        }
    }
    return SelfCheckDefaultAppsPolicy.evaluate(
        categoryIds = DefaultAppCategory.entries.map { it.id },
        resolvedInstalled = resolvedInstalled,
        storedUninstalled = storedUninstalled,
    )
}

private fun buildHeader(): SelfCheckReportHeader {
    val locale = Locale.getDefault()
    return SelfCheckReportHeader(
        versionName = BuildConfig.VERSION_NAME,
        versionCode = BuildConfig.VERSION_CODE,
        androidRelease = Build.VERSION.RELEASE.orEmpty(),
        sdkInt = Build.VERSION.SDK_INT,
        manufacturer = Build.MANUFACTURER.orEmpty(),
        model = Build.MODEL.orEmpty(),
        locale = locale.toString(),
        timezone = TimeZone.getDefault().id,
        timestampIso = SelfCheckReportExporter.timestampIso(),
    )
}
