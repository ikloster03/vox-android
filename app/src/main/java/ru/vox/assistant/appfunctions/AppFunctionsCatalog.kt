package ru.vox.assistant.appfunctions

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.content.ContextCompat
import ru.vox.core.debug.VoxDebugLog

object AppFunctionsCatalog {
    private const val TAG = "VoxAppFunctions"
    const val SERVICE_ACTION = "android.app.appfunctions.AppFunctionService"
    const val PROPERTY_NAME = "android.app.appfunctions"

    fun hasPermission(context: Context): Boolean {
        if (Build.VERSION.SDK_INT < AppFunctionsStatus.MIN_SDK) return false
        return ContextCompat.checkSelfPermission(context, AppFunctionManagerBridge.PERMISSION) ==
            PackageManager.PERMISSION_GRANTED
    }

    fun scan(context: Context): AppFunctionsSnapshot {
        val sdk = Build.VERSION.SDK_INT
        val managerAvailable = AppFunctionManagerBridge.isManagerAvailable(context)
        val permissionGranted = hasPermission(context)
        val apps = discover(context, loadFunctions = true)
        return AppFunctionsSnapshot(
            sdkInt = sdk,
            managerAvailable = managerAvailable,
            permissionGranted = permissionGranted,
            apps = apps,
        )
    }

    fun discover(context: Context, loadFunctions: Boolean): List<AppFunctionApp> {
        val pm = context.packageManager
        val intent = Intent(SERVICE_ACTION)
        val resolved = queryServices(pm, intent)
        return resolved.mapNotNull { info ->
            val service = info.serviceInfo ?: return@mapNotNull null
            val pkg = service.packageName ?: return@mapNotNull null
            val label = runCatching {
                service.applicationInfo.loadLabel(pm).toString()
            }.getOrDefault(pkg).ifBlank { pkg }
            val serviceName = service.name ?: service.packageName
            val functions = if (loadFunctions) {
                loadFunctionsFor(context, service, AppFunctionManagerBridge.isManagerAvailable(context))
            } else {
                emptyList()
            }
            AppFunctionApp(
                packageName = pkg,
                appLabel = label,
                serviceName = serviceName,
                functions = functions,
            )
        }.distinctBy { it.packageName + "/" + it.serviceName }
            .sortedBy { it.appLabel.lowercase() }
    }

    private fun queryServices(pm: PackageManager, intent: Intent) =
        if (Build.VERSION.SDK_INT >= 33) {
            pm.queryIntentServices(
                intent,
                PackageManager.ResolveInfoFlags.of(PackageManager.GET_META_DATA.toLong()),
            )
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentServices(intent, PackageManager.GET_META_DATA)
        }

    private fun loadFunctionsFor(
        context: Context,
        service: ServiceInfo,
        managerAvailable: Boolean,
    ): List<AppFunctionInfo> {
        val fromManager = if (managerAvailable) {
            AppFunctionManagerBridge.searchFunctions(context, service.packageName)
        } else {
            emptyList()
        }
        if (fromManager.isNotEmpty()) return fromManager
        return parseServiceXml(context, service)
    }

    private fun parseServiceXml(context: Context, service: ServiceInfo): List<AppFunctionInfo> {
        return runCatching {
            val pm = context.packageManager
            val res = pm.getResourcesForApplication(service.applicationInfo)
            val xmlId = xmlResourceId(service) ?: return emptyList()
            val parser = res.getXml(xmlId)
            AppFunctionsXmlParser.parse(parser)
        }.onFailure {
            VoxDebugLog.d(TAG, "XML functions for ${service.packageName}: ${it.javaClass.simpleName}")
        }.getOrDefault(emptyList())
    }

    private fun xmlResourceId(service: ServiceInfo): Int? {
        if (Build.VERSION.SDK_INT >= 31) {
            val resourceId = propertyResourceId(service)
            if (resourceId != 0) return resourceId
        }
        val meta = service.metaData?.getInt(PROPERTY_NAME, 0) ?: 0
        return meta.takeIf { it != 0 }
    }

    private fun propertyResourceId(service: ServiceInfo): Int = runCatching {
        val property = service.javaClass.methods
            .firstOrNull { it.name == "getProperty" && it.parameterCount == 1 }
            ?.invoke(service, PROPERTY_NAME)
            ?: return 0
        property.javaClass.methods
            .firstOrNull { it.name == "getResourceId" && it.parameterCount == 0 }
            ?.invoke(property) as? Int ?: 0
    }.getOrDefault(0)
}
