package ru.vox.feature.a11y

/**
 * Pure lifecycle rules for temporarily blanking the action overlay during
 * vision screenshots, without allocating Android framework types.
 */
object ActionOverlaySuppressPolicy {
    /** Brief wait after suppress so SurfaceFlinger can drop the hidden layer. */
    const val POST_SUPPRESS_SETTLE_MS = 40L

    /**
     * Whether the overlay should be shown again after capture finishes.
     * Restore only when the session still wants chrome and the run is active.
     */
    fun shouldRestoreAfterCapture(
        wasShowingBeforeSuppress: Boolean,
        runStillActive: Boolean,
    ): Boolean = wasShowingBeforeSuppress && runStillActive

    /**
     * Visibility while a suppress flag is held: hidden even if the session
     * would otherwise keep the overlay attached.
     */
    fun effectiveVisible(
        sessionWantsVisible: Boolean,
        suppressed: Boolean,
    ): Boolean = sessionWantsVisible && !suppressed
}
