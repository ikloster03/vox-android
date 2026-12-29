package ru.vox.assistant.data.explorer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.vox.assistant.data.defaultapps.DefaultAppCategory
import ru.vox.assistant.data.defaultapps.DefaultAppSelection
import ru.vox.assistant.data.defaultapps.VoxBuiltInApps

class ExplorerBatchQueueBuilderTest {

    @Test
    fun buildsUniqueQueue_inCategoryOrder_skipsVoxAndMissing() {
        val selections = mapOf(
            DefaultAppCategory.MESSENGER to DefaultAppSelection("org.telegram.messenger", "Telegram"),
            DefaultAppCategory.SMS to null,
            DefaultAppCategory.MAIL to DefaultAppSelection("com.google.android.gm", "Gmail"),
            DefaultAppCategory.TASKS to VoxBuiltInApps.TASKS_DEFAULT,
            DefaultAppCategory.NOTES to VoxBuiltInApps.NOTES_DEFAULT,
            DefaultAppCategory.MAPS to DefaultAppSelection("ru.yandex.yandexmaps", "Яндекс Карты"),
            DefaultAppCategory.WEATHER to DefaultAppSelection("com.missing.weather", "Missing"),
            DefaultAppCategory.CLOCKS to DefaultAppSelection("com.android.deskclock", "Clock"),
            // Duplicate package later in order — should skip as DUPLICATE.
            DefaultAppCategory.CALLS_CONTACTS to DefaultAppSelection("org.telegram.messenger", "Telegram"),
            DefaultAppCategory.BROWSER to DefaultAppSelection("com.nolaunch.app", "NoLaunch"),
        )
        val installed = setOf(
            "org.telegram.messenger",
            "com.google.android.gm",
            "ru.yandex.yandexmaps",
            "com.android.deskclock",
            "com.nolaunch.app",
        )
        val launchable = setOf(
            "org.telegram.messenger",
            "com.google.android.gm",
            "ru.yandex.yandexmaps",
            "com.android.deskclock",
        )
        val result = ExplorerBatchQueueBuilder.build(
            selections = selections,
            isInstalled = { it in installed },
            isLaunchable = { it in launchable },
            perAppTimeoutMs = 60_000L,
        )

        assertEquals(
            listOf(
                "org.telegram.messenger",
                "com.google.android.gm",
                "com.android.deskclock",
                "ru.yandex.yandexmaps",
            ),
            result.items.map { it.packageName },
        )
        assertTrue(result.skips.any { it.reason == ExplorerBatchQueueBuilder.SkipReason.VOX_BUILTIN })
        assertTrue(result.skips.any { it.reason == ExplorerBatchQueueBuilder.SkipReason.UNASSIGNED })
        assertTrue(result.skips.any { it.reason == ExplorerBatchQueueBuilder.SkipReason.NOT_INSTALLED })
        assertTrue(result.skips.any { it.reason == ExplorerBatchQueueBuilder.SkipReason.NOT_LAUNCHABLE })
        assertTrue(result.skips.any { it.reason == ExplorerBatchQueueBuilder.SkipReason.DUPLICATE })
        assertEquals(4L * 60_000L, result.estimatedDurationMs)
    }

    @Test
    fun emptySelections_yieldEmptyQueue() {
        val result = ExplorerBatchQueueBuilder.build(
            selections = emptyMap(),
            isInstalled = { true },
            isLaunchable = { true },
        )
        assertTrue(result.items.isEmpty())
        assertTrue(result.skips.isNotEmpty())
        assertEquals(0L, result.estimatedDurationMs)
    }

    @Test
    fun formatEta_russianAndEnglish() {
        assertTrue(ExplorerBatchQueueBuilder.formatEta(0, true).contains("менее"))
        assertTrue(ExplorerBatchQueueBuilder.formatEta(90_000, true).contains("мин"))
        assertTrue(ExplorerBatchQueueBuilder.formatEta(90_000, false).contains("min"))
    }
}
