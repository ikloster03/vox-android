package ru.vox.assistant.data.selfcheck

/**
 * Pure settle / return policy for Self-Check safe navigation.
 * Ignores SystemUI, own package, IME, and OEM overlay plugins when deciding
 * whether a launched target app has appeared.
 */
object SelfCheckSafeNavPolicy {
    const val SETTLE_TIMEOUT_MS = 3_000L
    const val SETTLE_POLL_MS = 250L
    const val OWN_PACKAGE = "ru.vox.assistant"
    const val MAX_BACK_WHILE_AWAY = 1

    private val EXACT_IGNORE = setOf(
        "com.android.systemui",
        "com.android.keyguard",
        "com.android.systemui.plugin",
        "com.miui.systemui",
        "miui.systemui.plugin",
        "com.samsung.android.app.aodservice",
        "com.android.internal.app",
    )

    /**
     * Packages that must not count as a settled safe-nav target.
     */
    fun isIgnoredSettlePackage(packageName: String?, ownPackage: String = OWN_PACKAGE): Boolean {
        val pkg = packageName?.trim()?.lowercase().orEmpty()
        if (pkg.isEmpty()) return true
        if (pkg.equals(ownPackage, ignoreCase = true)) return true
        if (pkg in EXACT_IGNORE) return true
        if (pkg.startsWith("com.miui.systemui") || pkg.startsWith("miui.systemui")) return true
        if (pkg.contains("systemui")) return true
        if (pkg.startsWith("com.google.android.inputmethod")) return true
        if (pkg.startsWith("com.android.inputmethod")) return true
        if (pkg.contains("inputmethod") || pkg.contains(".ime") || pkg.endsWith(".keyboard")) {
            return true
        }
        return false
    }

    /**
     * True when [packageName] looks like the launched safe target or another
     * real non-ignored application package with content.
     */
    fun isSettledTarget(
        packageName: String?,
        nodesCount: Int,
        windowsCount: Int,
        launchedPkg: String?,
        ownPackage: String = OWN_PACKAGE,
    ): Boolean {
        if (nodesCount <= 0 || windowsCount <= 0) return false
        if (isIgnoredSettlePackage(packageName, ownPackage)) return false
        val pkg = packageName?.trim().orEmpty()
        if (pkg.isEmpty()) return false
        // Prefer exact launched package match; otherwise accept any real app package.
        if (!launchedPkg.isNullOrBlank() && pkg.equals(launchedPkg, ignoreCase = true)) {
            return true
        }
        return true
    }

    data class SettleOutcome(
        val settled: Boolean,
        val warnOnlySystemUi: Boolean,
        val targetPkg: String,
    )

    fun evaluateSettle(
        packageName: String?,
        nodesCount: Int,
        windowsCount: Int,
        launchedPkg: String,
        ownPackage: String = OWN_PACKAGE,
    ): SettleOutcome {
        val settled = isSettledTarget(
            packageName = packageName,
            nodesCount = nodesCount,
            windowsCount = windowsCount,
            launchedPkg = launchedPkg,
            ownPackage = ownPackage,
        )
        val pkg = packageName?.takeIf { it.isNotBlank() } ?: launchedPkg
        val onlyIgnored = isIgnoredSettlePackage(packageName, ownPackage) ||
            packageName.isNullOrBlank()
        return SettleOutcome(
            settled = settled,
            warnOnlySystemUi = !settled && onlyIgnored,
            targetPkg = if (settled) pkg else (packageName?.takeIf { it.isNotBlank() } ?: launchedPkg),
        )
    }

    /**
     * How many global Back presses are allowed while returning to Vox.
     * Never press Back once already inside [ownPackage].
     */
    fun allowedBackPresses(
        foregroundPackage: String?,
        ownPackage: String = OWN_PACKAGE,
        maxAway: Int = MAX_BACK_WHILE_AWAY,
    ): Int {
        val pkg = foregroundPackage?.trim().orEmpty()
        if (pkg.equals(ownPackage, ignoreCase = true)) return 0
        return maxAway.coerceAtLeast(0)
    }

    fun shouldPressBack(
        foregroundPackage: String?,
        backsAlreadyPressed: Int,
        ownPackage: String = OWN_PACKAGE,
        maxAway: Int = MAX_BACK_WHILE_AWAY,
    ): Boolean {
        if (backsAlreadyPressed >= maxAway) return false
        return allowedBackPresses(foregroundPackage, ownPackage, maxAway) > 0
    }
}
