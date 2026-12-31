package ru.vox.assistant.data.mediacleanup

/** Short RU/EN copy for media-cleanup failure warnings (never dumps screen nodes). */
object MediaCleanupCopy {
    fun cleanupFailedWarning(localeIsRu: Boolean): String =
        if (localeIsRu) {
            "Воспроизведение не остановлено — проверьте плеер."
        } else {
            "Playback was not stopped — check the player."
        }
}
