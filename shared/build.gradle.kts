import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.plugin.mpp.apple.XCFramework

// The code the Android app and the iOS app share: data models, the data layer and ViewModels. The iOS app (ios/) uses it as the
// Shared XCFramework, built on macOS (iOS targets can't be compiled on other hosts; Gradle skips them there).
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
        compileSdk = libs.versions.compileSdk.get().toInt()
        minSdk = libs.versions.minSdk.get().toInt()

        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_25)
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

    // Apple Silicon devices and simulators, of the iOS app and the Apple TV app. There's no iosX64 (Intel simulators): androidx.lifecycle
    // 2.11, which the ViewModels use, no longer publishes it.
    val xcFramework = XCFramework("Shared")
    listOf(iosArm64(), iosSimulatorArm64(), tvosArm64(), tvosSimulatorArm64()).forEach { target ->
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
        // iosMain and tvosMain
        appleMain.dependencies {
            implementation(libs.ktor.client.darwin)
            implementation(libs.androidx.sqlite.bundled)
        }
        iosMain.dependencies {
            implementation(libs.tiny.webrtc) // casting to TV browsers; it has no tvOS targets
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
    add("kspTvosArm64", libs.room.compiler)
    add("kspTvosSimulatorArm64", libs.room.compiler)
}

// So `./gradlew testFullDebugUnitTest` (or testFossDebugUnitTest) runs this module's tests with the app's: the multiplatform
// Android library has a single variant, whose test task has another name.
listOf("testFullDebugUnitTest", "testFossDebugUnitTest").forEach { name ->
    tasks.register(name) {
        group = "verification"
        description = "Runs the shared module's JVM tests (the same as testAndroidHostTest)"
        dependsOn("testAndroidHostTest")
    }
}

// Replays Smart Scroll's recordings through the current code, to compare changes before releasing them:
// ./gradlew :shared:replayChordFollowing --args="<folder of .tlcf files> [--save results.json] [--compare results.json]"
tasks.register<JavaExec>("replayChordFollowing") {
    group = "verification"
    description = "Replays chord following recordings (.tlcf) and scores how well they're followed"
    // it lives with the JVM tests, so it isn't in the apps
    dependsOn("compileAndroidHostTest")
    classpath({ tasks.named<Test>("testAndroidHostTest").get().classpath })
    mainClass = "com.gbros.tabslite.audio.ReplayChordFollowingKt"
    workingDir = rootDir
}
