package ru.vox.feature.a11y

import android.view.accessibility.AccessibilityEvent

/**
 * Pure policy: should an accessibility event auto-pause an active Vox automation?
 * Distinguishes Vox's own marked actions from real user intervention.
 */
object UserInterventionPolicy {

    /**
     * Event types that indicate explicit user interaction.
     *
     * `TYPE_VIEW_SCROLLED` is intentionally excluded: apps emit it while opening
     * lists / rendering (e.g. Telegram after Vox `send_telegram_message`) without
     * any user touch, which caused false auto-pauses.
     */
    val USER_INTERACTION_EVENT_TYPES: Set<Int> = setOf(
        AccessibilityEvent.TYPE_TOUCH_INTERACTION_START,
        AccessibilityEvent.TYPE_VIEW_CLICKED,
        AccessibilityEvent.TYPE_VIEW_TEXT_CHANGED,
    )

    private val SYSTEM_PACKAGE_PREFIXES = listOf(
        "com.android.systemui",
        "com.android.server.telecom",
        "com.google.android.permissioncontroller",
        "com.android.permissioncontroller",
        "com.miui.securitycenter",
        "com.miui.notification",
    )

    fun isUserInteractionEventType(eventType: Int): Boolean =
        eventType in USER_INTERACTION_EVENT_TYPES

    fun isSystemPackage(packageName: String?): Boolean {
        if (packageName.isNullOrBlank()) return true
        return SYSTEM_PACKAGE_PREFIXES.any { packageName.startsWith(it) } ||
            packageName.startsWith("android") ||
            packageName == "com.android.settings"
    }

    /**
     * @param executionActive true when ActionExecutionTracker is RUNNING
     * @param ownActionActive true inside [VoxActionMarker] window
     * @param ownPackage Vox package (overlay / own UI)
     */
    fun shouldAutoPause(
        executionActive: Boolean,
        ownActionActive: Boolean,
        eventType: Int,
        eventPackage: String?,
        ownPackage: String = VoxAccessibilityService.OWN_PACKAGE,
    ): Boolean {
        if (!executionActive) return false
        if (ownActionActive) return false
        if (!isUserInteractionEventType(eventType)) return false
        if (eventPackage == ownPackage) return false
        if (isSystemPackage(eventPackage)) return false
        return true
    }
}
