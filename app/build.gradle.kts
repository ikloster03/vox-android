plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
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

fun resolveSigningValue(gradleProp: String, envVar: String): String? {
    val fromProp = providers.gradleProperty(gradleProp).orNull?.trim()?.takeIf { it.isNotEmpty() }
    val fromEnv = providers.environmentVariable(envVar).orNull?.trim()?.takeIf { it.isNotEmpty() }
    return fromProp ?: fromEnv
}

val voxVersionName = resolveVoxVersionName()
val voxVersionCode = resolveVoxVersionCode(voxVersionName)

val voxKeystorePath = resolveSigningValue("voxKeystorePath", "VOX_KEYSTORE_PATH")
val voxKeystorePassword = resolveSigningValue("voxKeystorePassword", "VOX_KEYSTORE_PASSWORD")
val voxKeyAlias = resolveSigningValue("voxKeyAlias", "VOX_KEY_ALIAS")
val voxKeyPassword = resolveSigningValue("voxKeyPassword", "VOX_KEY_PASSWORD")
val voxReleaseSigningReady =
    !voxKeystorePath.isNullOrBlank() &&
        !voxKeystorePassword.isNullOrBlank() &&
        !voxKeyAlias.isNullOrBlank() &&
        !voxKeyPassword.isNullOrBlank() &&
        file(voxKeystorePath!!).isFile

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

    signingConfigs {
        if (voxReleaseSigningReady) {
            create("release") {
                storeFile = file(voxKeystorePath!!)
                storePassword = voxKeystorePassword
                keyAlias = voxKeyAlias
                keyPassword = voxKeyPassword
            }
        }
    }

    buildTypes {
        release {
            // Keep minify off so kotlinx.serialization / Compose are not stripped by R8.
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            // Persistent release keystore when secrets/props are present; otherwise debug
            // signing so local/PR assembleRelease never fails or yields an unsigned APK.
            signingConfig = if (voxReleaseSigningReady) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
        create("benchmark") {
            initWith(getByName("release"))
            matchingFallbacks += "release"
            isDebuggable = false
            signingConfig = signingConfigs.getByName("debug")
        }
        debug {
            // Optional: -PvoxSignDebugWithRelease=true to exercise the release keystore on debug.
            val signDebugWithRelease =
                providers.gradleProperty("voxSignDebugWithRelease").orNull?.toBoolean() == true
            if (voxReleaseSigningReady && signDebugWithRelease) {
                signingConfig = signingConfigs.getByName("release")
            }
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
        unitTests.isIncludeAndroidResources = true
        unitTests.all {
            it.systemProperty(
                "robolectric.dependency.repo.url",
                "https://maven-central.storage-download.googleapis.com/maven2",
            )
            it.systemProperty("robolectric.dependency.repo.id", "google-maven-central")
        }
    }
}

// Measure the launcher on x86_64 without packaging arm64-only speech binaries.
// Neither debug nor release changes ABI, signing, or packaging.
androidComponents.onVariants(androidComponents.selector().withBuildType("benchmark")) {
    it.packaging.jniLibs.excludes.add("**/*.so")
}

// Anti-flap Release E2E smoke suite (deterministic; gate for release.yml).
afterEvaluate {
    val debugUnitTest = tasks.named<Test>("testDebugUnitTest").get()
    tasks.register<Test>("releaseE2eSmokeTest") {
        group = "verification"
        description =
            "Anti-flap Release E2E smoke tests only (ru.vox.assistant.releasee2e.*)"
        testClassesDirs = debugUnitTest.testClassesDirs
        classpath = debugUnitTest.classpath
        workingDir = debugUnitTest.workingDir
        jvmArgs = debugUnitTest.jvmArgs
        systemProperties.putAll(debugUnitTest.systemProperties)
        filter.includeTestsMatching("ru.vox.assistant.releasee2e.*")
        maxParallelForks = 1
        outputs.upToDateWhen { false }
        dependsOn(
            tasks.matching {
                it.name.startsWith("compileDebugUnitTest") ||
                    it.name.startsWith("processDebugUnitTest")
            },
        )
    }
}

// Emulator fixtures use fake device actions and never load the ARM speech libraries.
if (providers.gradleProperty("voxDeviceTest").orNull == "true") {
    androidComponents.onVariants(androidComponents.selector().withBuildType("debug")) { variant ->
        variant.packaging.jniLibs.excludes.add("**/*.so")
    }
}

dependencies {
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:core:1.6.1")
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    testImplementation(libs.hilt.testing)
    kspTest(libs.hilt.compiler)
    implementation(project(":core-domain"))
    implementation(project(":core-debug"))
    implementation(project(":core-data"))
    implementation(project(":core-llm"))
    implementation(project(":core-agent"))
    implementation(project(":core-audio-stt"))
    implementation(project(":feature-voice-assistant"))
    implementation(project(":feature-a11y"))
    implementation(project(":feature-notes"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation("androidx.lifecycle:lifecycle-runtime-compose:${libs.versions.lifecycle.get()}")
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.activity.compose)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.security.crypto)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.okhttp)
    implementation(libs.mediapipe.tasks.genai)

    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    testImplementation(libs.junit)
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.junit)
}
