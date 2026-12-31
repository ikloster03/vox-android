plugins {
    // Architecture fitness — keep this block separate from Detekt/ktlint (PR #90).
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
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
    implementation(libs.kotlinx.serialization.json)
    testImplementation(libs.junit)
}

// Use the same module inventory for Gradle inputs and the Konsist scan.
val architectureScannedModules = rootProject.subprojects
    .filter { it.path != ":architecture-fitness" }
    .map { it.projectDir.relativeTo(rootProject.projectDir).invariantSeparatorsPath }
    .sorted()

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
    systemProperty("vox.modules", architectureScannedModules.joinToString(","))
    inputs.dir(rootProject.file("docs/architecture/fixtures/fitness"))
        .withPathSensitivity(PathSensitivity.RELATIVE)
    testLogging.exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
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
