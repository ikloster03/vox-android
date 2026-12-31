package ru.vox.assistant.ui.navigation

/**
 * Root and nested app destinations for [ru.vox.assistant.MainActivity].
 * Pure data so unit / Release E2E tests can assert tab structure without Compose.
 */
object VoxNavigation {
    const val CHAT = "chat"
    const val TASKS = "tasks"
    const val NOTES = "notes"
    const val PLAN = "plan"
    const val MEMORY = "memory"
    const val SETTINGS = "settings"
    const val PERMISSIONS = "permissions"
    const val LANGUAGE = "language"
    const val MODELS = "models"
    const val LLM = "llm"
    const val ON_DEVICE_LLM = "on_device_llm"
    const val TEST = "test"
    const val DEFAULT_APPS = "default_apps"
    const val DEFAULT_APP_PICKER = "default_app_picker/{categoryId}"
    const val CATEGORY_ID_ARG = "categoryId"
    const val SYSTEM_APIS = "system_apis"
    const val APP_FUNCTIONS = "app_functions"
    const val MCP_SERVERS = "mcp_servers"
    const val MCP_SERVER_EDIT = "mcp_server_edit/{serverId}"
    const val SERVER_ID_ARG = "serverId"
    const val APP_EXPLORER = "app_explorer"
    const val APP_EXPLORER_DETAIL = "app_explorer_detail/{packageName}"
    const val APP_EXPLORER_PICKER = "app_explorer_picker"
    const val SELF_CHECK = "self_check"
    const val PACKAGE_NAME_ARG = "packageName"

    const val PLAN_COMPLETED = "plan_completed"
    const val PLAN_TASK = "plan_task/{taskId}"
    const val VOX_TASK = "vox_task/{taskId}"
    const val VOX_NOTE = "vox_note/{noteId}"
    const val MEMORY_FACT = "memory_fact/{factId}"
    const val MEMORY_ACTION = "memory_action/{recipeId}"
    const val NEW_ITEM_ID = "new"
    const val TASK_ID_ARG = "taskId"
    const val NOTE_ID_ARG = "noteId"
    const val FACT_ID_ARG = "factId"
    const val RECIPE_ID_ARG = "recipeId"

    /**
     * Root bottom-bar tabs only (Telegram-style pill).
     * Assistant · Tasks · Notes · Settings. Plan/Memory nested under Assistant.
     */
    val rootTabs: List<String> = listOf(CHAT, TASKS, NOTES, SETTINGS)

    /** Nested screens opened from the Settings hub. */
    val settingsHubDestinations: List<String> = listOf(
        PERMISSIONS,
        SYSTEM_APIS,
        APP_FUNCTIONS,
        MCP_SERVERS,
        DEFAULT_APPS,
        APP_EXPLORER,
        SELF_CHECK,
        LANGUAGE,
        MODELS,
        LLM,
        ON_DEVICE_LLM,
        TEST,
    )

    /**
     * Nested Assistant destinations (Plan / Memory roots + editors).
     * Hide floating pill; Back from Plan/Memory roots returns to [CHAT].
     */
    val planMemoryNestedDestinations: List<String> = listOf(
        PLAN,
        MEMORY,
        PLAN_COMPLETED,
        PLAN_TASK,
        MEMORY_FACT,
        MEMORY_ACTION,
    )

    /** Nested Tasks editor — hide floating pill; Back returns to [TASKS]. */
    val tasksNestedDestinations: List<String> = listOf(VOX_TASK)

    /** Nested Notes editor — hide floating pill; Back returns to [NOTES]. */
    val notesNestedDestinations: List<String> = listOf(VOX_NOTE)

    fun planTaskRoute(taskId: String = NEW_ITEM_ID): String = "plan_task/$taskId"

    fun voxTaskRoute(taskId: String = NEW_ITEM_ID): String = "vox_task/$taskId"

    fun voxNoteRoute(noteId: String = NEW_ITEM_ID): String = "vox_note/$noteId"

    fun memoryFactRoute(factId: String = NEW_ITEM_ID): String = "memory_fact/$factId"

    fun memoryActionRoute(recipeId: String): String = "memory_action/$recipeId"

