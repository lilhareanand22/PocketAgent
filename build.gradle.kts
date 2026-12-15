// Top-level build file where you can add configuration options common to all sub-projects/modules.
plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.ktlint) apply false
    alias(libs.plugins.detekt) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.ksp) apply false
}

// Verification pipeline.
// `verifyAll` only declares WHICH stages run (dependsOn). Their ORDER is set with
// mustRunAfter in app/build.gradle.kts (design D1).

// Prints the banner. A separate task, because a doFirst on verifyAll would run
// after all of its dependencies (design D3).
val verifyAllStart by tasks.registering {
    group = "Verification"
    description = "Prints the start banner for verifyAll."
    doLast {
        println("Starting verifyAll: ktlint -> detekt -> assemble -> unit tests -> Android Lint")
    }
}

tasks.register("verifyAll") {
    group = "Verification"
    description = "Runs every verification stage in order: ktlintCheck, detekt, assembleDebug, testDebugUnitTest, lintDebug."
    dependsOn(
        verifyAllStart,
        ":app:ktlintCheck",
        ":app:detekt",
        ":app:assembleDebug",
        ":app:testDebugUnitTest",
        ":app:lintDebug",
    )
    doLast {
        println("verifyAll: all verification checks passed.")
    }
}
