# Rei

An Android app for YouTube Music. Built with Kotlin, Jetpack Compose and Media3. Inspired by [ytm-rs](https://github.com/grapedjuice/ytm-rs) and [Metrolist](https://github.com/metrolistgroup/metrolist).

> Early version. It works, but expect rough edges.

Download the APK from [Releases](https://github.com/yuhari278/Rei/releases). Plans and design: [ANDROID_PLAN.md](ANDROID_PLAN.md).

## Features

- **Home, search, albums, playlists and artists**: find music and play it.
- **Player**: plays in the background, with a queue you swipe up and reorder, shuffle, repeat and radio.
- **Lyrics**, synced to the song when available.
- **Downloads**: save songs, albums and playlists to play with no internet.
- **Library**: your downloads, albums, playlists and history.
- **Sign in** with Google to like songs and edit your playlists.
- **Sound**: equalizer, speed, sleep timer and even volume between songs.
- **Android Auto** and home-screen widgets.
- **Themes**: light, dark, or match the phone. Works sideways too.

## Build

You need JDK 17+ (Android Studio's works) and the Android SDK (API 37). The app runs on Android 8.0 and later.

```bash
./gradlew assembleDebug test lintDebug
```

CI runs the same check. The APK goes to `app/build/outputs/apk/debug/` and installs as `app.rei.debug`.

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
| `feature:nowplaying` | Player, queue and lyrics |
| `feature:settings` | Settings, equalizer and sign-in |

## License

[GPL-3.0](LICENSE)
