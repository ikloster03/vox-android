package ru.vox.architecture.fitness

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

/**
 * Negative and positive fixtures for architecture fitness (task 3.1 / 3.2).
 * Each failing case asserts the diagnostic names source, target and boundary.
 */
class ArchitectureFitnessFixtureTest {
    private val scanner = KotlinImportScanner(RepoPaths.root)
    private val productionBaseline = BaselineStore.load(RepoPaths.baseline)

    @Test
    fun mixedSourceRoots_scanBothAndCatchForbiddenKotlinImport() {
        val module = "docs/architecture/fixtures/fitness/mixed"
        val files = scanner.scanModuleProduction(module)
        assertEquals(3, scanner.discoveryCount(module))
        val domain = KonsistNoDomainImportsAndroid.evaluate(files)
        assertEquals("android.content.Context", domain.violations.single().target)
        val report = KonsistNoDataImportsPresentation.evaluate(files, BaselineStore.of())
        assertTrue(report.violations.single().source.endsWith("NewBadImport.kt"))
    }

    @Test
    fun passingFixture_dataDoesNotImportUi() {
        val files = scanner.scanDirectory(RepoPaths.fixtures.resolve("passing"))
        assertTrue(files.isNotEmpty())
        val domain = KonsistNoDomainImportsAndroid.evaluate(files)
        assertEquals(CheckActivation.Inactive, domain.activation)
        val report = KonsistNoDataImportsPresentation.evaluate(
            files,
            BaselineStore.of(),
            pathMapper = { path ->
                // Normalize absolute fixture paths to stable relative keys for assertions.
                val marker = "docs/architecture/fixtures/fitness/"
                val idx = path.indexOf(marker)
                if (idx >= 0) path.substring(idx) else path
            },
        )
        assertTrue(report.violations.isEmpty())
        assertEquals(CheckActivation.Active, report.activation)
    }

    @Test
    fun failingNewDataUiImport_failsEvenWithDifferentLegacyBaselined() {
        val files = scanner.scanDirectory(RepoPaths.fixtures.resolve("failing-new-data-ui"))
        // Baseline contains only production legacy pairs — not this fixture file.
        val report = KonsistNoDataImportsPresentation.evaluate(files, productionBaseline) { path ->
            normalizeFixturePath(path)
        }
        assertTrue(report.violations.isNotEmpty())
        val v = report.violations.first()
        assertEquals(KonsistNoDataImportsPresentation.CHECK_ID, v.checkId)
        assertTrue(v.source.contains("NewBadImport.kt"))
        assertTrue(v.target.contains("ru.vox.assistant.ui"))
        assertTrue(v.boundary.contains("ADR-000"))
        assertTrue(v.detail.contains("new forbidden"))
    }

    @Test
    fun failingImportAlias_stillDetectedAsPresentationImport() {
        val files = scanner.scanDirectory(RepoPaths.fixtures.resolve("failing-import-alias"))
        val report = KonsistNoDataImportsPresentation.evaluate(files, BaselineStore.of()) { path ->
            normalizeFixturePath(path)
        }
        assertTrue(
            "alias import must surface as ActionTransparencyCoordinator FQN, got: " +
                report.violations,
            report.violations.any {
                it.target ==
                    "ru.vox.assistant.ui.assistant.ActionTransparencyCoordinator"
            },
        )
    }

    @Test
    fun obsoleteBaseline_failsAndCannotCoverNewEdge() {
        val files = scanner.scanDirectory(RepoPaths.fixtures.resolve("passing"))
        val phantom = ImportEdge(
            sourceFile = "docs/architecture/fixtures/fitness/passing/data/MissingLegacy.kt",
            importedFqn = "ru.vox.assistant.ui.navigation.VoxNavigation",
        )
        val novel = ImportEdge(
            sourceFile = "docs/architecture/fixtures/fitness/passing/data/OkData.kt",
            importedFqn = "ru.vox.assistant.ui.navigation.VoxNavigation",
        )
        // Passing fixture has no ui imports; phantom baseline is obsolete.
        val report = KonsistNoDataImportsPresentation.evaluate(
            files,
            BaselineStore.of(phantom),
        ) { path -> normalizeFixturePath(path) }
        assertTrue(report.violations.any { it.detail.contains("obsolete baseline") })
        // Adding a real new edge must still be unexpected relative to a different phantom.
        val withNovel = setOf(novel)
        val store = BaselineStore.of(phantom)
        assertTrue(store.unexpectedAmong(withNovel).contains(novel))
        assertTrue(store.obsoleteAmong(withNovel).contains(phantom))
    }

    @Test
    fun emptyProductionSources_failDiscovery() {
        val emptyRoot = RepoPaths.fixtures.resolve("failing-empty-sources")
        assertTrue(Files.isDirectory(emptyRoot))
        val count = scanner.scanDirectory(emptyRoot).size
        assertEquals(0, count)
        val violation = scanner.requirePositiveDiscovery(
            listOf("docs/architecture/fixtures/fitness/failing-empty-sources"),
        ).single()
        assertTrue(violation.source.endsWith("failing-empty-sources"))
        assertTrue(violation.format().contains("boundary=ADR-0002"))
    }

    @Test
    fun moduleCycleFixture_failsGradleNoModuleCycles() {
        val edges = ModuleGraphParser.parseFileText(
            RepoPaths.fixtures.resolve("failing-module-cycle/graph.edges").toFile().readText(),
        )
        val report = GradleNoModuleCycles.evaluate(edges)
        assertTrue(report.violations.isNotEmpty())
        val v = report.violations.first()
        assertEquals(GradleNoModuleCycles.CHECK_ID, v.checkId)
        assertTrue(v.detail.contains("cycle"))
        assertTrue(v.boundary.contains("ADR-0002"))
    }

    @Test
    fun featureToAppFixture_failsGradleForbiddenModuleEdges() {
        val edges = ModuleGraphParser.parseFileText(
            RepoPaths.fixtures.resolve("failing-feature-to-app/graph.edges").toFile().readText(),
        )
        val report = GradleForbiddenModuleEdges.evaluate(edges)
        assertTrue(report.violations.isNotEmpty())
        val v = report.violations.first()
        assertEquals(":feature-a11y", v.source)
        assertEquals(":app", v.target)
        assertTrue(v.boundary.contains("ADR-0002"))
    }

    @Test
    fun domainWithAndroidFixture_failsWhenDomainActive() {
        val domainRoot = RepoPaths.fixtures.resolve("domain-with-android/domain")
        val report = KonsistNoDomainImportsAndroid.evaluate(
            scanner.scanDirectory(domainRoot),
        )
        assertEquals(CheckActivation.Active, report.activation)
        assertTrue(report.violations.isNotEmpty())
        val v = report.violations.first()
        assertTrue(v.target.startsWith("android."))
        assertTrue(v.boundary.contains("ADR-000"))
    }

    @Test
    fun domainPureFixture_passesWhenDomainActive() {
        val domainRoot = RepoPaths.fixtures.resolve("domain-pure/domain")
        val report = KonsistNoDomainImportsAndroid.evaluate(
            scanner.scanDirectory(domainRoot),
        )
        assertEquals(CheckActivation.Active, report.activation)
        assertTrue(report.violations.isEmpty())
    }

    private fun normalizeFixturePath(path: String): String {
        val marker = "docs/architecture/fixtures/fitness/"
        val idx = path.indexOf(marker)
        return if (idx >= 0) path.substring(idx).replace('\\', '/') else path.replace('\\', '/')
    }
}
