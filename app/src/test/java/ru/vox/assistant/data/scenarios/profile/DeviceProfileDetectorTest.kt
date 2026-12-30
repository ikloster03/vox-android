package ru.vox.assistant.data.scenarios.profile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.assistant.data.mediacleanup.profile.GenericMediaControlsStrategy
import ru.vox.assistant.data.mediacleanup.profile.GenericRecentsStrategy
import ru.vox.assistant.data.mediacleanup.profile.HyperOsMediaControlsStrategy
import ru.vox.assistant.data.mediacleanup.profile.HyperOsRecentsStrategy
import ru.vox.assistant.data.mediacleanup.profile.MediaControlsStrategyFactory
import ru.vox.assistant.data.mediacleanup.profile.RecentsStrategyFactory
import ru.vox.assistant.data.scenarios.ScenarioResult
import ru.vox.assistant.data.scenarios.ScenarioRunStatus

class DeviceProfileDetectorTest {

    private fun xiaomi(inc: String, props: Map<String, String> = mapOf("ro.mi.os.version.incremental" to inc)) =
        DeviceProfileDetector.from(
            manufacturer = "Xiaomi",
            brand = "Xiaomi",
            model = "2506BPN68G",
            incremental = inc,
            androidSdk = 36,
            props = props,
            appVersions = mapOf(DeviceRomProfile.DESKCLOCK to "16.1.2"),
            recentsHost = DeviceRomProfile.MIUI_HOME,
        )

    private fun tier(p: DeviceRomProfile) = ScenarioStrategySelector.tierFor(p, StrategyDomain.DEVICE)

    @Test
    fun hyperOsExact_isVerified() {
        val profile = xiaomi(
            "OS3.0.303.0.WOCCNXM",
            mapOf("ro.mi.os.version.name" to "OS3.0", "ro.mi.os.version.incremental" to "OS3.0.303.0.WOCCNXM"),
        )
        assertEquals(RomFamily.HYPER_OS, profile.romFamily)
        assertEquals(DeviceRomProfile.VERIFIED_HYPER_OS, profile.wire)
        assertEquals("16.1.2", profile.appVersion(DeviceRomProfile.DESKCLOCK))
        assertEquals(ScenarioStrategyTier.OEM_VERIFIED, tier(profile))
    }

    @Test
    fun hyperOs_fallsBackToBuildIncremental() {
        assertEquals(DeviceRomProfile.VERIFIED_HYPER_OS, xiaomi("OS3.0.303.0.WOCCNXM", emptyMap()).wire)
    }

    @Test
    fun sameMajorOrMinor_isCompatibleUntested() {
        assertEquals(ScenarioStrategyTier.OEM_COMPATIBLE_UNTESTED, tier(xiaomi("OS3.0.200.0.AAAA")))
        assertEquals(ScenarioStrategyTier.OEM_COMPATIBLE_UNTESTED, tier(xiaomi("OS3.1.1.0.AAAA")))
        assertEquals(ScenarioStrategyTier.GENERIC, tier(xiaomi("OS2.0.1.0.AAAA")))
    }

    @Test
    fun otherSkins_useGeneric() {
        val oneUi = DeviceProfileDetector.from(
            "samsung", "samsung", "SM-S918B", "AXXX", 34, mapOf("ro.build.version.oneui" to "60100"),
        )
        assertEquals("One UI 6.1", oneUi.wire)
        val color = DeviceProfileDetector.from(
            "OPPO", "OPPO", "CPH", "x", 34, mapOf("ro.build.version.opporom" to "V14.0"),
        )
        assertEquals("ColorOS 14.0", color.wire)
        val pixel = DeviceProfileDetector.from(
            "Google", "google", "Pixel", "1.2.3.4", 36, emptyMap(), androidRelease = "16",
        )
        assertEquals(RomFamily.STOCK, pixel.romFamily)
        assertEquals("Android 16", pixel.wire)
        for (p in listOf(oneUi, color, pixel)) assertEquals(ScenarioStrategyTier.GENERIC, tier(p))
    }

    @Test
    fun strategiesAreKeyedByTargetApp() {
        val verified = DeviceRomProfile.VERIFIED
        assertTrue(ClockStrategyFactory.create(verified) is HyperOsClockStrategy)
        assertTrue(RecentsStrategyFactory.create(verified) is HyperOsRecentsStrategy)
        assertTrue(MediaControlsStrategyFactory.create(verified) is HyperOsMediaControlsStrategy)
        assertTrue(ClockStrategyFactory.create(verified, "com.google.android.deskclock") is GenericClockStrategy)

        val stock = verified.copy(romFamily = RomFamily.STOCK, romVersion = "Android 16")
        assertTrue(ClockStrategyFactory.create(stock) is GenericClockStrategy)
        assertTrue(RecentsStrategyFactory.create(stock) is GenericRecentsStrategy)
        assertTrue(MediaControlsStrategyFactory.create(stock) is GenericMediaControlsStrategy)

        val keys = listOf(
            OemStrategyKey(RomFamily.HYPER_OS, "3.0.303.0", StrategyDomain.CLOCK, DeviceRomProfile.DESKCLOCK, "16."),
        )
        val p = xiaomi("OS3.0.303.0.X")
        assertEquals(ScenarioStrategyTier.OEM_VERIFIED, ScenarioStrategySelector.tierFor(p, StrategyDomain.CLOCK, keys = keys))
        val newer = p.copy(appVersions = mapOf(DeviceRomProfile.DESKCLOCK to "17.0"))
        assertEquals(
            ScenarioStrategyTier.OEM_COMPATIBLE_UNTESTED,
            ScenarioStrategySelector.tierFor(newer, StrategyDomain.CLOCK, keys = keys),
        )
    }

    @Test
    fun failuresOnNonVerifiedProfiles_needCalibration() {
        val failed = ScenarioResult("clocks.timer.start", "clocks", DeviceRomProfile.DESKCLOCK, "Часы", ScenarioRunStatus.FAILED)
        val ok = ScenarioProfileReport.stamp(failed, DeviceRomProfile.VERIFIED)
        assertEquals("oem_verified", ok.strategy)
        assertFalse(ok.needsCalibration)

        val compat = ScenarioProfileReport.stamp(failed, xiaomi("OS3.0.200.0.X"))
        assertEquals("HyperOS 3.0.200.0", compat.profile)
        assertEquals("oem_compatible_untested", compat.strategy)
        assertTrue(compat.needsCalibration)

        val generic = ScenarioProfileReport.stamp(failed, DeviceRomProfile.EMPTY)
        assertEquals("generic", generic.strategy)
        assertTrue(generic.needsCalibration)
    }
}
