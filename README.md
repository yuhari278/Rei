# Tunebox

A native Android client for YouTube Music, written in Kotlin with Jetpack Compose and Media3. No WebView player. Inspired by [ytm-rs](https://github.com/grapedjuice/ytm-rs).

> Working name. Early development: the app builds and runs, but doesn't play music yet.

See [ANDROID_PLAN.md](ANDROID_PLAN.md) for the architecture and roadmap.

## Building

Requires JDK 17+ (Android Studio's bundled JDK works) and the Android SDK with API 37.

```bash
./gradlew assembleDebug test
```

The debug APK is written to `app/build/outputs/apk/debug/`. Or open the folder in Android Studio.

## Project layout

| Module | Purpose |
|---|---|
| `app` | Activity, navigation, dependency injection (Koin) |
| `core:model` | Plain data classes (Song, Album, Artist, Playlist) |
| `core:innertube` | YouTube Music InnerTube API client |
| `core:stream` | Resolves video IDs to playable audio URLs, with fallbacks |
| `core:data` | Repositories combining network and local data |
| `core:player` | Media3 playback service and the UI's connection to it |
| `core:ui` | Theme and shared Compose components |
| `feature:*` | One module per screen |

## License

[GPL-3.0](LICENSE)
