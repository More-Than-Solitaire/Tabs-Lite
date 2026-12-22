import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Fakes of the backends and platform services (ultimate-guitar.com and Firestore, the account
// server, Play, the microphone), for tests in :shared and in :app. They stand in for
// the platform interfaces :shared defines, so they're multiplatform too.
plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.android.kotlin.multiplatform.library)
}

kotlin {
    android {
        namespace = "com.gbros.tabslite.testing"
        compileSdk = libs.versions.compileSdk.get().toInt()
        minSdk = libs.versions.minSdk.get().toInt()

        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_21)
        }
    }

    iosArm64()
    iosSimulatorArm64()
    tvosArm64()
    tvosSimulatorArm64()

    compilerOptions {
        optIn.add("kotlin.concurrent.atomics.ExperimentalAtomicApi")
        freeCompilerArgs.add("-Xexpect-actual-classes")
    }

    sourceSets {
        commonMain.dependencies {
            api(project(":shared"))
            implementation(libs.ktor.client.core)
        }
    }
}
