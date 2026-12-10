import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// The code the Android app and the iOS app share: data models, the data layer and ViewModels.
// :app is the Android shell around it (Compose UI, activities, Android implementations of the
// platform interfaces, resources).
plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.kotlinSerialization)
}

kotlin {
    android {
        namespace = "com.gbros.tabslite.shared"
        compileSdk = 37
        minSdk = 24

        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_21)
        }

        // JVM unit tests (commonTest and androidHostTest), run by testDebugUnitTest below
        withHostTest {
            isReturnDefaultValues = true
        }

        optimization {
            // Applied to the app's R8 run when it shrinks the release build
            consumerKeepRules.apply {
                publish = true
                file("consumer-rules.pro")
            }
        }
    }

    compilerOptions {
        // expect/actual classes (AppLog, the TAG helper) are still marked beta
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }

    sourceSets {
        commonMain.dependencies {
            api(libs.org.jetbrains.kotlinx.coroutines.core)
            api(libs.org.jetbrains.kotlinx.serialization.json)
            api(libs.org.jetbrains.kotlinx.datetime)
            api(libs.room.runtime)
            implementation(libs.ktor.client.core)
            implementation(libs.org.kotlincrypto.hash.md)
            implementation(libs.org.kotlincrypto.hash.sha2)
        }
        commonTest.dependencies {
            implementation(libs.kotlin.test)
            implementation(libs.org.jetbrains.kotlinx.coroutines.test)
        }
        getByName("androidHostTest").dependencies {
            implementation(libs.junit)
        }
    }
}

// PR CI runs `testDebugUnitTest` across the build; the multiplatform Android library has a single
// variant whose test task is named differently, so this runs it too. Lint checks this module as part
// of :app's lintDebug (checkDependencies there).
tasks.register("testDebugUnitTest") {
    group = "verification"
    description = "Runs the shared module's JVM tests (the same as testAndroidHostTest)"
    dependsOn("testAndroidHostTest")
}