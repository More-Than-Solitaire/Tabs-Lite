import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.XCFramework

// The code the Android app and the iOS app share: data models, the data layer and ViewModels.
// :app is the Android shell around it (Compose UI, activities, Android implementations of the
// platform interfaces, resources). The iOS app (ios/) uses it as the Shared XCFramework, built on
// macOS (iOS targets can't be compiled on other hosts; Gradle skips them there).
plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.ksp)
    alias(libs.plugins.skie)
}

ksp {
    // Room writes each database version's schema here (committed), to review schema changes and
    // to write migration tests against
    arg("room.schemaLocation", "$projectDir/schemas")
}

kotlin {
    android {
        namespace = "com.gbros.tabslite.shared"
        compileSdk = 37
        minSdk = 24

        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_21)
        }

        // JVM unit tests (commonTest and androidHostTest), run by testFullDebugUnitTest and testFossDebugUnitTest below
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

    // Apple Silicon devices and simulators. There's no iosX64 (Intel simulators): androidx.lifecycle
    // 2.11, which the ViewModels use, no longer publishes it.
    val xcFramework = XCFramework("Shared")
    listOf(iosArm64(), iosSimulatorArm64()).forEach { target ->
        target.binaries.framework {
            baseName = "Shared"
            isStatic = true
            // so the StateFlow and coroutine types the ViewModels expose are visible to Swift
            export(libs.org.jetbrains.kotlinx.coroutines.core)
            xcFramework.add(this)
        }
    }

    compilerOptions {
        // expect/actual classes (AppLog, the TAG helper) are still marked beta
        freeCompilerArgs.add("-Xexpect-actual-classes")
        // kotlin.concurrent.atomics (the shared replacement for java.util.concurrent) is still experimental
        optIn.add("kotlin.concurrent.atomics.ExperimentalAtomicApi")
    }

    sourceSets {
        commonMain.dependencies {
            api(libs.org.jetbrains.kotlinx.coroutines.core)
            api(libs.org.jetbrains.kotlinx.serialization.json)
            api(libs.org.jetbrains.kotlinx.datetime)
            api(libs.room.runtime)
            api(libs.androidx.lifecycle.viewmodel)
            api(libs.androidx.lifecycle.viewmodel.savedstate)
            implementation(libs.ktor.client.core)
            implementation(libs.org.kotlincrypto.hash.md)
            implementation(libs.org.kotlincrypto.hash.sha2)
        }
        commonTest.dependencies {
            implementation(project(":testing"))
            implementation(libs.kotlin.test)
            implementation(libs.org.jetbrains.kotlinx.coroutines.test)
            implementation(libs.ktor.client.mock)
        }
        androidMain.dependencies {
            implementation(libs.ktor.client.okhttp)
        }
        iosMain.dependencies {
            implementation(libs.ktor.client.darwin)
            implementation(libs.androidx.sqlite.bundled)
        }
        getByName("androidHostTest").dependencies {
            implementation(libs.junit)
        }
    }
}

dependencies {
    // Room generates the database for each target
    add("kspAndroid", libs.room.compiler)
    add("kspIosArm64", libs.room.compiler)
    add("kspIosSimulatorArm64", libs.room.compiler)
}

// PR CI runs `testFullDebugUnitTest testFossDebugUnitTest` across the build (the app's two
// editions); the multiplatform Android library has a single variant whose test task is named
// differently, so these run it too (once, however many are asked for). Lint checks this module as
// part of :app's lintFullDebug and lintFossDebug (checkDependencies there).
listOf("testFullDebugUnitTest", "testFossDebugUnitTest").forEach { name ->
    tasks.register(name) {
        group = "verification"
        description = "Runs the shared module's JVM tests (the same as testAndroidHostTest)"
        dependsOn("testAndroidHostTest")
    }
}
