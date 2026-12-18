plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.kotlin.android) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
}

tasks.register("releaseE2eSmokeTest") {
    group = "verification"
    description = "Anti-flap Release E2E smoke tests (deterministic gate for releases)"
    dependsOn(":app:releaseE2eSmokeTest")
}
