package ru.vox.assistant.data.mediacleanup

/**
 * JVM-pure models for post-run media cleanup (Explorer + Scenarios).
 * Wire values are lowercase for shareable reports.
 */
enum class MediaTriState(val wire: String) {
    YES("yes"),
    NO("no"),
    NA("n/a"),
    ;

    companion object {
        fun from(value: Boolean?): MediaTriState = when (value) {
            true -> YES
            false -> NO
            null -> NA
        }
    }
}

enum class MediaNotificationOutcome(val wire: String) {
    GONE("gone"),
    PAUSED("paused"),
    PLAYING("playing"),
    NA("n/a"),
}

data class MediaSessionId(
    val packageName: String,
    /** Stable tag from MediaController / session token hash. */
    val tag: String,
) {
    val key: String get() = "${packageName.lowercase()}|$tag"
}

data class MediaSessionInfo(
    val id: MediaSessionId,
    val playing: Boolean,
    val title: String? = null,
    val artist: String? = null,
)

data class MediaWindowInfo(
    val packageName: String,
    val isPip: Boolean,
    /** Small / floating application or system overlay likely to be a mini-player. */
    val isFloating: Boolean,
    val hasCloseControl: Boolean = false,
)

data class MediaCleanupSnapshot(
    val sessionKeys: Set<String>,
    val musicActive: Boolean,
) {
    companion object {
        val EMPTY = MediaCleanupSnapshot(emptySet(), musicActive = false)
    }
}

data class MediaCleanupReport(
    val mediaPaused: MediaTriState = MediaTriState.NA,
    val appClosed: MediaTriState = MediaTriState.NA,
    val pipLeft: MediaTriState = MediaTriState.NA,
    val mediaNotification: MediaNotificationOutcome = MediaNotificationOutcome.NA,
    /** recents_dismiss | kill_bg | none */
    val closedVia: String = RecentsDismissPolicy.CLOSED_VIA_NONE,
    val detail: String = "",
    val failed: Boolean = false,
) {
    fun wireDetail(): String =
        ru.vox.assistant.data.scenarios.ScenarioBatchSummaryFormatter.clipDetail(detail)

    companion object {
        fun skipped(reason: String) = MediaCleanupReport(
            detail = reason,
            failed = false,
        )
    }
}
