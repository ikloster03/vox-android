package ru.vox.architecture.fitness

object GradleForbiddenModuleEdges {
    const val CHECK_ID = "GradleForbiddenModuleEdges"
    const val BOUNDARY =
        "ADR-0002 TARGET-T4 / feature modules must not depend on :app"

    fun evaluate(edges: Collection<ModuleEdge>): CheckReport {
        val violations = mutableListOf<FitnessViolation>()
        for (edge in edges) {
            if (isFeatureModule(edge.from) && edge.to == ":app") {
                violations += FitnessViolation(
                    checkId = CHECK_ID,
                    source = edge.from,
                    target = edge.to,
                    boundary = BOUNDARY,
                    detail = "forbidden feature → app Gradle edge",
                )
            }
        }
        return CheckReport(
            checkId = CHECK_ID,
            activation = CheckActivation.Active,
            statusDetail = "active; edges=${edges.size}",
            violations = violations,
        )
    }

    private fun isFeatureModule(path: String): Boolean =
        path == ":feature-a11y" ||
            path == ":feature-voice-assistant" ||
            path.startsWith(":feature-")
}

object GradleNoModuleCycles {
    const val CHECK_ID = "GradleNoModuleCycles"
    const val BOUNDARY = "ADR-0002 TARGET-T4 / Gradle module graph must be acyclic"

    fun evaluate(edges: Collection<ModuleEdge>): CheckReport {
        val adjacency = linkedMapOf<String, MutableList<String>>()
        for (edge in edges) {
            adjacency.getOrPut(edge.from) { mutableListOf() }.add(edge.to)
            adjacency.putIfAbsent(edge.to, mutableListOf())
        }

        val visiting = linkedSetOf<String>()
        val visited = linkedSetOf<String>()
        val stack = ArrayDeque<String>()
        val cycles = mutableListOf<List<String>>()

        fun dfs(node: String) {
            if (node in visited) return
            if (node in visiting) {
                val idx = stack.indexOf(node)
                if (idx >= 0) {
                    cycles += stack.drop(idx) + node
                }
                return
            }
            visiting += node
            stack.addLast(node)
            for (next in adjacency[node].orEmpty()) {
                dfs(next)
            }
            stack.removeLast()
            visiting -= node
            visited += node
        }

        for (node in adjacency.keys) {
            dfs(node)
        }

        val violations = cycles.distinctBy { it.joinToString(">") }.map { cycle ->
            FitnessViolation(
                checkId = CHECK_ID,
                source = cycle.first(),
                target = cycle.drop(1).joinToString(" → "),
                boundary = BOUNDARY,
                detail = "cycle: ${cycle.joinToString(" → ")}",
            )
        }

        return CheckReport(
            checkId = CHECK_ID,
            activation = CheckActivation.Active,
            statusDetail = "active; edges=${edges.size}",
            violations = violations,
        )
    }
}

object ModuleGraphParser {
    fun parseLines(lines: Iterable<String>): List<ModuleEdge> =
        lines.mapNotNull { raw ->
            val line = raw.trim()
            if (line.isEmpty() || line.startsWith("#")) return@mapNotNull null
            val parts = line.split("->", "→").map { it.trim() }
            require(parts.size == 2) { "Malformed module edge: $line" }
            ModuleEdge(from = normalize(parts[0]), to = normalize(parts[1]))
        }

    fun parseFileText(text: String): List<ModuleEdge> =
        parseLines(text.lineSequence().asIterable())

    private fun normalize(name: String): String =
        if (name.startsWith(":")) name else ":$name"
}
