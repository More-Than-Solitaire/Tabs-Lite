import org.gradle.api.artifacts.component.ModuleComponentIdentifier

plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.kotlin.multiplatform.library) apply false
    alias(libs.plugins.kotlinMultiplatform) apply false
    alias(libs.plugins.skie) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.kotlinSerialization) apply false
    alias(libs.plugins.compose.compiler) apply false

    alias(libs.plugins.spotless)
}

spotless {
    kotlin {
        target("**/*.kt")
    }
}

// Downloads the libraries only tests use (and lint, which checks the tests too), without building or running
// them. CI's build job runs it on master, so the Gradle cache it saves for the other jobs has them (ci.yml).
subprojects {
    tasks.register("downloadTestDependencies") {
        description = "Downloads the libraries the JVM tests and lint use"
        val testClasspath =
            Regex("((full|foss|amazon)Debug(UnitTest|AndroidTest)|androidHostTest)(Compile|Runtime)Classpath")
        val libraries = files(
            configurations.matching { it.name.matches(testClasspath) }.map { classpath ->
                // only libraries: this project's own modules would have to be built
                classpath.incoming.artifactView { componentFilter { it is ModuleComponentIdentifier } }.files
            }
        )
        doLast { logger.lifecycle("${libraries.files.size} files") }
    }
}