    fun defaultAppPickerRoute(categoryId: String): String = "default_app_picker/$categoryId"

    fun mcpServerEditRoute(serverId: String = NEW_ITEM_ID): String = "mcp_server_edit/$serverId"

    fun isRootTab(route: String?): Boolean =
        route != null && route in rootTabs

    fun isNestedSettingsRoute(route: String?): Boolean {
        if (route == null) return false
        if (route in settingsHubDestinations) return true
        if (route.startsWith("default_app_picker/")) return true
        if (route.startsWith("mcp_server_edit/")) return true
        if (route.startsWith("app_explorer_detail/")) return true
        if (route == APP_EXPLORER_PICKER) return true
        return false
    }

    fun appExplorerDetailRoute(packageName: String): String =
        "app_explorer_detail/${android.net.Uri.encode(packageName)}"

    fun isNestedPlanMemoryRoute(route: String?): Boolean {
        if (route == null) return false
        if (route == PLAN || route == MEMORY) return true
        if (route == PLAN_COMPLETED) return true
        if (route.startsWith("plan_task/")) return true
        if (route.startsWith("memory_fact/")) return true
        if (route.startsWith("memory_action/")) return true
        return false
    }

    fun isNestedTasksRoute(route: String?): Boolean {
        if (route == null) return false
        return route.startsWith("vox_task/")
    }

    fun isNestedNotesRoute(route: String?): Boolean {
        if (route == null) return false
        return route.startsWith("vox_note/")
    }

    /** Floating bottom pill is shown only on root tabs. */
    fun showsBottomBar(route: String?): Boolean = isRootTab(route)

    fun titleResFor(route: String): Int? = when {
        route == CHAT -> ru.vox.assistant.R.string.nav_assistant
        route == TASKS -> ru.vox.assistant.R.string.nav_tasks
        route == NOTES -> ru.vox.assistant.R.string.nav_notes
        route == PLAN -> ru.vox.assistant.R.string.nav_plan
        route == MEMORY -> ru.vox.assistant.R.string.nav_memory
        route == SETTINGS -> ru.vox.assistant.R.string.nav_settings
        route == PERMISSIONS -> ru.vox.assistant.R.string.settings_permissions
        route == SYSTEM_APIS -> ru.vox.assistant.R.string.settings_system_apis
        route == APP_FUNCTIONS -> ru.vox.assistant.R.string.settings_app_functions
        route == MCP_SERVERS -> ru.vox.assistant.R.string.settings_mcp
        route == DEFAULT_APPS -> ru.vox.assistant.R.string.settings_default_apps
        route == APP_EXPLORER -> ru.vox.assistant.R.string.settings_app_explorer
        route == APP_EXPLORER_PICKER -> ru.vox.assistant.R.string.settings_app_explorer_picker
        route == SELF_CHECK -> ru.vox.assistant.R.string.settings_self_check
        route == LANGUAGE -> ru.vox.assistant.R.string.settings_language
        route == MODELS -> ru.vox.assistant.R.string.nav_models
        route == LLM -> ru.vox.assistant.R.string.nav_llm
        route == ON_DEVICE_LLM -> ru.vox.assistant.R.string.settings_on_device_llm
        route == TEST -> ru.vox.assistant.R.string.nav_test
        route == PLAN_COMPLETED -> ru.vox.assistant.R.string.plan_section_done
        route.startsWith("plan_task/") -> ru.vox.assistant.R.string.plan_dialog_edit_title
        route.startsWith("vox_task/") -> ru.vox.assistant.R.string.tasks_dialog_edit_title
        route.startsWith("vox_note/") -> ru.vox.assistant.R.string.notes_dialog_edit_title
        route.startsWith("memory_fact/") -> ru.vox.assistant.R.string.memory_dialog_edit_title
        route.startsWith("memory_action/") -> ru.vox.assistant.R.string.memory_action_detail_title
        route.startsWith("default_app_picker/") -> ru.vox.assistant.R.string.settings_default_apps_picker
        route.startsWith("mcp_server_edit/") -> ru.vox.assistant.R.string.settings_mcp_edit
        route.startsWith("app_explorer_detail/") -> ru.vox.assistant.R.string.settings_app_explorer_detail
        else -> null
    }
}
