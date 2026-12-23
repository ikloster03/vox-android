package ru.vox.assistant.data.actionmemory

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build

object AppPackageVersions {
    fun versionCode(context: Context, packageName: String): Long {
        val pkg = packageName.trim()
        if (pkg.isEmpty()) return 0L
        return runCatching {
            packageInfo(context, pkg)?.let { info ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    info.longVersionCode
                } else {
                    @Suppress("DEPRECATION")
                    info.versionCode.toLong()
                }
            } ?: 0L
        }.getOrDefault(0L)
    }

    fun versionName(context: Context, packageName: String): String {
        val pkg = packageName.trim()
        if (pkg.isEmpty()) return ""
        return runCatching {
            packageInfo(context, pkg)?.versionName.orEmpty()
        }.getOrDefault("")
    }

    /** Null when the package is not installed. */
    fun installedVersionCodeOrNull(context: Context, packageName: String): Long? {
        val pkg = packageName.trim()
        if (pkg.isEmpty()) return null
        return runCatching {
            packageInfo(context, pkg)?.let { info ->
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                    info.longVersionCode
                } else {
                    @Suppress("DEPRECATION")
                    info.versionCode.toLong()
                }
            }
        }.getOrNull()
    }

    private fun packageInfo(context: Context, pkg: String): android.content.pm.PackageInfo? {
        val pm = context.packageManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.getPackageInfo(pkg, PackageManager.PackageInfoFlags.of(0))
        } else {
            @Suppress("DEPRECATION")
            pm.getPackageInfo(pkg, 0)
        }
    }

    fun appLabel(context: Context, packageName: String): String? {
        val pkg = packageName.trim()
        if (pkg.isEmpty()) return null
        return runCatching {
            val pm = context.packageManager
            val info = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                pm.getApplicationInfo(pkg, PackageManager.ApplicationInfoFlags.of(0))
            } else {
                @Suppress("DEPRECATION")
                pm.getApplicationInfo(pkg, 0)
            }
            pm.getApplicationLabel(info)?.toString()
        }.getOrNull()
    }
}
