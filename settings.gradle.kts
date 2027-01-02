pluginManagement {
    repositories {
        google()
        // Google-hosted Maven Central mirror — avoids 429 from repo.maven.apache.org in CI/dev VMs
        maven {
            url = uri("https://maven-central.storage-download.googleapis.com/maven2/")
            content {
                includeGroupByRegex(".*")
            }
        }
        gradlePluginPortal()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        maven {
            url = uri("https://maven-central.storage-download.googleapis.com/maven2/")
        }
        mavenCentral()
    }
}

rootProject.name = "vox-android"

include(":app")
include(":macrobenchmark")
include(":core-debug")
include(":core-data")
include(":core-llm")
include(":core-agent")
include(":core-domain")
include(":core-audio-stt")
include(":feature-voice-assistant")
include(":feature-a11y")
include(":feature-notes")

// Architecture fitness (PR #89) — JVM Konsist + module-graph checks; keep apart from PR #90
include(":architecture-fitness")
