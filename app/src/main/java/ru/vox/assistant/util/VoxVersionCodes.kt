package ru.vox.assistant.util

/**
 * Maps SemVer `major.minor.patch` to Android `versionCode`
 * using `major * 10000 + minor * 100 + patch` (minimum 1).
 */
object VoxVersionCodes {
    private val SEMVER = Regex("""^(\d+)\.(\d+)\.(\d+)""")

    fun fromVersionName(versionName: String): Int {
        val match = SEMVER.find(versionName.trim().removePrefix("v").removePrefix("V"))
            ?: return 1
        val (major, minor, patch) = match.destructured
        val code = major.toInt() * 10_000 + minor.toInt() * 100 + patch.toInt()
        return code.coerceAtLeast(1)
    }
}
