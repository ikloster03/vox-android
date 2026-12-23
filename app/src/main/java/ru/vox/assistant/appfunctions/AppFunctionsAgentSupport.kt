package ru.vox.assistant.appfunctions

import android.content.Context
import android.os.Build
import ru.vox.assistant.data.systemapi.SystemApiKind
import ru.vox.assistant.data.systemapi.SystemApiPreferences
import ru.vox.assistant.data.systemapi.SystemApiStatus
import ru.vox.core.agent.ToolResult

/**
 * Agent-facing AppFunctions list/execute with honest localized errors.
 */
object AppFunctionsAgentSupport {

    fun currentStatus(context: Context, prefs: SystemApiPreferences): SystemApiStatus {
        val snapshot = AppFunctionsCatalog.scan(context)
        return AppFunctionsStatus.resolve(
            enabled = prefs.isEnabled(SystemApiKind.APP_FUNCTIONS),
            sdkInt = snapshot.sdkInt,
            managerAvailable = snapshot.managerAvailable,
            permissionGranted = snapshot.permissionGranted,
        )
    }

    fun list(context: Context, prefs: SystemApiPreferences): ToolResult {
        if (!prefs.isEnabled(SystemApiKind.APP_FUNCTIONS)) {
            return ToolResult.Err(
                "API «AppFunctions» отключён в Настройках → Системные API.",
            )
        }
        val snapshot = AppFunctionsCatalog.scan(context)
        val status = AppFunctionsStatus.resolve(
            enabled = true,
            sdkInt = snapshot.sdkInt,
            managerAvailable = snapshot.managerAvailable,
            permissionGranted = snapshot.permissionGranted,
        )
        return ToolResult.Ok(formatSnapshot(snapshot, status))
    }

    fun execute(
        context: Context,
        prefs: SystemApiPreferences,
        packageName: String,
        functionId: String,
        parametersJson: String?,
    ): ToolResult {
        if (!prefs.isEnabled(SystemApiKind.APP_FUNCTIONS)) {
            return ToolResult.Err(
                "API «AppFunctions» отключён в Настройках → Системные API.",
            )
        }
        if (packageName.isBlank() || functionId.isBlank()) {
            return ToolResult.Err("Нужны package_name и function_id")
        }
        val snapshot = AppFunctionsCatalog.scan(context)
        val status = AppFunctionsStatus.resolve(
            enabled = true,
            sdkInt = snapshot.sdkInt,
            managerAvailable = snapshot.managerAvailable,
            permissionGranted = snapshot.permissionGranted,
        )
        when (status) {
            SystemApiStatus.UNAVAILABLE -> return ToolResult.Err(
                "AppFunctions недоступны: нужен Android 16+ и системный AppFunctionManager " +
                    "(сейчас API ${Build.VERSION.SDK_INT}). Используйте MCP или откройте приложение через UI.",
            )
            SystemApiStatus.NO_PERMISSION -> return ToolResult.Err(
                "Нет разрешения EXECUTE_APP_FUNCTIONS для вызова функций приложений. " +
                    "Проверьте Настройки → AppFunctions. Используйте MCP или откройте приложение через UI.",
            )
            SystemApiStatus.DISABLED -> return ToolResult.Err(
                "API «AppFunctions» отключён в Настройках → Системные API.",
            )
            SystemApiStatus.WORKING -> Unit
        }
        return when (
            val result = AppFunctionManagerBridge.execute(
                context,
                packageName.trim(),
                functionId.trim(),
                parametersJson,
            )
        ) {
            is AppFunctionManagerBridge.ExecuteResult.Ok ->
                ToolResult.Ok("AppFunction $functionId ($packageName): ${result.text}")
            is AppFunctionManagerBridge.ExecuteResult.Security ->
                ToolResult.Err(
                    "Нет доступа к AppFunction $functionId в $packageName" +
                        (result.detail.takeIf { it.isNotBlank() }?.let { ": $it" }.orEmpty()) +
                        ". Используйте MCP или откройте приложение через UI.",
                )
            is AppFunctionManagerBridge.ExecuteResult.Failure ->
                ToolResult.Err(
                    "Не удалось выполнить AppFunction $functionId в $packageName: ${result.detail}. " +
                        "Используйте MCP или откройте приложение через UI.",
                )
        }
    }

    fun formatSnapshot(snapshot: AppFunctionsSnapshot, status: SystemApiStatus): String = buildString {
        append("AppFunctions status=").append(status.name.lowercase())
        append(" sdk=").append(snapshot.sdkInt)
        append(" manager=").append(if (snapshot.managerAvailable) "yes" else "no")
        append(" permission=").append(if (snapshot.permissionGranted) "yes" else "no")
        append(" apps=").append(snapshot.apps.size)
        if (snapshot.apps.isEmpty()) {
            append("\n(none)")
            return@buildString
        }
        snapshot.apps.forEach { app ->
            append('\n').append("- ").append(app.appLabel)
            append(" [").append(app.packageName).append(']')
            append(" service=").append(app.serviceName)
            if (app.functions.isEmpty()) {
                append(" functions=(platform did not list)")
            } else {
                append(" functions=")
                append(app.functions.joinToString(",") { it.id })
            }
        }
    }
}
