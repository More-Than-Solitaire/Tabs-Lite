plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.kotlin.multiplatform.library) apply false
    alias(libs.plugins.kotlinMultiplatform) apply false
    alias(libs.plugins.skie) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.kotlinSerialization) apply false
    alias(libs.plugins.compose.compiler) apply false

    alias(libs.plugins.spotless)

    // Add the dependency for the Google services Gradle plugin
    alias(libs.plugins.google.services) apply false
}

spotless {
    kotlin {
        target("**/*.kt")
    }
}
