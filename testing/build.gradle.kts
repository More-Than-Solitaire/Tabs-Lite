import org.jetbrains.kotlin.gradle.dsl.JvmTarget

// Fakes of the backends and platform services, for tests in :shared and in :app, and the iOS app's -fakes (SampleApp, in
// appleMain). They stand in for the platform interfaces :shared defines, so they're multiplatform too.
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
            jvmTarget.set(JvmTarget.JVM_25)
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
        appleMain.dependencies {
            implementation(libs.androidx.sqlite.bundled) // SampleApp's database in memory
        }
    }
}
