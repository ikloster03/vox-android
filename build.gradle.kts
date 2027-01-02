plugins {
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    // --- Kotlin quality ratchet (PR #90 / roadmap 08) ---
    // Keep separate from architecture-fitness (PR #89) plugin wiring.
    alias(libs.plugins.detekt) apply false
    alias(libs.plugins.ktlint) apply false

    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    // Architecture fitness (PR #89) — keep separate from Detekt/ktlint (PR #90)
    alias(libs.plugins.kotlin.jvm) apply false
}

// --- Kotlin quality ratchet (PR #90 / roadmap 08) ---
// Apply Detekt + ktlint to every Kotlin Android module.
// Baseline regeneration is NEVER part of kotlinQualityCheck / CI.
val kotlinQualityModuleNames = setOf(
    "app",
    "core-agent",
    "core-audio-stt",
    "core-data",
    "core-debug",
    "core-llm",
    "feature-a11y",
    "feature-notes",
    "feature-voice-assistant",
)
val ktlintToolVersion = libs.versions.ktlint.get()

subprojects {
    if (name !in kotlinQualityModuleNames) return@subprojects

    apply(plugin = "io.gitlab.arturbosch.detekt")
    apply(plugin = "org.jlleitschuh.gradle.ktlint")

    extensions.configure<io.gitlab.arturbosch.detekt.extensions.DetektExtension>("detekt") {
        buildUponDefaultConfig = false
        allRules = false
        parallel = true
        ignoreFailures = false
        config.setFrom(rootProject.files("config/detekt/detekt.yml"))
        // detektDebug writes config/detekt/baselines/<module>-debug.xml (variant suffix).
        baseline = rootProject.file("config/detekt/baselines/${project.name}.xml")
        source.setFrom(
            "src/main/java",
            "src/main/kotlin",
            "src/test/java",
            "src/test/kotlin",
            "src/debug/java",
            "src/debug/kotlin",
        )
        basePath = rootProject.projectDir.absolutePath
    }

    tasks.withType<io.gitlab.arturbosch.detekt.Detekt>().configureEach {
        jvmTarget = "17"
        reports {
            html.required.set(true)
            sarif.required.set(true)
            md.required.set(true)
            txt.required.set(false)
            xml.required.set(false)
        }
        exclude("**/build/**")
        exclude("**/generated/**")
    }

    tasks.withType<io.gitlab.arturbosch.detekt.DetektCreateBaselineTask>().configureEach {
        jvmTarget = "17"
        exclude("**/build/**")
        exclude("**/generated/**")
    }

    extensions.configure<org.jlleitschuh.gradle.ktlint.KtlintExtension>("ktlint") {
        version.set(ktlintToolVersion)
        android.set(true)
        ignoreFailures.set(false)
        enableExperimentalRules.set(false)
        baseline.set(rootProject.file("config/ktlint/baselines/${project.name}.xml"))
        // EditorConfig: repository-root `.editorconfig` (ktlint walks parents).
        // Compose / *.kts naming exceptions are config there, not baseline entries.
        filter {
            exclude("**/build/**")
            exclude("**/generated/**")
        }
        reporters {
            reporter(org.jlleitschuh.gradle.ktlint.reporter.ReporterType.PLAIN)
            reporter(org.jlleitschuh.gradle.ktlint.reporter.ReporterType.SARIF)
            reporter(org.jlleitschuh.gradle.ktlint.reporter.ReporterType.CHECKSTYLE)
        }
    }
}

tasks.register("kotlinQualityCheck") {
    group = "verification"
    description =
        "Detekt complexity ratchet + ktlint format gate (uses baselines; never regenerates them)"
}

tasks.register("generateKotlinQualityBaselines") {
    group = "verification"
    description =
        "Regenerate Detekt + ktlint baselines. Review baseline growth in PRs; do not run in CI."
}

gradle.projectsEvaluated {
    val qualityProjects = subprojects.filter { it.name in kotlinQualityModuleNames }
    tasks.named("kotlinQualityCheck").configure {
        dependsOn(
            qualityProjects.flatMap { proj ->
                // detektDebug: type resolution so ignoreAnnotated(Composable) is config, not baseline.
                val detektTask =
                    proj.tasks.findByName("detektDebug")?.let { proj.tasks.named("detektDebug") }
                        ?: proj.tasks.named("detekt")
                listOf(
                    detektTask,
                    proj.tasks.named("ktlintCheck"),
                )
            },
        )
    }
    tasks.named("generateKotlinQualityBaselines").configure {
        dependsOn(
            qualityProjects.flatMap { proj ->
                val detektBaselineTask =
                    proj.tasks.findByName("detektBaselineDebug")
                        ?.let { proj.tasks.named("detektBaselineDebug") }
                        ?: proj.tasks.named("detektBaseline")
                listOf(
                    detektBaselineTask,
                    proj.tasks.named("ktlintGenerateBaseline"),
                )
            },
        )
    }
}

