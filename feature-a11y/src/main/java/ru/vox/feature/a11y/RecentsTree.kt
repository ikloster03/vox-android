package ru.vox.feature.a11y

/**
 * Lightweight Recents / Overview node. Unlike distilled nodes it keeps unlabeled
 * containers and custom accessibility actions so a task card can be located and
 * dismissed without pressing Clear All.
 */
data class RecentsNode(
    val id: Int,
    val parentId: Int? = null,
    val text: String? = null,
    val desc: String? = null,
    val cls: String? = null,
    val viewId: String? = null,
    val hostPackage: String? = null,
    val clickable: Boolean = false,
    val scrollable: Boolean = false,
    val left: Int = 0,
    val top: Int = 0,
    val right: Int = 0,
    val bottom: Int = 0,
    /** Standard ACTION_DISMISS or custom actions exposed by the node. */
    val actions: List<RecentsAction> = emptyList(),
) {
    val width: Int get() = (right - left).coerceAtLeast(0)
    val height: Int get() = (bottom - top).coerceAtLeast(0)
    val area: Long get() = width.toLong() * height
    val centerX: Int get() = (left + right) / 2
    val centerY: Int get() = (top + bottom) / 2
}

data class RecentsAction(
    val id: Int,
    val label: String? = null,
    val isDismiss: Boolean = false,
)

data class RecentsSnapshot(
    val hostPackage: String?,
    val nodes: List<RecentsNode>,
    val screenW: Int,
    val screenH: Int,
) {
    companion object {
        val EMPTY = RecentsSnapshot(null, emptyList(), 0, 0)
    }
}

object RecentsHosts {
    const val HYPEROS = "com.miui.home"

    private val KNOWN = setOf(
        HYPEROS,
        "com.mi.android.globallauncher",
        "com.android.launcher",
        "com.android.launcher3",
        "com.google.android.apps.nexuslauncher",
        "com.sec.android.app.launcher",
        "com.huawei.android.launcher",
        "com.oppo.launcher",
        "com.android.systemui",
    )

    fun isHost(pkg: String?, defaultHome: String? = null): Boolean {
        val p = pkg?.lowercase().orEmpty()
        if (p.isEmpty() || p == VoxAccessibilityService.OWN_PACKAGE) return false
        if (p in KNOWN) return true
        if (!defaultHome.isNullOrBlank() && p == defaultHome.lowercase()) return true
        return p.contains("launcher")
    }
}
