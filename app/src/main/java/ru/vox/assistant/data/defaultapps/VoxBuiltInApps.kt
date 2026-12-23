package ru.vox.assistant.data.defaultapps

/**
 * Built-in Vox package identity for default-app categories that ship offline features in-app.
 */
object VoxBuiltInApps {
    const val PACKAGE_NAME = "ru.vox.assistant"
    const val APP_LABEL = "Vox"

    val TASKS_DEFAULT = DefaultAppSelection(
        packageName = PACKAGE_NAME,
        appLabel = APP_LABEL,
    )

    val NOTES_DEFAULT = DefaultAppSelection(
        packageName = PACKAGE_NAME,
        appLabel = APP_LABEL,
    )

    fun isVoxPackage(packageName: String?): Boolean =
        !packageName.isNullOrBlank() &&
            packageName.equals(PACKAGE_NAME, ignoreCase = true)
}
