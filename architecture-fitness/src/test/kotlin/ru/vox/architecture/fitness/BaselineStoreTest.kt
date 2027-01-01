package ru.vox.architecture.fitness

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BaselineStoreTest {
    private val legacy = ImportEdge(
        sourceFile = "app/src/main/java/ru/vox/assistant/data/selfcheck/AndroidSelfCheckDeps.kt",
        importedFqn = "ru.vox.assistant.ui.navigation.VoxNavigation",
    )
    private val otherLegacy = ImportEdge(
        sourceFile =
            "app/src/main/java/ru/vox/assistant/data/explorer/AppExplorerSession.kt",
        importedFqn = "ru.vox.assistant.ui.navigation.VoxNavigation",
    )

    @Test
    fun loadProductionBaseline_hasExactlyThreeReviewedPairs() {
        val store = BaselineStore.load(RepoPaths.baseline)
        assertEquals(3, store.all().size)
        assertTrue(store.contains(legacy))
        assertTrue(store.contains(otherLegacy))
    }

    @Test(expected = IllegalArgumentException::class)
    fun invalidBaselineCannotCombineFieldsFromDifferentRecords() {
        val path = java.nio.file.Files.createTempFile("baseline", ".json")
        try {
            path.toFile().writeText("""[{"sourceFile":"a.kt"},{"importedFqn":"ui.B"}]""")
            BaselineStore.load(path)
        } finally {
            java.nio.file.Files.deleteIfExists(path)
        }
    }

    @Test
    fun newEdgeNotCoveredByDifferentLegacyBaseline() {
        val store = BaselineStore.of(legacy)
        val novel = ImportEdge(
            sourceFile = "app/src/main/java/ru/vox/assistant/data/fixtures/NewBadImport.kt",
            importedFqn = "ru.vox.assistant.ui.navigation.VoxNavigation",
        )
        assertFalse(store.contains(novel))
        assertEquals(setOf(novel), store.unexpectedAmong(setOf(legacy, novel)))
    }

    @Test
    fun obsoleteBaselineReportedWhenLegacyRemoved() {
        val store = BaselineStore.of(legacy, otherLegacy)
        val actual = setOf(otherLegacy)
        assertEquals(setOf(legacy), store.obsoleteAmong(actual))
    }
}
