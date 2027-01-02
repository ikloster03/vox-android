plugins {
    alias(libs.plugins.kotlin.jvm)
    id("org.jetbrains.kotlinx.kover") version "0.9.1"
}

java {
    sourceCompatibility = JavaVersion.VERSION_17
    targetCompatibility = JavaVersion.VERSION_17
}

tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompile>().configureEach {
    compilerOptions.jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17)
}

dependencies {
    testImplementation(libs.junit)
}

kover {
    reports {
        filters {
            excludes {
                classes("*_Factory", "*_MembersInjector", "*_HiltModules*", "Hilt_*", "Dagger*")
            }
        }
        total {
            xml { xmlFile.set(layout.buildDirectory.file("reports/kover/domain.xml")) }
            html { htmlDir.set(layout.buildDirectory.dir("reports/kover/html")) }
        }
    }
}
