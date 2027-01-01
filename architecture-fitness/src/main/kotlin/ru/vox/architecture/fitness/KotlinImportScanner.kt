package ru.vox.architecture.fitness

import com.lemonappdev.konsist.api.Konsist
import java.nio.file.Path
import kotlin.io.path.exists
import kotlin.io.path.isDirectory
import kotlin.io.path.relativeTo

/**
 * Scans production Kotlin via Konsist. Resolves import aliases to the underlying FQN
 * (`import foo.Bar as Baz` still counts as importing `foo.Bar`).
 */
class KotlinImportScanner(
    private val repoRoot: Path,
) {
    data class SourceFileImports(
        val repoRelativePath: String,
        val packageName: String,
        val importedFqns: List<String>,
    )

    fun productionModules(): List<String> = ArchitectureModules.EXISTING_MODULE_DIRS

    fun discoveryCount(moduleDir: String): Int =
        sourceRoots(moduleDir).sumOf { Konsist.scopeFromDirectory(rel(it)).files.size }

    fun requirePositiveDiscovery(modules: List<String> = productionModules()): List<FitnessViolation> {
        val violations = mutableListOf<FitnessViolation>()
        for (module in modules) {
            val count = discoveryCount(module)
            if (count <= 0) {
                violations += FitnessViolation(
                    checkId = "KonsistSourceDiscovery",
                    source = module,
                    target = "production source set",
                    boundary = "ADR-0002 / every existing module must yield Kotlin files",
                    detail = "discovered=0 (package rename or excluded source root?)",
                )
            }
        }
        return violations
    }

    fun scanDirectory(directory: Path): List<SourceFileImports> {
        if (!directory.exists() || !directory.isDirectory()) return emptyList()
        // Konsist resolves directories relative to the process CWD (repo root in tests).
        val scope = Konsist.scopeFromDirectory(rel(directory))
        return scope.files.map { file ->
            val absolute = Path.of(file.path).toAbsolutePath().normalize()
            val relative = if (absolute.startsWith(repoRoot)) {
                absolute.relativeTo(repoRoot).toString().replace('\\', '/')
            } else {
                file.path.replace('\\', '/')
            }
            SourceFileImports(
                repoRelativePath = relative,
                packageName = file.packagee?.name.orEmpty(),
                importedFqns = file.imports.map { it.name },
            )
        }
    }

    private fun rel(path: Path): String {
        val absolute = path.toAbsolutePath().normalize()
        return if (absolute.startsWith(repoRoot)) {
            absolute.relativeTo(repoRoot).toString().replace('\\', '/')
        } else {
            absolute.toString()
        }
    }

    private fun sourceRoots(moduleDir: String): List<Path> =
        listOf("java", "kotlin").map { repoRoot.resolve("$moduleDir/src/main/$it") }
            .filter { it.isDirectory() }

    fun scanModuleProduction(moduleDir: String): List<SourceFileImports> =
        sourceRoots(moduleDir).flatMap(::scanDirectory)

    fun scanAllProduction(): List<SourceFileImports> =
        productionModules().flatMap(::scanModuleProduction)
}

/** Convenience for Konsist package filters in layer checks. */
fun List<KotlinImportScanner.SourceFileImports>.inPackage(prefix: String) =
    filter { it.packageName == prefix || it.packageName.startsWith("$prefix.") }
