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

tasks.test {
    useJUnit()
    // Konsist resolves scopeFromDirectory against CWD — keep it at the repo root.
    workingDir = rootProject.projectDir
    systemProperty("vox.repo.root", rootProject.projectDir.absolutePath)
    // Module graph is exported by the root project before these tests run.
    dependsOn(":exportArchitectureModuleGraph")
}

tasks.register("architectureFitnessTest") {
    group = "verification"
    description = "Run architecture dependency fitness checks (Konsist + module graph)"
    dependsOn(tasks.named("test"))
}
