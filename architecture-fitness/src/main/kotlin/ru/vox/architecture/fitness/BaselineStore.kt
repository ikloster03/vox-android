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
        private val SOURCE_FILE = Regex(""""sourceFile"\s*:\s*"([^"]+)"""")
        private val IMPORTED_FQN = Regex(""""importedFqn"\s*:\s*"([^"]+)"""")

        fun load(path: Path): BaselineStore {
            val text = path.toFile().readText()
            val sources = SOURCE_FILE.findAll(text).map { it.groupValues[1] }.toList()
            val fqns = IMPORTED_FQN.findAll(text).map { it.groupValues[1] }.toList()
            require(sources.size == fqns.size) {
                "Malformed baseline at $path: sourceFile count=${sources.size} importedFqn count=${fqns.size}"
            }
            val edges = LinkedHashSet<ImportEdge>()
            for (i in sources.indices) {
                edges += ImportEdge(sourceFile = sources[i], importedFqn = fqns[i])
            }
            return BaselineStore(edges)
        }

        fun of(vararg edges: ImportEdge): BaselineStore = BaselineStore(edges.toSet())
    }
}
