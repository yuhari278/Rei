plugins {
    alias(libs.plugins.android.library)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "app.tunebox.core.data"
}

dependencies {
    api(project(":core:model"))
    implementation(project(":core:innertube"))
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.serialization.json)
    // Phase 1: Room for history, likes and local playlists.
}
