package ru.vox.assistant.data.explorer

import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.feature.a11y.explorer.ExplorationStatus

class ExplorerCompletionCopyTest {

    @Test
    fun completedBannerAndTtsRu() {
        val banner = ExplorerCompletionCopy.banner(
            appLabel = "Часы",
            status = ExplorationStatus.COMPLETED,
            screenCount = 12,
            localeIsRu = true,
        )
        val tts = ExplorerCompletionCopy.tts(
            appLabel = "Часы",
            status = ExplorationStatus.COMPLETED,
            screenCount = 12,
            localeIsRu = true,
        )
        assertTrue(banner.contains("Часы"))
        assertTrue(banner.contains("12"))
        assertTrue(banner.contains("завершено"))
        assertTrue(tts.contains("Часы"))
        assertTrue(tts.contains("12"))
        assertTrue(!tts.contains("node-"))
    }

    @Test
    fun stoppedAndPartialCopy() {
        val stopped = ExplorerCompletionCopy.banner(
            appLabel = "Gmail",
            status = ExplorationStatus.PARTIAL,
            screenCount = 3,
            localeIsRu = true,
            cancelled = true,
        )
        val partial = ExplorerCompletionCopy.banner(
            appLabel = "Gmail",
            status = ExplorationStatus.PARTIAL,
            screenCount = 3,
            localeIsRu = true,
            cancelled = false,
        )
        assertTrue(stopped.contains("остановлено"))
        assertTrue(partial.contains("частично"))
    }

    @Test
    fun exploringLabel() {
        assertTrue(
            ExplorerCompletionCopy.exploringLabel("Часы", localeIsRu = true)
                .contains("Исследую"),
        )
        assertTrue(
            ExplorerCompletionCopy.exploringLabel("Clock", localeIsRu = false)
                .contains("Exploring"),
        )
    }
}
