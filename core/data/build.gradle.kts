plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "app.tunebox.core.data"
}

dependencies {
    api(project(":core:model"))
    implementation(project(":core:innertube"))
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.androidx.datastore.preferences)
    // Phase 1: Room for history, likes and local playlists.
}
