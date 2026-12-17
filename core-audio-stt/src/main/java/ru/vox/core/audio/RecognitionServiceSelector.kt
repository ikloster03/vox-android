package ru.vox.core.audio

/**
 * Picks an external [android.speech.RecognitionService] component, never the host app package.
 */
object RecognitionServiceSelector {

    data class ServiceCandidate(
        val packageName: String,
        val className: String,
    ) {
        val componentFlattened: String get() = "$packageName/$className"
    }

    private val GOOGLE_PACKAGES = listOf(
        "com.google.android.as",
        "com.google.android.tts",
        "com.google.android.googlequicksearchbox",
    )

    private val XIAOMI_HINTS = listOf(
        "com.xiaomi",
        "com.miui",
        "com.mi.",
    )

    /**
     * @param ownPackage host app package (e.g. `ru.vox.assistant`) — always excluded
     * @param candidates discovered RecognitionService implementations
     */
    fun select(
        ownPackage: String,
        candidates: List<ServiceCandidate>,
    ): ServiceCandidate? {
        val external = candidates.filter {
            !it.packageName.equals(ownPackage, ignoreCase = true)
        }
        if (external.isEmpty()) return null

        GOOGLE_PACKAGES.forEach { preferred ->
            external.firstOrNull { it.packageName.equals(preferred, ignoreCase = true) }?.let { return it }
        }

        external.firstOrNull { candidate ->
            XIAOMI_HINTS.any { hint -> candidate.packageName.startsWith(hint, ignoreCase = true) }
        }?.let { return it }

        return external.first()
    }

    fun isOwnPackage(ownPackage: String, candidate: ServiceCandidate): Boolean =
        candidate.packageName.equals(ownPackage, ignoreCase = true)
}
