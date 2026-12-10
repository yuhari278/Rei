plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.baselineprofile)
}

android {
    namespace = "app.tunebox"
    compileSdk = 37

    defaultConfig {
        // The app's permanent ID once released. Placeholder: change it freely until the
        // first public release, never after. (Kotlin package names don't matter.)
        applicationId = "app.tunebox"
        minSdk = 26
        targetSdk = 37
        versionCode = 1
        versionName = "0.1.0"
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            // R8: shrinks and optimizes the code (and drops unused resources). Rules for what
            // it must keep are in proguard-rules.pro. Not signed yet: that needs your key.
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
        // The debug app (same ID, key and data) built for speed: not debuggable, so the
        // phone compiles it ahead of time like a store app. For using the app day to day;
        // debug builds of Compose apps run noticeably slower.
        create("fast") {
            initWith(getByName("debug"))
            isDebuggable = false
            matchingFallbacks += "debug"
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    buildFeatures { compose = true }

    // F-Droid: don't embed Google's encrypted dependency metadata.
    dependenciesInfo {
        includeInApk = false
        includeInBundle = false
    }
}

// A baseline profile: the code the phone compiles ahead of time at install, so startup
// and first scrolls don't run interpreted. Made on a phone by :baselineprofile
// (./gradlew :app:generateFastBaselineProfile) and checked in, so every build has it.
baselineProfile {
    mergeIntoMain = true
    automaticGenerationDuringBuild = false
}

// The builds the profile is made with get their own app ID: the test run uninstalls them
// afterwards, which must not take your own app (and its sign-in and downloads) with it.
// Set on the variant, last: the plugin copies these build types from fast and release,
// suffix included, after build types are configured.
fun isProfiling(buildType: String?) =
    buildType != null && (buildType.startsWith("nonMinified") || buildType.startsWith("benchmark"))

android.buildTypes.configureEach {
    // Installable on a phone like the debug app (release builds aren't signed yet).
    if (isProfiling(name)) signingConfig = android.signingConfigs.getByName("debug")
}

androidComponents {
    onVariants { variant ->
        if (isProfiling(variant.buildType)) variant.applicationId.set("app.tunebox.debug.profile")
    }
}

dependencies {
    implementation(libs.androidx.profileinstaller)
    implementation(libs.coil.network.okhttp)
    baselineProfile(project(":baselineprofile"))
    implementation(project(":core:ui"))
    implementation(project(":core:data"))
    implementation(project(":core:innertube"))
    implementation(project(":core:player"))
    implementation(project(":core:stream"))
    implementation(project(":feature:home"))
    implementation(project(":feature:collection"))
    implementation(project(":feature:artist"))
    implementation(project(":feature:search"))
    implementation(project(":feature:library"))
    implementation(project(":feature:nowplaying"))
    implementation(project(":feature:settings"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.navigation.compose)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(platform(libs.koin.bom))
    implementation(libs.koin.android)
    implementation(libs.koin.androidx.compose)
    implementation(libs.okhttp)
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.material3)
    implementation(libs.kotlinx.serialization.json)
}
