package ru.vox.architecture.fitness

import java.nio.file.Path

/**
 * Reviewed legacy import exceptions. Entries are exact (sourceFile + importedFqn).
 * A new forbidden import fails even when a different legacy pair is baselined.
 * A baselined pair that no longer exists is obsolete and must fail.
 */
class BaselineStore(private val edges: Set<ImportEdge>) {
    fun contains(edge: ImportEdge): Boolean = edges.contains(edge)

    fun all(): Set<ImportEdge> = edges

    fun obsoleteAmong(actual: Set<ImportEdge>): Set<ImportEdge> =
        edges.filterNot { actual.contains(it) }.toSet()

    fun unexpectedAmong(actual: Set<ImportEdge>): Set<ImportEdge> =
        actual.filterNot { edges.contains(it) }.toSet()

    companion object {
        fun load(path: Path): BaselineStore {
            val pairs = kotlinx.serialization.json.Json.decodeFromString<List<ImportEdge>>(
                path.toFile().readText(),
            )
            val edges = pairs.toSet()
            require(edges.size == pairs.size) { "Duplicate baseline pair at $path" }
            return BaselineStore(edges)
        }

        fun of(vararg edges: ImportEdge): BaselineStore = BaselineStore(edges.toSet())
    }
}
