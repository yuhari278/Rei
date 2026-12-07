// Phase 0 spike: can we get playable audio for a song? Run with
//   ./gradlew :tools:spike:run
//   ./gradlew :tools:spike:run --args="VIDEO_ID VIDEO_ID…"
plugins {
    alias(libs.plugins.kotlin.jvm)
    application
}

application {
    mainClass.set("app.tunebox.spike.SpikeKt")
}

dependencies {
    implementation(project(":core:stream"))
    implementation(project(":core:innertube"))
    implementation(libs.okhttp)
    implementation(libs.kotlinx.coroutines.core)
    implementation(libs.kotlinx.serialization.json)
}
