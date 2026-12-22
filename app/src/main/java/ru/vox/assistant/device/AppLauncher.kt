package ru.vox.assistant.device

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ResolveInfo
import android.os.Build
import ru.vox.core.debug.VoxDebugLog

/**
 * Resolves a friendly app name or package and launches the matching launcher activity.
 */
object AppLauncher {
    private const val TAG = "AppLauncher"

    data class LaunchResult(
        val ok: Boolean,
        val message: String,
        val packageName: String? = null,
    )

    fun open(context: Context, query: String): LaunchResult =
        openInternal(context, query, cleanRelaunch = false)

    /**
     * Clean task relaunch: NEW_TASK | CLEAR_TOP | RESET_TASK_IF_NEEDED.
     * Used by navigation recovery when Back unwind is insufficient.
     */
    fun relaunchClean(context: Context, query: String): LaunchResult =
        openInternal(context, query, cleanRelaunch = true)

    private fun openInternal(
        context: Context,
        query: String,
        cleanRelaunch: Boolean,
    ): LaunchResult {
        val trimmed = query.trim().trim('"')
        if (trimmed.isBlank()) {
            VoxDebugLog.w(TAG, "open_app empty query")
            return LaunchResult(false, OpenAppMessages.emptyQuery())
        }

        val pm = context.packageManager
        // Fast path: exact package
        pm.getLaunchIntentForPackage(trimmed)?.let { intent ->
            val label = applicationLabel(pm, trimmed)
            val display = OpenAppMessages.displayName(label, trimmed)
            return launch(
                context,
                intent,
                trimmed,
                display,
                if (cleanRelaunch) "exact-package-clean-relaunch" else "exact-package",
                cleanRelaunch,
            )
        }

        val apps = listLauncherApps(pm)
        val matched = AppNameMatcher.resolve(trimmed, apps)
        if (matched == null) {
            VoxDebugLog.w(TAG, "open_app query='$trimmed' — not found among ${apps.size} launcher apps")
            return LaunchResult(false, OpenAppMessages.notFound(trimmed))
        }

        val intent = pm.getLaunchIntentForPackage(matched.packageName)
        if (intent == null) {
            VoxDebugLog.w(TAG, "open_app matched ${matched.packageName} but no launch intent")
            return LaunchResult(false, OpenAppMessages.notFound(trimmed))
        }
        val display = OpenAppMessages.displayName(matched.label, matched.packageName)
        return launch(
            context,
            intent,
            matched.packageName,
            display,
            if (cleanRelaunch) {
                "matched-clean-relaunch label='${matched.label}'"
            } else {
                "matched label='${matched.label}'"
            },
            cleanRelaunch,
        )
    }

    private fun launch(
        context: Context,
        intent: Intent,
        packageName: String,
        displayName: String,
        how: String,
        cleanRelaunch: Boolean = false,
    ): LaunchResult {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        if (cleanRelaunch) {
            intent.addFlags(
                Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED,
            )
        }
        return try {
            ru.vox.feature.a11y.VoxActionMarker.markVoxAction(durationMs = 1200L)
            context.startActivity(intent)
            VoxDebugLog.i(TAG, "open_app → $packageName ($how) display='$displayName'")
            LaunchResult(true, OpenAppMessages.opened(displayName), packageName)
        } catch (t: Throwable) {
            VoxDebugLog.e(TAG, "open_app failed for $packageName: ${t.message}")
            LaunchResult(false, OpenAppMessages.failed(displayName))
        }
    }

    private fun applicationLabel(pm: PackageManager, packageName: String): String? =
        runCatching {
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(packageName, PackageManager.ApplicationInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(packageName, 0)
            }
            pm.getApplicationLabel(info)?.toString()
        }.getOrNull()

    fun listLauncherApps(pm: PackageManager): List<AppNameMatcher.LauncherApp> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        val resolved: List<ResolveInfo> = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(intent, PackageManager.ResolveInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(intent, 0)
        }
        return resolved.mapNotNull { info ->
            val activity = info.activityInfo ?: return@mapNotNull null
            val label = info.loadLabel(pm)?.toString().orEmpty().ifBlank { activity.packageName }
            AppNameMatcher.LauncherApp(label = label, packageName = activity.packageName)
        }
    }
}
