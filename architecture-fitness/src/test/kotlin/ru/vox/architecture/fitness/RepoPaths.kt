package ru.vox.architecture.fitness

import java.nio.file.Path
import java.nio.file.Paths

object RepoPaths {
    val root: Path =
        Paths.get(
            System.getProperty("vox.repo.root")
                ?: error("Missing system property vox.repo.root"),
        ).toAbsolutePath().normalize()

    val fixtures: Path = root.resolve("docs/architecture/fixtures/fitness")

    val baseline: Path =
        root.resolve("architecture-fitness/baselines/data-imports-presentation.json")

    val moduleGraph: Path =
        root.resolve("architecture-fitness/build/module-graph.edges")
}
