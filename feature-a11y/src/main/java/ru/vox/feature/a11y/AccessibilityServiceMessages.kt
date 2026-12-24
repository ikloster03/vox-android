package ru.vox.feature.a11y

/**
 * Shared user/agent-facing copy when Accessibility is missing or unbound.
 */
object AccessibilityServiceMessages {
    const val NOT_ACTIVE = "A11y сервис не активен"

    const val DISCONNECTED =
        "Сервис доступности Vox отключился (после сбоя или перезапуска). " +
            "Выключите и снова включите Vox в настройках Специальных возможностей Android, " +
            "затем повторите запрос."

    fun forMissingInstance(settingsEnabled: Boolean = false): String =
        if (settingsEnabled) DISCONNECTED else NOT_ACTIVE
}
