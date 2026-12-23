package ru.vox.assistant.ui.navigation

/**
 * Formats the Settings hub version footer (and TalkBack description).
 * Pure so unit tests can assert the product contract without Compose/BuildConfig.
 */
object AppVersionLabel {
    fun display(versionName: String, versionCode: Int): String =
        "Vox v$versionName ($versionCode)"

    fun contentDescription(versionName: String, versionCode: Int): String =
        "Vox $versionName ($versionCode)"
}
