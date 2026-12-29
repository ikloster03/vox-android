package ru.vox.feature.a11y

/**
 * Pure guard: Vox action chrome (highlight / stop) must never be a
 * `read_screen` root or a semantic / gesture tap target for the agent.
 */
object VoxOverlayTapGuard {
    fun isExcludedWindow(
        packageName: String?,
        windowTitle: CharSequence?,
        ownPackage: String = VoxAccessibilityService.OWN_PACKAGE,
    ): Boolean {
        if (AccessibilityWindowPicker.isOwnPackage(packageName, ownPackage)) return true
        if (AccessibilityWindowPicker.isVoxActionOverlayTitle(windowTitle)) return true
        return false
    }

    fun isExcludedTapTarget(
        packageName: String?,
        windowTitle: CharSequence?,
        contentDescription: CharSequence?,
        ownPackage: String = VoxAccessibilityService.OWN_PACKAGE,
    ): Boolean {
        if (isExcludedWindow(packageName, windowTitle, ownPackage)) return true
        val desc = contentDescription?.toString()?.trim().orEmpty()
        if (desc.equals(ActionStopOverlayPolicy.TALKBACK_LABEL_RU, ignoreCase = true)) return true
        if (desc.equals(ActionStopOverlayPolicy.TALKBACK_LABEL_EN, ignoreCase = true)) return true
        return false
    }
}
