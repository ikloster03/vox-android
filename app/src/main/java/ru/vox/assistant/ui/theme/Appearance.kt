package ru.vox.assistant.ui.theme

enum class Appearance {
    SYSTEM,
    LIGHT,
    DARK,
    ;

    fun isDark(systemDark: Boolean): Boolean = when (this) {
        SYSTEM -> systemDark
        LIGHT -> false
        DARK -> true
    }

    companion object {
        fun restore(value: String?): Appearance = entries.firstOrNull { it.name == value } ?: SYSTEM
    }
}
