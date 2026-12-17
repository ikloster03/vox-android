plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

fun resolveVoxVersionName(): String {
    val fromProp = providers.gradleProperty("voxVersionName").orNull
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
    val fromEnv = providers.environmentVariable("VOX_VERSION_NAME").orNull
        ?.trim()
        ?.takeIf { it.isNotEmpty() }
    return (fromProp ?: fromEnv ?: "0.1.0").removePrefix("v").removePrefix("V")
}

fun versionCodeFromSemVer(versionName: String): Int {
    val match = Regex("""^(\d+)\.(\d+)\.(\d+)""").find(versionName.trim())
        ?: return 1
    val (major, minor, patch) = match.destructured
    val code = major.toInt() * 10_000 + minor.toInt() * 100 + patch.toInt()
    return code.coerceAtLeast(1)
}

fun resolveVoxVersionCode(versionName: String): Int {
    val fromProp = providers.gradleProperty("voxVersionCode").orNull
        ?.trim()
        ?.toIntOrNull()
    val fromEnv = providers.environmentVariable("VOX_VERSION_CODE").orNull
        ?.trim()
        ?.toIntOrNull()
    return (fromProp ?: fromEnv ?: versionCodeFromSemVer(versionName)).coerceAtLeast(1)
}

val voxVersionName = resolveVoxVersionName()
val voxVersionCode = resolveVoxVersionCode(voxVersionName)

android {
    namespace = "ru.vox.assistant"
    compileSdk = 35

    defaultConfig {
        applicationId = "ru.vox.assistant"
        minSdk = 31
        targetSdk = 35
        versionCode = voxVersionCode
        versionName = voxVersionName
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        ndk {
            abiFilters += listOf("arm64-v8a")
        }
        buildConfigField("String", "VOX_VERSION_NAME", "\"$voxVersionName\"")
        buildConfigField("int", "VOX_VERSION_CODE", "$voxVersionCode")
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    testOptions {
        unitTests.isReturnDefaultValues = true
    }
}

dependencies {
    implementation(project(":core-debug"))
    implementation(project(":core-llm"))
    implementation(project(":core-agent"))
    implementation(project(":core-audio-stt"))
    implementation(project(":feature-voice-assistant"))
    implementation(project(":feature-a11y"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.security.crypto)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.okhttp)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.kotlinx.coroutines.test)
}
