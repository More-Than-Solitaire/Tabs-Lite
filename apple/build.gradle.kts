import org.jetbrains.kotlin.gradle.plugin.mpp.NativeBuildType

// The Shared framework the iOS and Apple TV apps use: :shared, and in debug builds the sample app of :testing too, which the iOS app's
// -fakes, previews and tests run on. It's a module of its own because :testing depends on :shared, which can't export it. Only builds on macOS.
plugins {
    alias(libs.plugins.kotlinMultiplatform)
    alias(libs.plugins.skie)
}

// Xcode's build configuration; not set when Gradle is run by itself, which only builds the debug framework
val isRelease = providers.environmentVariable("CONFIGURATION").getOrElse("Debug").contains("release", ignoreCase = true)

kotlin {
    listOf(iosArm64(), iosSimulatorArm64(), tvosArm64(), tvosSimulatorArm64()).forEach { target ->
        // Only the build type that suits what's compiled in, so no release framework can have the test code
        target.binaries.framework(listOf(if (isRelease) NativeBuildType.RELEASE else NativeBuildType.DEBUG)) {
            baseName = "Shared"
            isStatic = true
            // exported, so its classes keep their own names in Swift
            export(project(":shared"))
            // so the StateFlow and coroutine types the ViewModels expose are visible to Swift
            export(libs.org.jetbrains.kotlinx.coroutines.core)
        }
    }

    sourceSets {
        appleMain {
            if (!isRelease) kotlin.srcDir("src/sampleMain/kotlin")
            dependencies {
                api(project(":shared"))
                api(libs.org.jetbrains.kotlinx.coroutines.core)
                if (!isRelease) implementation(project(":testing"))
            }
        }
    }
}
