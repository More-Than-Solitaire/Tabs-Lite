import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)

    alias(libs.plugins.sentry)
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_21)
    }
}

// Release signing comes from the environment (set by .github/workflows/release.yml, or by hand
// locally). Without it, the full release build falls back to the debug key so PR/local builds need
// no secrets, and the foss release build is left unsigned, so F-Droid (which builds it without
// these variables and signs it itself) never gets a debug-signed APK. See the flavors below.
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

    // Two editions with the same application ID (see Edition in :shared). `full` is the Google
    // Play build, with Firebase, accounts, Tabs Lite Pro and Sentry; `foss` (F-Droid, GitHub
    // Releases) has none of them and reads public data through https://tabslite.com/api.
    // Each flavor's source set has its own platform/EditionServices.kt.
    flavorDimensions += "edition"
    productFlavors {
        create("full") {
            dimension = "edition"
            // the debug key when the release keystore isn't set (PR and local builds)
            signingConfig = signingConfigs.getByName(if (releaseKeystorePath != null) "release" else "debug")
        }
        create("foss") {
            dimension = "edition"
            // unsigned when the release keystore isn't set: F-Droid signs it with its own key
            signingConfig = if (releaseKeystorePath != null) signingConfigs.getByName("release") else null
        }
    }

    buildTypes {
        debug {
            // keep debug data separate in Sentry so it doesn't skew usage statistics (the full
            // flavor's manifest reads it)
            manifestPlaceholders["sentryEnvironment"] = "debug"
        }
        release {
            manifestPlaceholders["sentryEnvironment"] = "production"
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // signed by each flavor's signingConfig (debug builds keep the debug key)
            ndk.debugSymbolLevel = "FULL"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_21
        targetCompatibility = JavaVersion.VERSION_21
    }

    lint {
        // Existing issues are recorded in the baseline; CI (lintFullDebug, lintFossDebug) fails only on new ones.
        // Regenerate with `./gradlew updateLintBaseline` after fixing baselined issues.
        baseline = file("lint-baseline.xml")
        abortOnError = true
        // Translations arrive asynchronously from Crowdin, so new English strings would always fail this.
        disable += "MissingTranslation"
        // Also check :shared, which has no lint task of its own (a multiplatform library's Android
        // code is linted by the app that uses it)
        checkDependencies = true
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
    implementation(project(":shared"))
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material3.adaptive.layout)
    implementation(libs.androidx.compose.material)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.viewmodel.ktx)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.compose.extended.gestures)
    implementation(libs.google.android.material)
    implementation(libs.androidx.compose.ui.text)
    implementation(libs.org.jetbrains.kotlin.stdlib.jdk8)
    implementation(libs.org.jetbrains.kotlinx.coroutines.android)
    implementation(libs.org.jetbrains.kotlinx.coroutines.core)
    implementation(libs.org.jetbrains.kotlinx.serialization.json)
    implementation(libs.org.jetbrains.kotlinx.datetime)
    implementation(libs.ktor.client.core)
    implementation(libs.compose.reorderable)

    // Only the full (Google Play) edition has Firebase, Google sign-in, Play Billing and Sentry.
    // scripts/check-foss-deps.sh checks none of them reach the foss build.
    "fullImplementation"(platform(libs.firebase.bom))
    "fullImplementation"(libs.firebase.firestore)
    "fullImplementation"(libs.firebase.auth)
    "fullImplementation"(libs.firebase.functions)
    "fullImplementation"(libs.androidx.credentials)
    "fullImplementation"(libs.androidx.credentials.play.services.auth)
    "fullImplementation"(libs.google.identity.googleid)
    "fullImplementation"(libs.android.billing.ktx)
    "fullImplementation"(platform(libs.sentry.bom))
    "fullImplementation"(libs.sentry.android)
    "fullImplementation"(libs.sentry.android.fragment)
    "fullImplementation"(libs.sentry.android.sqlite)
    "fullImplementation"(libs.sentry.compose.android)
    "fullImplementation"(libs.sentry.kotlin.extensions)
    "fullImplementation"(libs.sentry.okhttp)

    testImplementation(project(":testing"))
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.room.testing)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.org.jetbrains.kotlinx.coroutines.test)
    testImplementation(libs.androidx.compose.ui.test.junit4) // renders screens in Robolectric tests, e.g. at tablet sizes (TabletLayoutTest)

    // Debug dependencies
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}


sentry {
    org.set("more-than-solitaire")
    projectName.set("android")

    // The foss flavor has no Sentry: no uploads or bytecode instrumentation for it, and the SDK
    // is added by hand to the full flavor (above) rather than to every variant
    ignoredFlavors.set(setOf("foss"))
    autoInstallation {
        enabled.set(false)
    }
    // no build telemetry to sentry.io, from any build (F-Droid builds only the foss flavor, on its
    // own servers)
    telemetry.set(false)

    // this will upload your source code to Sentry to show it as part of the stack traces
    // disable if you don't want to expose your sources
    // Skip uploads on PR builds / machines without Sentry credentials (see sentryUploadEnabled).
    // includeSourceContext must be gated too: it always uploads the source bundle when enabled.
    includeSourceContext.set(sentryUploadEnabled)
    autoUploadProguardMapping.set(sentryUploadEnabled)
    autoUploadSourceContext.set(sentryUploadEnabled)
    uploadNativeSymbols.set(sentryUploadEnabled)
}
