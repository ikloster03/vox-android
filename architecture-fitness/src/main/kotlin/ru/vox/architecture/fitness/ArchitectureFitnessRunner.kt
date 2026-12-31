package ru.vox.architecture.fitness

import java.nio.file.Path

class ArchitectureFitnessRunner(
    private val repoRoot: Path,
    private val baselinePath: Path = repoRoot.resolve(
        "architecture-fitness/baselines/data-imports-presentation.json",
    ),
    private val moduleGraphPath: Path? = null,
) {
    fun run(): List<CheckReport> {
        val scanner = KotlinImportScanner(repoRoot)
        val baseline = BaselineStore.load(baselinePath)
        val productionFiles = scanner.scanAllProduction()

        val discoveryViolations = scanner.requirePositiveDiscovery()
        val discoveryReport = CheckReport(
            checkId = "KonsistSourceDiscovery",
            activation = CheckActivation.Active,
            statusDetail = "modules=${scanner.productionModules().size}",
            violations = discoveryViolations,
        )

        val reports = mutableListOf(
            discoveryReport,
            KonsistNoDataImportsPresentation.evaluate(productionFiles, baseline),
            KonsistNoDomainImportsAndroid.evaluate(productionFiles),
            KonsistLayerDependencyDirection.evaluate(scanner, baseline, productionFiles),
        )

        val graphPath = moduleGraphPath
            ?: repoRoot.resolve("architecture-fitness/build/module-graph.edges")
        if (graphPath.toFile().isFile) {
            val edges = ModuleGraphParser.parseFileText(graphPath.toFile().readText())
            reports += GradleForbiddenModuleEdges.evaluate(edges)
            reports += GradleNoModuleCycles.evaluate(edges)
        } else {
            reports += CheckReport(
                checkId = GradleForbiddenModuleEdges.CHECK_ID,
                activation = CheckActivation.Inactive,
                statusDetail =
                    "INACTIVE: module graph file missing at $graphPath " +
                        "(run Gradle task exportArchitectureModuleGraph first)",
            )
            reports += CheckReport(
                checkId = GradleNoModuleCycles.CHECK_ID,
                activation = CheckActivation.Inactive,
                statusDetail =
                    "INACTIVE: module graph file missing at $graphPath " +
                        "(run Gradle task exportArchitectureModuleGraph first)",
            )
        }

        return reports
    }

    fun assertGreen(reports: List<CheckReport> = run()) {
        val failures = reports.filter { it.violations.isNotEmpty() }
        val silentInactive = reports.filter {
            it.activation == CheckActivation.Inactive && it.statusDetail.isBlank()
        }
        if (failures.isEmpty() && silentInactive.isEmpty()) {
            reports.forEach { report ->
                println(
                    "OK ${report.checkId} activation=${report.activation} ${report.statusDetail}",
                )
            }
            return
        }
        val message = buildString {
            appendLine("Architecture fitness failed:")
            for (report in failures) {
                appendLine("- ${report.checkId} (${report.statusDetail})")
                for (v in report.violations) {
                    appendLine("  ${v.format()}")
                }
            }
            for (report in silentInactive) {
                appendLine("- ${report.checkId}: inactive without explicit status")
            }
        }
        error(message)
    }
}
