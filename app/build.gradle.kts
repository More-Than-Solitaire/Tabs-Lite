import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.ksp)
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlinParcelize)
    alias(libs.plugins.daggerHilt)
    alias(libs.plugins.navigationSafeargs)
    alias(libs.plugins.compose.compiler)
    alias(libs.plugins.google.services)

    alias(libs.plugins.sentry)
}

ksp {
    // Room writes each database version's schema here (committed), to review schema changes and
    // to write migration tests against
    arg("room.schemaLocation", "$projectDir/schemas")
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_21)
    }
}

// Release signing comes from the environment (set by .github/workflows/release.yml, or by hand
// locally). Without it, release builds fall back to the debug key so PR/local builds need no secrets.
val releaseKeystorePath: String? = providers.environmentVariable("TABSLITE_KEYSTORE_FILE").orNull
// Sentry uploads (mapping files, source context) only run when credentials are available:
// SENTRY_AUTH_TOKEN in CI, or a developer-local (gitignored) sentry.properties.
val sentryUploadEnabled: Boolean =
    providers.environmentVariable("SENTRY_AUTH_TOKEN").isPresent ||
        file("sentry.properties").exists() ||
        rootProject.file("sentry.properties").exists()

android {
    signingConfigs {
        create("release") {
            if (releaseKeystorePath != null) {
                storeFile = file(releaseKeystorePath)
                storePassword = providers.environmentVariable("TABSLITE_KEYSTORE_PASSWORD").orNull
                keyAlias = providers.environmentVariable("TABSLITE_KEY_ALIAS").orNull
                keyPassword = providers.environmentVariable("TABSLITE_KEY_PASSWORD").orNull
            }
        }
    }
    compileSdk {
        version = release(37) {
            minorApiLevel = 2
        }
    }

    buildFeatures {
        compose = true
    }

    defaultConfig {
        applicationId = "com.gbros.tabslite"
        minSdk = 24
        targetSdk = 37
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        versionCode = 4200
        versionName = "4.2.0"
    }
    buildTypes {
        debug {
            // keep debug data separate in Sentry so it doesn't skew usage statistics
            manifestPlaceholders["sentryEnvironment"] = "debug"
        }
        release {
            manifestPlaceholders["sentryEnvironment"] = "production"
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = signingConfigs.getByName(if (releaseKeystorePath != null) "release" else "debug")
            ndk.debugSymbolLevel = "FULL"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    lint {
        // Existing issues are recorded in the baseline; CI (lintDebug) fails only on new ones.
        // Regenerate with `./gradlew updateLintBaseline` after fixing baselined issues.
        baseline = file("lint-baseline.xml")
        abortOnError = true
        // Translations arrive asynchronously from Crowdin, so new English strings would always fail this.
        disable += "MissingTranslation"
    }

    dependenciesInfo {
        includeInApk = false // don"t include Google signed dependency tree in APK to allow the app to be compatible with FDroid
        includeInBundle = true
    }
    namespace = "com.gbros.tabslite"

    testOptions {
        unitTests.isReturnDefaultValues = true // android.util.Log calls in shared code return defaults in JVM tests
        unitTests.isIncludeAndroidResources = true // Robolectric scenario tests load the app's resources
    }
}

dependencies {
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.runtime.livedata)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.constraintlayout)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.fragment.ktx)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.androidx.legacy.support.v4)
    implementation(libs.androidx.lifecycle.extensions)
    implementation(libs.androidx.lifecycle.livedata.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.navigation.fragment.ktx)
    implementation(libs.androidx.navigation.ui.ktx)
    implementation(libs.androidx.recyclerview)
    implementation(libs.androidx.viewpager2)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.compose.extended.gestures)
    implementation(libs.google.android.material)
    implementation(libs.google.code.gson)
    implementation(libs.google.dagger.hilt.android)
    implementation(libs.room.ktx)
    implementation(libs.androidx.compose.ui.text)
    ksp(libs.room.compiler)
    ksp(libs.google.dagger.hilt.android.compiler)
    implementation(libs.org.jetbrains.kotlin.stdlib.jdk8)
    implementation(libs.org.jetbrains.kotlinx.coroutines.android)
    implementation(libs.org.jetbrains.kotlinx.coroutines.core)
    implementation(libs.org.jetbrains.kotlinx.serialization.json)
    implementation(libs.compose.reorderable)
    implementation(platform(libs.firebase.bom))
    implementation(libs.firebase.firestore)
    implementation(libs.firebase.auth)
    implementation(libs.firebase.functions)
    implementation(libs.androidx.credentials)
    implementation(libs.androidx.credentials.play.services.auth)
    implementation(libs.google.identity.googleid)
    implementation(libs.android.billing.ktx)
    implementation(libs.chrynan.chords.compose)

    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.room.testing)
    testImplementation(libs.androidx.arch.core.testing)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.org.jetbrains.kotlinx.coroutines.test)

    // Debug dependencies
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}


sentry {
    org.set("more-than-solitaire")
    projectName.set("android")

    // this will upload your source code to Sentry to show it as part of the stack traces
    // disable if you don't want to expose your sources
    // Skip uploads on PR builds / machines without Sentry credentials (see sentryUploadEnabled).
    // includeSourceContext must be gated too: it always uploads the source bundle when enabled.
    includeSourceContext.set(sentryUploadEnabled)
    autoUploadProguardMapping.set(sentryUploadEnabled)
    autoUploadSourceContext.set(sentryUploadEnabled)
    uploadNativeSymbols.set(sentryUploadEnabled)
}
