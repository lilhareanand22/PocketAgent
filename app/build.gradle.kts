plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ktlint)
    alias(libs.plugins.detekt)
}

android {
    namespace = "com.example.pocketagent"
    compileSdk {
        version = release(37)
    }

    defaultConfig {
        applicationId = "com.example.pocketagent"
        minSdk = 24
        targetSdk = 37
        versionCode = 1
        versionName = "1.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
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
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.konsist)
    testImplementation(libs.kotlinx.coroutines.test)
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
