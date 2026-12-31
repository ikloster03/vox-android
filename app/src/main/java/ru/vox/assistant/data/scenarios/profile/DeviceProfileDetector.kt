package ru.vox.assistant.data.scenarios.profile

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import java.util.Locale
import java.util.concurrent.TimeUnit
import ru.vox.core.debug.VoxDebugLog

/** Builds a [DeviceRomProfile] from Build fields, system properties and app versions. */
object DeviceProfileDetector {
    private const val TAG = "DeviceProfile"

    private val PROP_KEYS = listOf(
        "ro.mi.os.version.name",
        "ro.mi.os.version.incremental",
        "ro.miui.ui.version.name",
        "ro.build.version.oneui",
        "ro.build.version.opporom",
        "ro.build.version.oplusrom",
    )

    @Volatile private var cached: DeviceRomProfile? = null

    /** Profile detected once per process. */
    fun current(context: Context): DeviceRomProfile =
        cached ?: synchronized(this) { cached ?: detect(context).also { cached = it } }

    fun detect(context: Context): DeviceRomProfile {
        val home = defaultHome(context)
        val packages = (listOfNotNull(home) + DEFAULT_PACKAGES).distinct()
        val versions = packages.mapNotNull { pkg -> versionName(context, pkg)?.let { pkg to it } }.toMap()
        val profile = from(
            manufacturer = Build.MANUFACTURER.orEmpty(),
            brand = Build.BRAND.orEmpty(),
            model = Build.MODEL.orEmpty(),
            incremental = Build.VERSION.INCREMENTAL.orEmpty(),
            androidSdk = Build.VERSION.SDK_INT,
            androidRelease = Build.VERSION.RELEASE.orEmpty(),
            props = readSystemProperties(PROP_KEYS),
            appVersions = versions,
            recentsHost = home,
        )
        VoxDebugLog.i(TAG, "profile=${profile.wire} model=${profile.model} apps=$versions")
        return profile
    }

    fun from(
        manufacturer: String,
        brand: String,
        model: String,
        incremental: String,
        androidSdk: Int,
        props: Map<String, String>,
        appVersions: Map<String, String> = emptyMap(),
        androidRelease: String = "",
        recentsHost: String? = null,
    ): DeviceRomProfile {
        val (family, version) = detectFamily(manufacturer, brand, incremental, androidRelease, props)
        return DeviceRomProfile(
            manufacturer = manufacturer.trim(),
            brand = brand.trim(),
            model = model.trim(),
            romFamily = family,
            romVersion = version,
            incremental = incremental.trim(),
            androidSdk = androidSdk,
            appVersions = appVersions,
            recentsHost = recentsHost,
        )
    }

    private fun detectFamily(
        manufacturer: String,
        brand: String,
        incremental: String,
        androidRelease: String,
        props: Map<String, String>,
    ): Pair<RomFamily, String> {
        fun prop(key: String) = props[key].orEmpty().trim()
        val vendor = "$manufacturer $brand".lowercase(Locale.ROOT)
        val xiaomi = listOf("xiaomi", "redmi", "poco").any { vendor.contains(it) }
        val android = "Android ${androidRelease.ifBlank { incremental.ifBlank { "unknown" } }}"

        val miOsName = prop("ro.mi.os.version.name")
        val miOsInc = prop("ro.mi.os.version.incremental")
        if (miOsName.isNotEmpty() || miOsInc.isNotEmpty() || (xiaomi && hyperOsVersion(incremental) != null)) {
            val v = hyperOsVersion(miOsInc) ?: hyperOsVersion(incremental) ?: hyperOsVersion(miOsName)
            return RomFamily.HYPER_OS to "HyperOS ${v ?: "unknown"}"
        }
        val miui = prop("ro.miui.ui.version.name")
        if (miui.isNotEmpty()) return RomFamily.MIUI to "MIUI ${miui.trimStart('V', 'v')}"

        val oneUi = prop("ro.build.version.oneui")
        if (oneUi.isNotEmpty()) return RomFamily.ONE_UI to "One UI ${decodeOneUi(oneUi)}"
        if (vendor.contains("samsung")) return RomFamily.ONE_UI to "One UI unknown"

        val color = prop("ro.build.version.oplusrom").ifEmpty { prop("ro.build.version.opporom") }
        if (color.isNotEmpty()) return RomFamily.COLOR_OS to "ColorOS ${color.trimStart('V', 'v')}"
        if (listOf("oppo", "realme", "oneplus").any { vendor.contains(it) }) {
            return RomFamily.COLOR_OS to "ColorOS unknown"
        }
        if (xiaomi) return RomFamily.MIUI to "MIUI ${incremental.ifBlank { "unknown" }}"
        if (vendor.contains("google")) return RomFamily.STOCK to android
        return RomFamily.UNKNOWN to if (manufacturer.isBlank() && incremental.isBlank()) "unknown" else android
    }