// CLI classpaths for fixture proofs (scripts/test_kotlin_quality_ratchet.py).
val qualityDetektCli by configurations.creating
val qualityKtlintCli by configurations.creating {
    attributes {
        attribute(
            org.gradle.api.attributes.Bundling.BUNDLING_ATTRIBUTE,
            objects.named(org.gradle.api.attributes.Bundling.SHADOWED),
        )
    }
}

dependencies {
    qualityDetektCli(libs.detekt.cli)
    qualityKtlintCli(libs.ktlint.cli)
}

tasks.register("writeQualityCliClasspaths") {
    group = "verification"
    description = "Write Detekt/ktlint CLI classpaths for fixture proofs"
    val detektOut = layout.buildDirectory.file("quality-cli/detekt.classpath")
    val ktlintOut = layout.buildDirectory.file("quality-cli/ktlint.classpath")
    // The exported text contains absolute paths, including tool versions.
    inputs.files(qualityDetektCli, qualityKtlintCli)
        .withPathSensitivity(PathSensitivity.ABSOLUTE)
    outputs.files(detektOut, ktlintOut)
    doLast {
        val detektFile = detektOut.get().asFile
        val ktlintFile = ktlintOut.get().asFile
        detektFile.parentFile.mkdirs()
        detektFile.writeText(qualityDetektCli.asPath)
        ktlintFile.writeText(qualityKtlintCli.asPath)
    }
}

tasks.register("releaseE2eSmokeTest") {
    group = "verification"
    description = "Anti-flap Release E2E smoke tests (deterministic gate for releases)"
    dependsOn(":app:releaseE2eSmokeTest")
}

// ---------------------------------------------------------------------------
// Architecture fitness (PR #89) — keep this block separate from Detekt/ktlint
// ---------------------------------------------------------------------------
val architectureModuleGraphFile =
    layout.projectDirectory.file("architecture-fitness/build/module-graph.edges")

// Gradle scripts that can change the project dependency graph. Declared as
// inputs so exportArchitectureModuleGraph is never stale after a local edit.
val architectureGradleScripts = files(
    fileTree(layout.projectDirectory) {
        include(
            "settings.gradle",
            "settings.gradle.kts",
            "build.gradle",
            "build.gradle.kts",
            "*/build.gradle",
            "*/build.gradle.kts",
        )
        exclude(
            "**/build/**",
            "**/.gradle/**",
        )
    },
)

tasks.register("exportArchitectureModuleGraph") {
    group = "verification"
    description =
        "Export the real Gradle project dependency graph for architecture fitness checks"
    inputs.files(architectureGradleScripts).withPathSensitivity(PathSensitivity.RELATIVE)
    outputs.file(architectureModuleGraphFile)
    // Project dependencies can also change through properties and convention plugins.
    // Re-export the small graph. The test task caches against the resulting contents.
    outputs.upToDateWhen { false }
    doLast {
        val edges = linkedSetOf<String>()
        // :architecture-fitness is a JVM harness only — it may appear here with
        // zero project edges; it is excluded from Konsist discovery separately.
        rootProject.subprojects.forEach { project ->
            val from = project.path
            project.configurations
                .filter { config ->
                    val name = config.name
                    !name.contains("test", ignoreCase = true) &&
                        listOf("Implementation", "Api", "CompileOnly", "RuntimeOnly").any {
                            name.endsWith(it, ignoreCase = true)
                        }
                }
                .forEach { config ->
                    config.dependencies.withType(
                        org.gradle.api.artifacts.ProjectDependency::class.java,
                    ).forEach { dep ->
                        @Suppress("DEPRECATION")
                        val to = dep.dependencyProject.path
                        edges += "$from -> $to"
                    }
                }
        }
        val out = architectureModuleGraphFile.asFile
        out.parentFile.mkdirs()
        out.writeText(
            buildString {
                appendLine("# Generated by exportArchitectureModuleGraph — do not edit")
                edges.sorted().forEach { appendLine(it) }
            },
        )
    }
}

tasks.register("checkArchitectureFitness") {
    group = "verification"
    description =
        "Architecture dependency fitness (Konsist package rules + Gradle module graph)"
    dependsOn("exportArchitectureModuleGraph", ":architecture-fitness:test")
}
