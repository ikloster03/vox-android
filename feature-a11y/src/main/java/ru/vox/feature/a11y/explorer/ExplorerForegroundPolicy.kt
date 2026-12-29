package ru.vox.feature.a11y.explorer

import ru.vox.feature.a11y.AccessibilityWindowPicker
import ru.vox.feature.a11y.VoxAccessibilityService

/**
 * Decides whether the explorer is still inside its target app and classifies
 * transitions that leave it.
 */
object ExplorerForegroundPolicy {

    enum class Foreground { TARGET, IGNORED_OVERLAY, FOREIGN }

    enum class ExternalKind(val wire: String) {
        SHARE_SHEET("share_sheet"),
        PERMISSION_DIALOG("permission_dialog"),
        BROWSER("browser"),
        LAUNCHER("launcher"),
        OTHER_APP("other_app"),
    }

    data class Window(
        val packageName: String?,
        val type: Int,
        val layer: Int,
        val focused: Boolean,
    )

    fun isIgnoredOverlay(pkg: String?): Boolean {
        val value = pkg?.trim()?.lowercase().orEmpty()
        if (value.isEmpty()) return true
        if (value == "com.android.internal.app") return false
        if (value == VoxAccessibilityService.OWN_PACKAGE) return true
        if (ExplorerActionGuard.isSystemUiOrImePackage(value)) return true
        return AccessibilityWindowPicker.isShallowOverlayPackage(value) ||
            value == "com.miui.notification" ||
            value.startsWith("com.miui.freeform")
    }

    fun classify(pkg: String?, targetPackage: String): Foreground = when {
        pkg != null && pkg.equals(targetPackage, ignoreCase = true) -> Foreground.TARGET
        isIgnoredOverlay(pkg) -> Foreground.IGNORED_OVERLAY
        else -> Foreground.FOREIGN
    }

    fun externalKind(pkg: String?): ExternalKind {
        val value = pkg?.trim()?.lowercase().orEmpty()
        return when {
            value == "android" ||
                value.contains("intentresolver") ||
                value == "com.android.internal.app" ||
                value.contains("chooser") ||
                value.contains("sharesheet") -> ExternalKind.SHARE_SHEET
            value.contains("permissioncontroller") ||
                value.contains("packageinstaller") ||
                value == "com.lbe.security.miui" ||
                value == "com.miui.securitycenter" -> ExternalKind.PERMISSION_DIALOG
            ExplorerActionGuard.isLauncherPackage(value) -> ExternalKind.LAUNCHER
            value.contains("browser") || value.contains("chrome") ||
                value.contains("firefox") || value.contains("opera") -> ExternalKind.BROWSER
            else -> ExternalKind.OTHER_APP
        }
    }

    /**
     * A focused foreign application window stacked above the target (permission
     * dialog, share sheet) hides the target even though the target window exists.
     */
    fun coveringWindow(windows: List<Window>, targetPackage: String): Window? {
        val target = windows
            .filter { it.packageName.equals(targetPackage, ignoreCase = true) }
            .maxByOrNull { it.layer } ?: return null
        return windows
            .filter {
                it.type == AccessibilityWindowPicker.TYPE_APPLICATION &&
                    it.focused &&
                    it.layer > target.layer &&
                    classify(it.packageName, targetPackage) == Foreground.FOREIGN
            }
            .maxByOrNull { it.layer }
    }

    /** In-app share sheets and permission prompts that must not be explored. */
    fun inAppDeadEnd(snapshot: ExplorerScreenSnapshot): ExternalKind? {
        val title = snapshot.title.trim().lowercase()
        if (SHARE_TITLES.any { title == it || title.startsWith("$it ") }) {
            return ExternalKind.SHARE_SHEET
        }
        val ids = snapshot.nodes.mapNotNull { it.viewIdResourceName?.lowercase() }
        if (ids.any { it.contains("permission_allow") || it.contains("permission_deny") }) {
            return ExternalKind.PERMISSION_DIALOG
        }
        if (ids.any { it.contains("chooser") || it.contains("share_sheet") }) {
            return ExternalKind.SHARE_SHEET
        }
        return null
    }

    private val SHARE_TITLES = listOf(
        "поделиться",
        "поделиться с помощью",
        "share",
        "share via",
        "share with",
        "открыть с помощью",
        "open with",
    )
}
