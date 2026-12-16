import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.detekt)
    alias(libs.plugins.hilt)
    alias(libs.plugins.ksp)
}

// Local developer configuration (design D3). local.properties is git-ignored, so the
// OpenAI key never reaches source control. NOTE: anything compiled into BuildConfig can be
// extracted from the APK. This is fine for a local learning project, NOT for production.
val localProperties =
    Properties().apply {
        val file = rootProject.file("local.properties")
        if (file.exists()) file.inputStream().use { load(it) }
    }

/** Reads a key from local.properties, falling back to [default] when it is missing or blank. */
fun localProperty(
    key: String,
    default: String,
): String = localProperties.getProperty(key)?.trim()?.takeIf { it.isNotEmpty() } ?: default

/** Wraps a value as a Java string literal for buildConfigField (escapes \ and "). */
fun String.asJavaString(): String = "\"" + replace("\\", "\\\\").replace("\"", "\\\"") + "\""

// Default model when OPENAI_MODEL is not set: a low-cost model with tool calling,
// structured outputs and streaming. Override it in local.properties.
val defaultOpenAiModel = "gpt-5-mini"

android {
    namespace = "com.example.pocketagent"
    compileSdk {
        // Compose BOM 2026.12 needs the 37.1 minor SDK to compile; targetSdk stays 37.
        version =
            release(37) {
                minorApiLevel = 1
            }
    }

    defaultConfig {
        applicationId = "com.example.pocketagent"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // Read only by core/config/AppConfig (a Konsist rule enforces this).
        buildConfigField("String", "OPENAI_API_KEY", localProperty("OPENAI_API_KEY", "").asJavaString())
        buildConfigField("String", "OPENAI_MODEL", localProperty("OPENAI_MODEL", defaultOpenAiModel).asJavaString())
    }

    buildTypes {
        release {
            optimization {
                enable = true
                packageScope = setOf("androidx.**", "kotlin.**", "kotlinx.**")
            }
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_11
        targetCompatibility = JavaVersion.VERSION_11
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    testOptions {
        // Robolectric needs the merged Android resources and manifest (design D11).
        unitTests.isIncludeAndroidResources = true
    }
    lint {
        abortOnError = true
        warningsAsErrors = false
        checkReleaseBuilds = false
        htmlReport = true
        xmlReport = true
    }
}

dependencies {
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.graphics)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.lifecycle.viewmodel.compose)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)
    // Networking: Retrofit + OkHttp (the OkHttp BOM keeps okhttp, logging and mockwebserver aligned).
    implementation(libs.retrofit)
    implementation(libs.retrofit.converter.kotlinx.serialization)
    implementation(platform(libs.okhttp.bom))
    implementation(libs.okhttp)
    implementation(libs.okhttp.logging.interceptor)
    // Server-sent events (Phase 3 streaming): EventSource on top of the same OkHttp client.
    implementation(libs.okhttp.sse)
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.konsist)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.mockk)
    testImplementation(platform(libs.okhttp.bom))
    testImplementation(libs.okhttp.mockwebserver)
    testImplementation(libs.androidx.junit)
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.androidx.compose.ui.test.manifest)
    // Compose ui-test pulls in espresso-core 3.5.0, which crashes on SDK 37
    // (removed InputManager.getInstance()). 3.7.0 fixes it (design: Phase 0 Results).
    testImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(libs.androidx.junit)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
    debugImplementation(libs.androidx.compose.ui.tooling)
}

ktlint {
    // The plugin's bundled ktlint is older; pin the engine version (design: Phase 0 Results).
    version.set(libs.versions.ktlint.get())
}

detekt {
    // Start from detekt's defaults and apply only the overrides in detekt.yml (design D5).
    buildUponDefaultConfig = true
    config.setFrom(rootProject.file("config/detekt/detekt.yml"))
}

// verifyAll stage order (design D1): each stage mustRunAfter the previous one.
// mustRunAfter only orders tasks that are already in the graph, so running a
// single stage on its own (for example `./gradlew :app:lintDebug`) stays fast.
// configureEach is lazy, and AGP registers these variant tasks late, so a
// name-based configureEach is used instead of tasks.named(...).
//
// Ordering only the stage tasks themselves is not enough: with the configuration
// cache on, Gradle runs tasks of one project in parallel, so the compile tasks
// under assembleDebug could start while detekt is still running. So:
// - preBuild (which every AGP compile task depends on) waits for detekt, and
// - every lint* task (lintAnalyzeDebug, lintReportDebug, ...) waits for the tests.
tasks.configureEach {
    when {
        name == "ktlintCheck" -> mustRunAfter(":verifyAllStart")
        name == "detekt" -> mustRunAfter("ktlintCheck")
        name == "preBuild" || name == "assembleDebug" -> mustRunAfter("detekt")
        name == "testDebugUnitTest" -> mustRunAfter("assembleDebug")
        name.startsWith("lint") -> mustRunAfter("testDebugUnitTest")
    }
}
