package ru.vox.assistant.device

/**
 * User-facing strings for [AppLauncher.open] / `open_app`.
 */
object OpenAppMessages {

    fun displayName(label: String?, packageName: String): String =
        label?.trim()?.takeIf { it.isNotEmpty() } ?: packageName

    fun opened(displayName: String): String = "Открыто: $displayName"

    fun failed(displayName: String): String = "Не удалось открыть: $displayName"

    fun notFound(query: String): String = "Приложение не найдено: $query"

    fun emptyQuery(): String = "Пустое имя приложения"
}
