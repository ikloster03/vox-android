package ru.vox.assistant.data

interface DeviceDestinations {
    fun selfCheck(): Boolean
    fun explorer(banner: String): Boolean
}

interface RecipeProgress {
    fun isRunning(): Boolean
    fun report(type: String, description: String)
}

/** Resolve the active execution for each notification, never retain a detached host. */
class RecipeProgressPort(private val current: () -> RecipeProgress?) {
    fun active(): Boolean = current()?.isRunning() == true

    fun report(type: String, description: String): Boolean {
        val host = current()?.takeIf { it.isRunning() } ?: return false
        host.report(type, description)
        return true
    }
}
