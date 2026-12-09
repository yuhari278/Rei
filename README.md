# Tunebox

An Android app for YouTube Music. Built with Kotlin, Jetpack Compose and Media3. Inspired by [ytm-rs](https://github.com/grapedjuice/ytm-rs) and [Metrolist](https://github.com/metrolistgroup/metrolist).

> Early version. It works, but expect rough edges.

Plans and design: [ANDROID_PLAN.md](ANDROID_PLAN.md).

## Features

- **Home**: music picked for you. Hide what you don't want.
- **Search**: songs and artists, with suggestions.
- **Albums, playlists and artists**: play, shuffle, or see everything.
- **Player**: plays in the background. Reorder the queue, shuffle, repeat.
- **Radio**: similar songs keep playing after yours end.
- **Song menu**: play next, add to queue, save to playlist, download, and more.
- **Downloads**: save songs, albums and playlists. They play with no internet.
- **History**: songs you played, from the clock icon in Library.
- **Library**: your downloads, albums and playlists.
- **Sign in** with Google to like songs and edit your playlists.
- **Fast start**: songs you play are cached, and the next ones load ahead.
- **Network drops**: playback waits and carries on when you're back online.
- **Audio quality**: High, Normal or Low, for Wi-Fi and mobile data.
- **Themes**: light, dark, or match the phone.

## Build

You need JDK 17+ (Android Studio's works) and the Android SDK (API 37). The app runs on Android 8.0 and later.

```bash
./gradlew assembleDebug test lintDebug
```

CI runs the same check. The APK goes to `app/build/outputs/apk/debug/` and installs as `app.tunebox.debug`.

## Modules

| Module | What it does |
|---|---|
| `app` | Starts the app and links the screens |
| `core:model` | Basic data: songs, albums, artists, playlists |
| `core:innertube` | Talks to YouTube Music |
| `core:stream` | Finds the audio for each song |
| `core:data` | Settings, downloads list and history |
| `core:player` | Playback, cache and downloads |
| `core:ui` | Shared look and parts |
| `feature:home` | Home |
| `feature:search` | Search |
| `feature:collection` | Album and playlist pages |
| `feature:artist` | Artist pages |
| `feature:library` | Library, downloads and history |
| `feature:nowplaying` | Player and queue |
| `feature:settings` | Settings and sign-in |

## License

[GPL-3.0](LICENSE)
