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

    fun open(context: Context, query: String): LaunchResult {
        val trimmed = query.trim().trim('"')
        if (trimmed.isBlank()) {
            VoxDebugLog.w(TAG, "open_app empty query")
            return LaunchResult(false, "Пустое имя приложения")
        }

        val pm = context.packageManager
        // Fast path: exact package
        pm.getLaunchIntentForPackage(trimmed)?.let { intent ->
            return launch(context, intent, trimmed, "exact-package")
        }

        val apps = listLauncherApps(pm)
        val matched = AppNameMatcher.resolve(trimmed, apps)
        if (matched == null) {
            VoxDebugLog.w(TAG, "open_app query='$trimmed' — not found among ${apps.size} launcher apps")
            return LaunchResult(false, "Приложение не найдено: $trimmed")
        }

        val intent = pm.getLaunchIntentForPackage(matched.packageName)
        if (intent == null) {
            VoxDebugLog.w(TAG, "open_app matched ${matched.packageName} but no launch intent")
            return LaunchResult(false, "Приложение не найдено: $trimmed")
        }
        return launch(context, intent, matched.packageName, "matched label='${matched.label}'")
    }

    private fun launch(
        context: Context,
        intent: Intent,
        packageName: String,
        how: String,
    ): LaunchResult {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        return try {
            context.startActivity(intent)
            VoxDebugLog.i(TAG, "open_app → $packageName ($how)")
            LaunchResult(true, "Открыто: $packageName", packageName)
        } catch (t: Throwable) {
            VoxDebugLog.e(TAG, "open_app failed for $packageName: ${t.message}")
            LaunchResult(false, "Не удалось открыть: $packageName")
        }
    }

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
