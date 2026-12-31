package ru.vox.assistant.data.scenarios.profile

import java.util.Locale

/** Runtime device/ROM fingerprint used to select OEM scenario strategies. */
data class DeviceRomProfile(
    val manufacturer: String,
    val brand: String,
    val model: String,
    val romFamily: RomFamily,
    /** Human-readable ROM, e.g. `HyperOS 3.0.303.0`, `One UI 6.1`, `ColorOS 14`. */
    val romVersion: String,
    val incremental: String,
    val androidSdk: Int,
    /** versionName keyed by package (deskclock, launcher, systemui, …). */
    val appVersions: Map<String, String> = emptyMap(),
    /** Default home / Recents host package. */
    val recentsHost: String? = null,
) {
    /** Report token for `profile=` / `device_profile=`. */
    val wire: String get() = romVersion.ifBlank { romFamily.wire }

    fun appVersion(packageName: String): String? =
        appVersions.entries.firstOrNull { it.key.equals(packageName, ignoreCase = true) }?.value

    companion object {
        const val VERIFIED_HYPER_OS = "HyperOS 3.0.303.0"
        const val DESKCLOCK = "com.android.deskclock"
        const val MIUI_HOME = "com.miui.home"
        const val SYSTEMUI = "com.android.systemui"
        const val SYSTEMUI_PLUGIN = "miui.systemui.plugin"

        val EMPTY = DeviceRomProfile(
            manufacturer = "",
            brand = "",
            model = "",
            romFamily = RomFamily.UNKNOWN,
            romVersion = "unknown",
            incremental = "",
            androidSdk = 0,
        )

        /** The owner's verified device profile. */
        val VERIFIED = DeviceRomProfile(
            manufacturer = "Xiaomi",
            brand = "Xiaomi",
            model = "Xiaomi 17",
            romFamily = RomFamily.HYPER_OS,
            romVersion = VERIFIED_HYPER_OS,
            incremental = "OS3.0.303.0",
            androidSdk = 36,
            recentsHost = MIUI_HOME,
        )
    }
}

enum class RomFamily(val wire: String) {
    HYPER_OS("HyperOS"),
    MIUI("MIUI"),
    ONE_UI("One UI"),
    COLOR_OS("ColorOS"),
    STOCK("Android"),
    UNKNOWN("unknown"),
}

enum class ScenarioStrategyTier(val wire: String) {
    OEM_VERIFIED("oem_verified"),
    OEM_COMPATIBLE_UNTESTED("oem_compatible_untested"),
    GENERIC("generic"),
}

enum class StrategyDomain {
    DEVICE,
    CLOCK,
    RECENTS,
    MEDIA_CONTROLS,
}

/**
 * Key of an OEM strategy: ROM family and version plus the target app package
 * and, when known, the verified app versionName prefix.
 */
data class OemStrategyKey(
    val family: RomFamily,
    val romVersion: String,
    val domain: StrategyDomain,
    val targetPackage: String? = null,
    val appVersionPrefix: String? = null,
)

object ScenarioStrategySelector {

    const val PROFILE_UNVERIFIED = "profile_unverified"

    val KEYS: List<OemStrategyKey> = listOf(
        OemStrategyKey(RomFamily.HYPER_OS, "3.0.303.0", StrategyDomain.DEVICE),
        OemStrategyKey(RomFamily.HYPER_OS, "3.0.303.0", StrategyDomain.CLOCK, DeviceRomProfile.DESKCLOCK),
        OemStrategyKey(RomFamily.HYPER_OS, "3.0.303.0", StrategyDomain.RECENTS, DeviceRomProfile.MIUI_HOME),
        OemStrategyKey(
            RomFamily.HYPER_OS, "3.0.303.0", StrategyDomain.MEDIA_CONTROLS, DeviceRomProfile.SYSTEMUI_PLUGIN,
        ),
    )

    fun tierFor(
        profile: DeviceRomProfile,
        domain: StrategyDomain,
        targetPackage: String? = null,
        keys: List<OemStrategyKey> = KEYS,
    ): ScenarioStrategyTier {
        val key = keys.firstOrNull { it.domain == domain && it.family == profile.romFamily }
            ?: return ScenarioStrategyTier.GENERIC
        val target = targetPackage ?: defaultTarget(profile, domain)
        if (key.targetPackage != null && target != null && !key.targetPackage.equals(target, ignoreCase = true)) {
            return ScenarioStrategyTier.GENERIC
        }
        val version = versionOf(profile.romVersion, profile.romFamily)
        val tier = when {
            version == key.romVersion -> ScenarioStrategyTier.OEM_VERIFIED
            sameMajor(version, key.romVersion) -> ScenarioStrategyTier.OEM_COMPATIBLE_UNTESTED
            else -> ScenarioStrategyTier.GENERIC
        }
        if (tier == ScenarioStrategyTier.OEM_VERIFIED && key.appVersionPrefix != null && key.targetPackage != null) {
            val installed = profile.appVersion(key.targetPackage)
            if (installed == null || !installed.startsWith(key.appVersionPrefix)) {
                return ScenarioStrategyTier.OEM_COMPATIBLE_UNTESTED
            }
        }
        return tier
    }

    private fun defaultTarget(profile: DeviceRomProfile, domain: StrategyDomain): String? = when (domain) {
        StrategyDomain.RECENTS -> profile.recentsHost
        else -> null
    }

    fun usesOemHyperOs(tier: ScenarioStrategyTier): Boolean = tier != ScenarioStrategyTier.GENERIC

    fun needsCalibrationOnFailure(tier: ScenarioStrategyTier): Boolean = tier != ScenarioStrategyTier.OEM_VERIFIED

    private fun versionOf(raw: String, family: RomFamily): String =
        raw.trim().removePrefix(family.wire).trim().lowercase(Locale.ROOT)

    /** Same major version; the same minor is included. */
    private fun sameMajor(a: String, b: String): Boolean {
        val ma = a.substringBefore('.').toIntOrNull() ?: return false
        val mb = b.substringBefore('.').toIntOrNull() ?: return false
        return ma == mb
    }
}
