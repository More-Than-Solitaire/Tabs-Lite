import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.kotlinSerialization)
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.compiler)

    alias(libs.plugins.sentry)
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_25)
    }
}

// Release signing comes from the environment (set by .github/workflows/release.yml). Without it, full falls back to the debug key,
// and foss stays unsigned, so F-Droid (which signs it itself) never gets a debug-signed APK.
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
        version = release(libs.versions.compileSdk.get().toInt()) {
            minorApiLevel = 2
        }
    }

    buildFeatures {
        compose = true
    }

    defaultConfig {
        applicationId = "com.gbros.tabslite"
        minSdk = libs.versions.minSdk.get().toInt()
        targetSdk = 37
        versionCode = 5400
        versionName = "5.4.0"
    }

    // The editions, with one application ID (see Edition in :shared, and .claude/rules/editions.md for each flavor); each has its own platform/EditionServices.kt.
    // `amazon` is a flavor, not a second dimension (store), as that would rename the foss tasks F-Droid's recipe and CI use.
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
        create("amazon") {
            dimension = "edition"
            signingConfig = signingConfigs.getByName(if (releaseKeystorePath != null) "release" else "debug")
        }
    }

    // Firebase, Sentry and cast connection code of the two flavors built with them
    sourceSets {
        listOf("full", "amazon").forEach { flavor ->
            getByName(flavor) {
                java.directories.add("src/firebase/java")
                kotlin.directories.add("src/firebase/java")
                res.directories.add("src/firebase/res")
            }
        }
    }

    buildTypes {
        debug {
            // keep debug data separate in Sentry so it doesn't skew usage statistics (app/src/firebase's
            // manifest reads it)
            manifestPlaceholders["sentryEnvironment"] = "debug"
        }
        release {
            manifestPlaceholders["sentryEnvironment"] = "production"
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            ndk.debugSymbolLevel = "FULL"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_25
        targetCompatibility = JavaVersion.VERSION_25
        // Android 7 has no java.time, which kotlinx-datetime needs: without this the app crashes there
        isCoreLibraryDesugaringEnabled = true
    }

    lint {
        // Existing issues are recorded in the baseline; CI (lint of each flavor's debug build) fails only on new ones.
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
        includeInApk = false // the dependency tree block is encrypted for Google, which F-Droid does not accept
        includeInBundle = true
    }
    namespace = "com.gbros.tabslite"

    testOptions {
        unitTests.isReturnDefaultValues = true // android.util.Log calls in shared code return defaults in JVM tests
        unitTests.isIncludeAndroidResources = true // Robolectric scenario tests load the app's resources
    }
}

dependencies {
    coreLibraryDesugaring(libs.android.desugar.jdk.libs)
    implementation(project(":shared"))
    implementation(libs.androidx.activity.compose)
    // no code uses it: it sets the version of the AppCompat that Material's theme brings in
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material3.adaptive.layout)
    implementation(libs.androidx.compose.material.icons.extended)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.google.android.material)
    implementation(libs.androidx.compose.ui.text)
    implementation(libs.org.jetbrains.kotlinx.coroutines.android)
    implementation(libs.org.jetbrains.kotlinx.coroutines.core)
    implementation(libs.org.jetbrains.kotlinx.serialization.json)
    implementation(libs.compose.reorderable)
    // draws the QR code that signs a TV in (Apache 2.0)
    implementation(libs.zxing.core)

    // Only the full edition's flavors have Firebase and Sentry, and only `full` (Google Play) what needs
    // Google Play. scripts/check-foss-deps.sh checks none of them reach the foss build.
    listOf("fullImplementation", "amazonImplementation").forEach { firebaseImplementation ->
        firebaseImplementation(platform(libs.firebase.bom))
        firebaseImplementation(libs.firebase.firestore)
        firebaseImplementation(libs.firebase.auth)
        firebaseImplementation(libs.firebase.functions)
        firebaseImplementation(libs.firebase.config)
        firebaseImplementation(libs.firebase.storage)
        firebaseImplementation(libs.androidx.lifecycle.process)
        firebaseImplementation(platform(libs.sentry.bom))
        firebaseImplementation(libs.sentry.android)
        firebaseImplementation(libs.sentry.android.sqlite)
        firebaseImplementation(libs.sentry.compose.android)
        firebaseImplementation(libs.sentry.okhttp)
    }
    "fullImplementation"(libs.firebase.messaging) // amazon has no Play services to deliver messages
    "fullImplementation"(libs.androidx.credentials)
    "fullImplementation"(libs.androidx.credentials.play.services.auth)
    "fullImplementation"(libs.google.identity.googleid)
    "fullImplementation"(libs.android.billing.ktx)
    "fullImplementation"(libs.google.play.review)
    "fullImplementation"(libs.google.play.services.cast.framework)
    "fullImplementation"(libs.google.play.services.cast.tv)
    "fullImplementation"(libs.androidx.mediarouter)
    "fullImplementation"(libs.tiny.webrtc) // casting to TV browsers
    // DIAL is plain HTTP on the Wi-Fi, which Android refuses OkHttp but not CIO's own sockets, so the app needn't allow it everywhere
    "fullImplementation"(libs.ktor.client.cio)

    testImplementation(libs.ktor.client.core) // ErrorReportsTest builds Ktor's network exceptions
    testImplementation(project(":testing"))
    testImplementation(libs.junit)
    testImplementation(libs.robolectric)
    testImplementation(libs.room.testing)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.compose.ui.test.junit4)
    testImplementation(libs.org.jetbrains.kotlinx.coroutines.test)
    testImplementation(libs.org.jetbrains.kotlinx.datetime)

    // Debug dependencies
    debugImplementation(libs.androidx.compose.ui.tooling)
    debugImplementation(libs.androidx.compose.ui.test.manifest)
}

// Sentry's settings in the manifest, for the flavors built with it
androidComponents {
    listOf("full", "amazon").forEach { flavor ->
        onVariants(selector().withFlavor("edition" to flavor)) { variant ->
            variant.sources.manifests.addStaticManifestFile("src/firebase/AndroidManifest.xml")
        }
    }
}

sentry {
    org.set("more-than-solitaire")
    projectName.set("android")

    // The foss flavor has no Sentry: no uploads or bytecode instrumentation for it, and the SDK
    // is added by hand to the flavors that use it (above) rather than to every variant
    ignoredFlavors.set(setOf("foss"))
    autoInstallation {
        enabled.set(false)
    }
    // no build telemetry to sentry.io, from any build (F-Droid builds only the foss flavor, on its
    // own servers)
    telemetry.set(false)

    // Skip uploads on PR builds / machines without Sentry credentials (see sentryUploadEnabled).
    // includeSourceContext must be gated too: it always uploads the source bundle when enabled.
    includeSourceContext.set(sentryUploadEnabled)
    autoUploadProguardMapping.set(sentryUploadEnabled)
    autoUploadSourceContext.set(sentryUploadEnabled)
    uploadNativeSymbols.set(sentryUploadEnabled)
}
