package ru.vox.assistant.ui.navigation

/**
 * Deep-link extras delivered to [ru.vox.assistant.MainActivity] (e.g. App Explorer completion).
 */
data class VoxDeepLink(
    val route: String,
    val explorerCompletionBanner: String? = null,
    val seq: Long = System.currentTimeMillis(),
) {
    companion object {
        fun explorerList(banner: String?): VoxDeepLink = VoxDeepLink(
            route = VoxNavigation.APP_EXPLORER,
            explorerCompletionBanner = banner,
        )
    }
}
