package ru.vox.assistant.data.actionmemory

/**
 * Recipes must never auto-record destructive delete flows — confirmation stays mandatory.
 */
object ActionRecipeDestructivePolicy {
    private val DESTRUCTIVE_TOOLS = setOf(
        "forget_fact",
        "delete_plan_task",
    )

    private val DESTRUCTIVE_HINTS = Regex(
        """(?i)(удал|delete|erase|remove\s+all|стереть|очистить\s+чат)""",
    )

    fun isDestructiveTool(toolName: String): Boolean =
        toolName.trim().lowercase() in DESTRUCTIVE_TOOLS

    fun isDestructiveQuery(userQuery: String): Boolean =
        DESTRUCTIVE_HINTS.containsMatchIn(userQuery)

    fun isDestructiveStepLabel(label: String): Boolean =
        DESTRUCTIVE_HINTS.containsMatchIn(label)
}
