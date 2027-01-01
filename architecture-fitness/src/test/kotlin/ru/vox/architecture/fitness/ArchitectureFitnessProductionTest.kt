package ru.vox.architecture.fitness

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Green-path gate against the real repository production sources + Gradle graph.
 */
class ArchitectureFitnessProductionTest {
    @Test
    fun productionSources_passWithReviewedBaselineAndExplicitDomainStatus() {
        val runner = ArchitectureFitnessRunner(
            repoRoot = RepoPaths.root,
            baselinePath = RepoPaths.baseline,
            moduleGraphPath = RepoPaths.moduleGraph,
        )
        val reports = runner.run()
        runner.assertGreen(reports)
        val byId = reports.associateBy { it.checkId }

        // Discovery must be positive for every existing module.
        val discovery = byId.getValue("KonsistSourceDiscovery")
        assertTrue(discovery.violations.isEmpty())

        val scanner = KotlinImportScanner(RepoPaths.root)
        for (module in scanner.productionModules()) {
            assertTrue(
                "expected production Kotlin in $module",
                scanner.discoveryCount(module) > 0,
            )
        }

        // data→ui baseline must match the three reviewed pairs exactly.
        val dataUi = byId.getValue(KonsistNoDataImportsPresentation.CHECK_ID)
        assertEquals(CheckActivation.Active, dataUi.activation)
        assertTrue(
            "unexpected data→ui violations: ${dataUi.violations}",
            dataUi.violations.isEmpty(),
        )

        // Domain rule must not silently pass.
        val domain = byId.getValue(KonsistNoDomainImportsAndroid.CHECK_ID)
        assertEquals(CheckActivation.Active, domain.activation)
        assertTrue(domain.violations.isEmpty())

        val layer = byId.getValue(KonsistLayerDependencyDirection.CHECK_ID)
        assertEquals(CheckActivation.Active, layer.activation)
        assertTrue(layer.violations.isEmpty())

        val forbidden = byId.getValue(GradleForbiddenModuleEdges.CHECK_ID)
        assertEquals(CheckActivation.Active, forbidden.activation)
        assertTrue(forbidden.violations.isEmpty())

        val cycles = byId.getValue(GradleNoModuleCycles.CHECK_ID)
        assertEquals(CheckActivation.Active, cycles.activation)
        assertTrue(cycles.violations.isEmpty())
    }

    @Test
    fun exportedModuleGraph_containsKnownCurrentEdgesAndNotFeatureToApp() {
        assertTrue(
            "module graph missing; exportArchitectureModuleGraph must run first: " +
                RepoPaths.moduleGraph,
            RepoPaths.moduleGraph.toFile().isFile,
        )
        val edges = ModuleGraphParser.parseFileText(RepoPaths.moduleGraph.toFile().readText())
        assertTrue(edges.any { it.from == ":app" && it.to == ":core-agent" })
        assertTrue(edges.any { it.from == ":core-agent" && it.to == ":core-domain" })
        assertTrue(edges.none { it.from == ":core-domain" })
        assertTrue(edges.any { it.from == ":feature-a11y" && it.to == ":core-data" })
        assertTrue(edges.none { it.from.startsWith(":feature-") && it.to == ":app" })
        // Harness module is not a production discovery target and is not a feature.
        assertTrue(
            ArchitectureModules.EXISTING_MODULE_DIRS.none { it == "architecture-fitness" },
        )
        assertTrue(
            edges.none { it.from == ":architecture-fitness" || it.to == ":architecture-fitness" },
        )
    }
}
