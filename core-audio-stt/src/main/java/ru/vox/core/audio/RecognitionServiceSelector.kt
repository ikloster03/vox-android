package ru.vox.core.audio

/**
 * Picks an external [android.speech.RecognitionService] component, never the host app package.
 *
 * Preference order (auto mode):
 * 1. Explicit user pin ([preferredComponentFlattened]), if still installed
 * 2. Google Speech Services (`com.google.android.tts`) — cloud RU works best on HyperOS
 * 3. Google app (`com.google.android.googlequicksearchbox`)
 * 4. Android System Intelligence / AiAi (`com.google.android.as`) — often weak for ru-RU offline
 * 5. Xiaomi / MIUI voice packages
 * 6. Any other external service
 */
object RecognitionServiceSelector {

    /** Empty / blank preferred component means automatic ranking. */
    const val PREFERRED_AUTO = ""

    data class ServiceCandidate(
        val packageName: String,
        val className: String,
    ) {
        val componentFlattened: String get() = "$packageName/$className"
    }

    /**
     * Google packages ordered for HyperOS / Android 16: prefer Speech Services & Search
     * before on-device AiAi, which frequently returns [android.speech.SpeechRecognizer.ERROR_NO_MATCH]
     * for Russian without a usable offline pack.
     */
    private val GOOGLE_PACKAGES = listOf(
        "com.google.android.tts",
        "com.google.android.googlequicksearchbox",
        "com.google.android.as",
    )

    private val XIAOMI_HINTS = listOf(
        "com.xiaomi",
        "com.miui",
        "com.mi.",
    )

    /**
     * Packages that expose [android.speech.RecognitionService] but are not general
     * speech recognizers (e.g. Home Assistant Companion). Skipped in auto ranking
     * unless the user explicitly pins them.
     */
    private val NON_STT_PACKAGE_PREFIXES = listOf(
        "io.homeassistant.companion",
        // Third-party AI apps expose RecognitionService stubs that fail with
        // ERROR_CLIENT / ERROR_INSUFFICIENT_PERMISSIONS when rotated onto after NO_MATCH.
        "ai.x.grok.bot",
        "com.anthropic.claude",
    )

    /**
     * @param ownPackage host app package (e.g. `ru.vox.assistant`) — always excluded
     * @param candidates discovered RecognitionService implementations
     * @param preferredComponentFlattened optional `package/class` pin from settings; blank = auto
     */
    fun select(
        ownPackage: String,
        candidates: List<ServiceCandidate>,
        preferredComponentFlattened: String? = null,
    ): ServiceCandidate? =
        rank(ownPackage, candidates, preferredComponentFlattened).firstOrNull()

    /**
     * Ordered external candidates for binding and service-rotation fallback.
     * Own package is never included. Auto mode also drops known non-STT packages.
     */
    fun rank(
        ownPackage: String,
        candidates: List<ServiceCandidate>,
        preferredComponentFlattened: String? = null,
    ): List<ServiceCandidate> {
        val external = candidates.filter {
            !it.packageName.equals(ownPackage, ignoreCase = true)
        }
        if (external.isEmpty()) return emptyList()

        val preferredPin = preferredComponentFlattened?.trim()?.takeIf { it.isNotEmpty() }
        val preferred = preferredPin?.let { pin ->
            external.firstOrNull { it.componentFlattened.equals(pin, ignoreCase = true) }
                ?: external.firstOrNull {
                    it.packageName.equals(pin, ignoreCase = true)
                }
        }

        val pool = external.filter { candidate ->
            val isPinnedPreferred = preferred != null &&
                candidate.componentFlattened.equals(preferred.componentFlattened, ignoreCase = true)
            isPinnedPreferred || !isLikelyNonSttPackage(candidate.packageName)
        }
        if (pool.isEmpty()) return emptyList()

        val remaining = if (preferred != null) {
            pool.filterNot { it.componentFlattened.equals(preferred.componentFlattened, ignoreCase = true) }
        } else {
            pool
        }

        val ordered = LinkedHashSet<ServiceCandidate>()
        preferred?.let { ordered.add(it) }

        GOOGLE_PACKAGES.forEach { pkg ->
            remaining.firstOrNull { it.packageName.equals(pkg, ignoreCase = true) }?.let { ordered.add(it) }
        }

        remaining.filter { candidate ->
            XIAOMI_HINTS.any { hint -> candidate.packageName.startsWith(hint, ignoreCase = true) }
        }.forEach { ordered.add(it) }

        remaining.forEach { ordered.add(it) }
        return ordered.toList()
    }

    fun isLikelyNonSttPackage(packageName: String): Boolean =
        NON_STT_PACKAGE_PREFIXES.any { packageName.startsWith(it, ignoreCase = true) }

    fun isOwnPackage(ownPackage: String, candidate: ServiceCandidate): Boolean =
        candidate.packageName.equals(ownPackage, ignoreCase = true)

    /** Short TalkBack-friendly label for settings / diagnostics. */
    fun friendlyLabel(candidate: ServiceCandidate): String =
        friendlyLabelForPackage(candidate.packageName)

    fun friendlyLabelForPackage(packageName: String): String = when {
        packageName.equals("com.google.android.tts", ignoreCase = true) ->
            "Google Speech Services"
        packageName.equals("com.google.android.googlequicksearchbox", ignoreCase = true) ->
            "Google (Search)"
        packageName.equals("com.google.android.as", ignoreCase = true) ->
            "Android System Intelligence (AiAi)"
        XIAOMI_HINTS.any { packageName.startsWith(it, ignoreCase = true) } ->
            "Xiaomi ($packageName)"
        else -> packageName
    }
}
