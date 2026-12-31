plugins {
    // Architecture fitness — keep this block separate from Detekt/ktlint (PR #90).
    alias(libs.plugins.kotlin.jvm)
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
}

dependencies {
    // Architecture fitness — Konsist (PR #89); do not mix with quality ratchet deps.
    implementation(libs.konsist)
    testImplementation(libs.junit)
}

// Production modules scanned by Konsist. Must stay in sync with
// ArchitectureModules.EXISTING_MODULE_DIRS (intentionally excludes this harness).
val architectureScannedModules = listOf(
    "app",
    "core-debug",
    "core-data",
    "core-llm",
    "core-agent",
    "core-audio-stt",
    "feature-voice-assistant",
    "feature-a11y",
)

val architectureBaselineFile =
    rootProject.layout.projectDirectory.file(
        "architecture-fitness/baselines/data-imports-presentation.json",
    )
val architectureModuleGraphFile =
    rootProject.layout.projectDirectory.file(
        "architecture-fitness/build/module-graph.edges",
    )

tasks.test {
    useJUnit()
    // Konsist resolves scopeFromDirectory against CWD — keep it at the repo root.
    workingDir = rootProject.projectDir
    systemProperty("vox.repo.root", rootProject.projectDir.absolutePath)
    // Module graph is exported by the root project before these tests run.
    dependsOn(":exportArchitectureModuleGraph")

    // Invalidate the fitness gate when scanned sources, baseline, or graph change.
    // Without these inputs a local UP-TO-DATE test can skip a new forbidden import.
    inputs.file(architectureBaselineFile).withPathSensitivity(PathSensitivity.RELATIVE)
    inputs.file(architectureModuleGraphFile).withPathSensitivity(PathSensitivity.RELATIVE)
    architectureScannedModules.forEach { module ->
        val javaMain = rootProject.file("$module/src/main/java")
        val kotlinMain = rootProject.file("$module/src/main/kotlin")
        if (javaMain.isDirectory) {
            inputs.dir(javaMain).withPathSensitivity(PathSensitivity.RELATIVE)
        }
        if (kotlinMain.isDirectory) {
            inputs.dir(kotlinMain).withPathSensitivity(PathSensitivity.RELATIVE)
        }
    }
}

tasks.register("architectureFitnessTest") {
    group = "verification"
    description = "Run architecture dependency fitness checks (Konsist + module graph)"
    dependsOn(tasks.named("test"))
}
