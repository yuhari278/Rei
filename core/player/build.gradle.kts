plugins {
    alias(libs.plugins.android.library)
}

android {
    namespace = "app.tunebox.core.player"
}

dependencies {
    api(project(":core:model"))
    implementation(project(":core:stream"))
    implementation(project(":core:innertube"))
    implementation(project(":core:data"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.core)
    api(libs.media3.session)
    implementation(libs.media3.exoplayer)
    implementation(libs.media3.exoplayer.hls)
    implementation(libs.media3.datasource.okhttp)
    implementation(libs.okhttp)
    implementation(platform(libs.koin.bom))
    implementation(libs.koin.android)
    testImplementation(libs.junit)
}
