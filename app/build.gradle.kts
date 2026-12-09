plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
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
            // Turn on R8 (with keep rules for kotlinx.serialization) before the first release.
            isMinifyEnabled = false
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

dependencies {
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
