package ru.vox.architecture.fitness

import com.lemonappdev.konsist.api.Konsist
import java.nio.file.Files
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

    fun discoveryCount(moduleDir: String): Int {
        val mainKotlin = moduleMainKotlin(moduleDir) ?: return 0
        if (!mainKotlin.exists() || !mainKotlin.isDirectory()) return 0
        return Konsist.scopeFromDirectory(rel(mainKotlin)).files.size
    }

    fun requirePositiveDiscovery(): List<FitnessViolation> {
        val violations = mutableListOf<FitnessViolation>()
        for (module in productionModules()) {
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

    fun scanModuleProduction(moduleDir: String): List<SourceFileImports> {
        val mainKotlin = moduleMainKotlin(moduleDir) ?: return emptyList()
        return scanDirectory(mainKotlin)
    }

    fun scanAllProduction(): List<SourceFileImports> =
        productionModules().flatMap { scanModuleProduction(it) }

    fun findDomainRoots(): List<Path> {
        val roots = mutableListOf<Path>()
        val coreDomain = repoRoot.resolve("core-domain/src/main")
        if (hasKotlinFiles(coreDomain)) {
            // Path is Iterable — use add(), not += (would reassign via plus).
            roots.add(coreDomain)
        }
        for (module in productionModules()) {
            val main = moduleMainKotlin(module) ?: continue
            Files.walk(main).use { stream ->
                stream.filter { it.isDirectory() && it.fileName.toString() == "domain" }
                    .forEach { dir ->
                        if (hasKotlinFiles(dir)) roots.add(dir)
                    }
            }
        }
        return roots.distinct()
    }

    fun scanPackages(
        files: List<SourceFileImports>,
        packagePrefix: String,
    ): List<SourceFileImports> =
        files.filter { it.packageName == packagePrefix || it.packageName.startsWith("$packagePrefix.") }

    private fun moduleMainKotlin(moduleDir: String): Path? {
        val javaPath = repoRoot.resolve("$moduleDir/src/main/java")
        val kotlinPath = repoRoot.resolve("$moduleDir/src/main/kotlin")
        return when {
            javaPath.exists() -> javaPath
            kotlinPath.exists() -> kotlinPath
            else -> null
        }
    }

    private fun hasKotlinFiles(root: Path): Boolean {
        if (!root.exists()) return false
        Files.walk(root).use { stream ->
            return stream.anyMatch { it.toString().endsWith(".kt") }
        }
    }
}

/** Convenience for Konsist package filters in layer checks. */
fun List<KotlinImportScanner.SourceFileImports>.inPackage(prefix: String) =
    filter { it.packageName == prefix || it.packageName.startsWith("$prefix.") }
