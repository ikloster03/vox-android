package ru.vox.assistant.data.systemapi

import android.content.Context
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.core.content.ContextCompat
import ru.vox.assistant.appfunctions.AppFunctionManagerBridge
import ru.vox.assistant.appfunctions.AppFunctionsCatalog
import ru.vox.assistant.appfunctions.AppFunctionsStatus
import ru.vox.core.agent.ToolResult
import ru.vox.feature.a11y.VoxAccessibilityService

/**
 * Blocks System API tool execution when the API is off or missing permissions.
 */
object SystemApiToolGate {

    fun ensure(context: Context, prefs: SystemApiPreferences, kind: SystemApiKind): ToolResult.Err? {
        val status = SystemApiStatusResolver.resolve(
            kind = kind,
            enabled = prefs.isEnabled(kind),
            permissionGranted = isGranted(context, kind),
            unavailable = isUnavailable(context, kind),
        )
        val message = SystemApiPermissionGate.messageFor(kind, status) ?: return null
        return ToolResult.Err(message)
    }

    fun isGranted(context: Context, kind: SystemApiKind): Boolean = when (kind) {
        SystemApiKind.MEDIA, SystemApiKind.CLOCKS -> true
        SystemApiKind.ACCESSIBILITY -> isAccessibilityEnabled(context)
        SystemApiKind.APP_FUNCTIONS -> AppFunctionsCatalog.hasPermission(context)
        else -> kind.runtimePermissions.all { perm ->
            ContextCompat.checkSelfPermission(context, perm) == PackageManager.PERMISSION_GRANTED
        }
    }

    fun isUnavailable(context: Context, kind: SystemApiKind): Boolean =
        kind == SystemApiKind.APP_FUNCTIONS &&
            AppFunctionsStatus.isUnavailable(
                sdkInt = android.os.Build.VERSION.SDK_INT,
                managerAvailable = AppFunctionManagerBridge.isManagerAvailable(context),
            )

    private fun isAccessibilityEnabled(context: Context): Boolean {
        if (VoxAccessibilityService.instance != null) return true
        val expected = "${context.packageName}/${VoxAccessibilityService::class.java.name}"
        val enabled = Settings.Secure.getString(
            context.contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES,
        ).orEmpty()
        return enabled.split(':').any { it.equals(expected, ignoreCase = true) }
    }
}
