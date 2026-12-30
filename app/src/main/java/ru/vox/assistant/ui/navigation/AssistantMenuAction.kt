package ru.vox.assistant.ui.navigation

/**
 * Ordered overflow-menu actions on the Assistant (Chat) screen.
 * Pure list so navigation / UI tests can assert menu structure without Compose.
 */
enum class AssistantMenuAction {
    CLEAR_CHAT,
    MEMORY,
    PLAN,
}

object AssistantMenu {
    val actions: List<AssistantMenuAction> = listOf(
        AssistantMenuAction.CLEAR_CHAT,
        AssistantMenuAction.MEMORY,
        AssistantMenuAction.PLAN,
    )
}
