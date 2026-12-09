# Tunebox

A native Android client for YouTube Music, written in Kotlin with Jetpack Compose and Media3. No WebView player. Inspired by [ytm-rs](https://github.com/grapedjuice/ytm-rs) & [Metrolist](https://github.com/metrolistgroup/metrolist).

> Working name. Early development: it plays music and covers the basics, but expect rough edges.

See [ANDROID_PLAN.md](ANDROID_PLAN.md) for the architecture and roadmap.

## Features

- **Home**: YouTube Music's shelves for your region. Hide shelves, albums or playlists you don't want.
- **Search**: songs and artists, with suggestions and recent searches.
- **Albums, playlists and artist pages**: top songs, Shuffle and Mix, and each shelf's full list (all singles, all albums).
- **Playback**: plays in the background with a notification, a queue you can reorder, shuffle and repeat.
- **Radio and autoplay**: tap a song to play it followed by similar songs. When the queue ends, songs like the last one keep playing (you can turn this off).
- **Song menu**: Start radio, Play next, Add to queue, Save to playlist, Go to artist, Go to album.
- **Sign in** with your Google account for your library, likes and playlists:
  - Like songs.
  - Save songs to your playlists, and remove them from your own playlists.
- **Song cache**: played songs stay on the phone and the next ones download ahead, so they start instantly.
- **Audio quality**: High, Normal or Low, set separately for Wi-Fi and mobile data.
- **Themes**: light, dark, or follow the phone.

## Building

Requires JDK 17+ (Android Studio's bundled JDK works) and the Android SDK with API 37. Runs on Android 8.0 (API 26) and later.

```bash
./gradlew assembleDebug test lintDebug
```

This is the same check CI runs on every push. The debug APK is written to `app/build/outputs/apk/debug/` and installs as `app.tunebox.debug`, beside a release build. Or open the folder in Android Studio.

## Project layout

| Module | Purpose |
|---|---|
| `app` | Activity, navigation, dependency injection (Koin) |
| `core:model` | Plain data classes (Song, Album, Artist, Playlist) |
| `core:innertube` | YouTube Music InnerTube API client and response parsers |
| `core:stream` | Resolves video IDs to playable audio URLs, with fallbacks |
| `core:data` | Repositories and settings |
| `core:player` | Media3 playback service, song cache, radio, and the UI's connection to it |
| `core:ui` | Theme and shared Compose components (song rows, shelves, the song menu) |
| `feature:home` | Home shelves |
| `feature:search` | Search and suggestions |
| `feature:collection` | Album and playlist pages |
| `feature:artist` | Artist pages and their full shelf lists |
| `feature:library` | Your library, likes and Save to playlist |
| `feature:nowplaying` | The player and queue |
| `feature:settings` | Settings and sign-in |

## License

[GPL-3.0](LICENSE)