    /** `OS3.0.303.0.WOCCNXM` → `3.0.303.0`; `OS3.0` → `3.0`. */
    fun hyperOsVersion(raw: String): String? = HYPER_OS.find(raw.trim())?.groupValues?.get(1)

    fun decodeOneUi(raw: String): String {
        // Samsung encodes One UI as an int, e.g. 60100 → 6.1.
        val n = raw.toIntOrNull() ?: return raw
        if (n >= 10000) return "${n / 10000}.${(n / 100) % 100}"
        return raw
    }

    private fun readSystemProperties(keys: List<String>): Map<String, String> {
        val out = linkedMapOf<String, String>()
        val getter = systemPropertiesGetter()
        for (key in keys) {
            val value = if (getter != null) {
                try {
                    getter.invoke(null, key, "") as? String
                } catch (t: ReflectiveOperationException) {
                    VoxDebugLog.w(TAG, "SystemProperties.get failed: ${t.stackTraceToString()}")
                    getprop(key)
                }
            } else {
                getprop(key)
            }
            if (!value.isNullOrBlank()) out[key] = value.trim()
        }
        return out
    }

    @SuppressLint("PrivateApi")
    private fun systemPropertiesGetter(): java.lang.reflect.Method? = try {
        Class.forName("android.os.SystemProperties").getMethod("get", String::class.java, String::class.java)
    } catch (t: ReflectiveOperationException) {
        VoxDebugLog.w(TAG, "SystemProperties unavailable: ${t.stackTraceToString()}")
        null
    } catch (t: SecurityException) {
        VoxDebugLog.w(TAG, "SystemProperties blocked: ${t.stackTraceToString()}")
        null
    }

    private fun getprop(key: String): String? = try {
        val proc = ProcessBuilder("getprop", key).redirectErrorStream(true).start()
        if (!proc.waitFor(800, TimeUnit.MILLISECONDS)) {
            proc.destroy()
            VoxDebugLog.w(TAG, "getprop timed out for $key")
            null
        } else {
            proc.inputStream.bufferedReader().use { it.readLine() }
        }
    } catch (e: java.io.IOException) {
        VoxDebugLog.w(TAG, "getprop failed for $key: ${e.stackTraceToString()}")
        null
    }

    private fun defaultHome(context: Context): String? {
        val home = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME)
        return context.packageManager.resolveActivity(home, PackageManager.MATCH_DEFAULT_ONLY)
            ?.activityInfo?.packageName?.takeIf { it != "android" }
    }

    private fun versionName(context: Context, packageName: String): String? = try {
        context.packageManager.getPackageInfo(packageName, 0).versionName?.trim()?.takeIf { it.isNotEmpty() }
    } catch (e: PackageManager.NameNotFoundException) {
        VoxDebugLog.d(TAG, "$packageName not installed")
        null
    }

    private val HYPER_OS = Regex("""^(?:Hyper)?OS\s*(\d+(?:\.\d+){1,3})""", RegexOption.IGNORE_CASE)

    val DEFAULT_PACKAGES = listOf(
        DeviceRomProfile.DESKCLOCK,
        DeviceRomProfile.MIUI_HOME,
        DeviceRomProfile.SYSTEMUI,
        DeviceRomProfile.SYSTEMUI_PLUGIN,
    )
}
