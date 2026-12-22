package ru.vox.assistant.ui.navigation

/**
 * Root and nested app destinations for [ru.vox.assistant.MainActivity].
 * Pure data so unit / Release E2E tests can assert tab structure without Compose.
 */
object VoxNavigation {
    const val CHAT = "chat"
    const val PLAN = "plan"
    const val MEMORY = "memory"
    const val SETTINGS = "settings"
    const val PERMISSIONS = "permissions"
    const val MODELS = "models"
    const val LLM = "llm"
    const val TEST = "test"

    /** Root bottom-bar tabs only (Telegram-style pill). */
    val rootTabs: List<String> = listOf(CHAT, PLAN, MEMORY, SETTINGS)

    /** Nested screens opened from the Settings hub. */
    val settingsHubDestinations: List<String> = listOf(
        PERMISSIONS,
        MODELS,
        LLM,
        TEST,
    )

    fun isRootTab(route: String?): Boolean =
        route != null && route in rootTabs

    fun isNestedSettingsRoute(route: String?): Boolean =
        route != null && route in settingsHubDestinations

    /** Floating bottom pill is shown only on Chat, Plan, Memory, and Settings hub. */
    fun showsBottomBar(route: String?): Boolean = isRootTab(route)

    fun titleResFor(route: String): Int? = when (route) {
        CHAT -> ru.vox.assistant.R.string.nav_chat
        PLAN -> ru.vox.assistant.R.string.nav_plan
        MEMORY -> ru.vox.assistant.R.string.nav_memory
        SETTINGS -> ru.vox.assistant.R.string.nav_settings
        PERMISSIONS -> ru.vox.assistant.R.string.settings_permissions
        MODELS -> ru.vox.assistant.R.string.nav_models
        LLM -> ru.vox.assistant.R.string.nav_llm
        TEST -> ru.vox.assistant.R.string.nav_test
        else -> null
    }
}
