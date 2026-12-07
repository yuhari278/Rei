# Android YouTube Music client — plan

A native Android music client modeled on [ytm-rs](https://github.com/grapedjuice/ytm-rs): it talks to YouTube Music's InnerTube API directly, with no WebView player, and adds Android-specific features.

**Decisions so far**
- Android only, no iOS planned
- Distribution: GitHub releases and F-Droid
- v1 is anonymous (no sign-in); Google sign-in comes later
- Extra features: Android Auto and widgets, offline downloads and caching, lyrics, song recognition, equalizer
- More features to be decided later, so the architecture should make adding them easy

---

## 1. Tech stack (recommended)

Since iOS isn't planned, use **native Kotlin**. Android's media stack (Media3) gives you background playback, the notification, lock-screen controls, Android Auto, Bluetooth controls and the offline cache almost for free. Flutter or a Rust core would have to rebuild or bridge all of that.

| Concern | Choice | Why |
|---|---|---|
| Language | Kotlin 2.x, coroutines + Flow | Standard for Android |
| UI | Jetpack Compose + Material 3 (dynamic color) | Modern, declarative, themes well |
| Playback | **Media3 ExoPlayer** + `MediaLibraryService` | Background service, notification, Android Auto, Bluetooth |
| Networking | OkHttp + kotlinx.serialization | Lightweight; InnerTube is JSON over POST |
| Stream fallback | **NewPipe Extractor** (Java library, GPL-3) | Maintained signature/throttling solver, like ytm-rs's yt-dlp fallback |
| Local database | Room | History, likes, playlists, downloads, lyrics cache |
| Settings | DataStore | |
| Images | Coil 3 | |
| Dependency injection | Hilt (or Koin if you prefer simpler) | |
| Downloads | Media3 `DownloadManager` + `SimpleCache` + WorkManager | Offline playback and the auto-cache |
| Widgets | Jetpack Glance | Compose-style home-screen widgets |
| Lyrics | LRCLIB API (free, open) | Synced `.lrc` lyrics with no API key |
| Equalizer | Media3 `AudioProcessor` (custom) or `android.media.audiofx.Equalizer` | |
| Recognition | Port ytm-rs's Shazam-style signature code (`src/recognize/`) | No Google or Apple SDK needed |
| Min SDK | 26 (Android 8.0) | Covers ~97% of devices |

**F-Droid rule:** no Google Play Services, Firebase, Crashlytics or proprietary analytics. Use only open-source dependencies from the start, or F-Droid will reject the app.

**License:** GPL-3.0. Porting any code from ytm-rs or using NewPipe Extractor requires it anyway.

---

## 2. Mapping ytm-rs to Android

| ytm-rs module | What it does | Android equivalent |
|---|---|---|
| `ytmapi.rs` | InnerTube request context and headers | `:core:innertube` — `InnerTubeClient` (OkHttp) |
| `ytm.rs` + `model.rs` | Parse home, search, album, artist, playlist | `:core:innertube` parsers → `:core:model` data classes |
| `innertube.rs` | `/player` with a client that gives plain URLs | `StreamResolver` #1 (unciphered-URL client) |
| `webmusic.rs` + `jsc.rs` | Signed-in streams, challenge solving | Later, with sign-in; NewPipe Extractor covers the solving |
| `ytdlp.rs` | Last-resort fallback | `StreamResolver` #2: NewPipe Extractor |
| `hls.rs` | HLS when direct files are cut off | ExoPlayer's built-in `HlsMediaSource` |
| `stream.rs` | Parallel, seek-aware buffering | ExoPlayer + `CacheDataSource` (built in) |
| `audio.rs`, `audio/` | Audio engine, EQ, effects | ExoPlayer + a custom `AudioProcessor` |
| `downloads.rs` | Saving songs with tags | Media3 `DownloadManager` |
| `lyrics.rs`, `lyrics_cache.rs` | Synced lyrics | LRCLIB, cached in Room |
| `recognize/` | Song recognition | Port to Kotlin, using `AudioRecord` for capture |
| `media.rs` (souvlaki) | OS media controls | `MediaSession` (automatic with Media3) |
| `tray.rs`, `hotkeys.rs` | Desktop-only | Replaced by the notification and widgets |
| `login.rs`, `vault.rs` | Sign-in, secrets | Phase 5: WebView login, cookies in EncryptedSharedPreferences/Keystore |
| `jam.rs` + `server/` | Listening together | Optional later; the relay server could be reused |

---

## 3. Architecture

Multi-module Gradle project, so new features slot in as their own modules:

```
:app                     navigation, theme, DI setup
:core:model              plain data classes (Song, Album, Artist, Playlist…)
:core:innertube          HTTP client, request bodies, JSON parsers
:core:stream             StreamResolver interface + implementations (direct, NewPipe)
:core:data               Room DB, repositories (combine network + local)
:core:player             MediaLibraryService, ExoPlayer setup, queue, audio processors
:core:ui                 shared Compose components (song row, artwork, player bar)
:feature:home | search | library | album | artist | playlist | nowplaying
:feature:lyrics | downloads | settings | recognize
:widget                  Glance widgets
```

**Data flow**

```
Compose screen ──▶ ViewModel ──▶ Repository ──▶ InnerTubeClient (network)
      ▲                              │      └──▶ Room (cache, history, likes)
      └──── StateFlow ◀──────────────┘

Play tap ─▶ MediaController ─▶ MediaLibraryService ─▶ ExoPlayer
                                     │
              ResolvingDataSource ───┴─▶ StreamResolver chain
                                          1. Direct client (plain URL)
                                          2. NewPipe Extractor
                                          3. HLS fallback
```

- Resolve stream URLs **lazily** inside a `ResolvingDataSource`, when ExoPlayer actually needs the bytes. URLs expire after about 6 hours, so never store them.
- Run the UI and playback in separate processes, or at least connect them only through `MediaController`. Then Android Auto, widgets and the notification all control the same `MediaSession`.
- The `StreamResolver` interface is the part most likely to break. Keep each resolver small and replaceable, and log which one succeeded so you can tell when YouTube changes something.

---

## 4. Phased roadmap

### Phase 0 — Spike and setup (≈1 week)
- **Spike first:** a throwaway Kotlin console or test that resolves a stream URL for a video ID with both resolvers and downloads the first 2 MB. This is the riskiest part; prove it works before building UI.
- Create the Gradle multi-module project, version catalog, Hilt, Compose and Material 3.
- GitHub Actions: build, lint, unit tests, and a signed release APK on tag.
- Choose an app name and icon that don't use YouTube's name or logo (trademark).

**Spike result (2026-12-07, desktop JVM, home network, anonymous):** run with
`./gradlew :tools:spike:run` (or `--args="VIDEO_ID …"`).

| Resolver | Songs and music videos | Resolve time | Notes |
|---|---|---|---|
| visionOS (direct) | ✅ all | ~100 ms | Opus ~130 kbps; past 1 MiB and seeks OK |
| visionOS HLS | ✅ all | ~200 ms | AAC segments; fallback for the 1 MiB cut-off |
| NewPipe Extractor v0.27.1 | ✅ all | ~1 s | Opus 160 kbps |
| Any, age-restricted | ❌ LOGIN_REQUIRED | – | Needs sign-in (Phase 5), same as ytm-rs |

Chain order: visionOS → visionOS HLS → NewPipe. Still to verify on a real device/network.

### Phase 1 — Anonymous MVP (≈3–4 weeks)
- Home feed, search (with suggestions), album, artist and playlist pages
- Playback: background service, notification, lock screen, Bluetooth controls
- Queue: play next, add to queue, reorder, shuffle and repeat, radio ("start mix")
- Mini player plus a full now-playing screen (artwork-based colors)
- Local library in Room: liked songs, history, local playlists, all without an account
- Settings: theme, audio quality, cache size

### Phase 2 — Offline and smart cache (≈2 weeks)
- Download a song, album or playlist through `DownloadManager`, with a progress notification
- Auto-cache: keep recently played and liked songs in `SimpleCache` up to a size limit
- Offline mode: the UI shows only downloaded content when there's no network
- Downloads screen, storage usage, deleting downloads

### Phase 3 — Android Auto and widgets (≈1–2 weeks)
- `MediaLibraryService` browse tree: Home, Liked, Downloads, Playlists, Search
- Declare Android Auto support in the manifest and test with the Desktop Head Unit (DHU)
- Glance widgets: a small one (controls) and a large one (artwork, title, controls)
- Optional: Quick Settings tile

### Phase 4 — Lyrics, EQ, recognition (≈2–3 weeks)
- Synced lyrics from LRCLIB that scroll with playback, with a cache and "no lyrics found"
- Equalizer: presets plus a 5- or 10-band custom EQ; optional bass boost, loudness normalization, playback speed
- Recognition: microphone capture, a Kotlin port of the ytm-rs signature code, query, then show and play the result
  - Port from `src/recognize/signature.rs` and `shazam.rs`. Check the legal status of using that endpoint before releasing.

### Phase 5 — Later
- Google sign-in (WebView login, cookies stored with the Keystore): sync your library, likes and playlists, and get Premium streams
- Listen together (reuse the ytm-rs Jam relay protocol), scrobbling (Last.fm/ListenBrainz), SponsorBlock for non-music segments, Spotify import, Material You theming options
- Your still-undecided features slot in here as new `:feature:*` modules

---

## 5. Risks and how to handle them

| Risk | Mitigation |
|---|---|
| YouTube changes clients or URLs and playback breaks | Resolver chain with fallbacks; keep NewPipe Extractor updated; fast release pipeline |
| YouTube's terms forbid unofficial clients | Distribute only on GitHub/F-Droid; no ads or monetization; no YouTube branding |
| F-Droid rejection | No proprietary dependencies; reproducible builds; expect the "NonFreNet" anti-feature label |
| Battery and memory | Let Media3 handle wake locks; limit cache size; no polling |
| Breaking the Room database between versions | Write Room migrations from v1 on, and test them |

---

## 6. Still to decide
- App name and package ID (e.g. `io.github.<you>.<app>`)
- Hilt or Koin for dependency injection
- Which extra features you add later
- Whether Listen together is worth running a server for
