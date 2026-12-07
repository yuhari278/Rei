plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "app.tunebox.core.player"
}

dependencies {
    api(project(":core:model"))
    implementation(project(":core:stream"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.core)
    api(libs.media3.session)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.hls)
}
