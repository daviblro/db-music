# Music player (working title)

A local music player for Android, written from scratch in Kotlin and Jetpack Compose. Its screens,
flows and feature set follow Oto Music 5.1.8, studied from the shipped APK and on a running device;
see [docs/REA-SPEC.md](docs/REA-SPEC.md). No code, images or branding from that app are included.

## Features

* Library tabs: Home, Albums, Songs, Playlists, Artists (reorderable, hideable), Genres and a
  folder browser; sort, list/grid and shuffle everywhere.
* Home: shortcuts, time-of-day mixes, recently added/played rows, pins; rows can be reordered.
* Now playing: swipe-to-skip artwork, seek bar, repeat/shuffle, song info line, optional volume
  slider, lyrics view (synced LRC with tap-to-seek), favourites, queue with drag reorder,
  sleep timer (dial, presets, finish current song), speed and pitch.
* Equalizer with 10/16/32 bands and 22 presets, bass boost, surround and volume boost, and AutoEq
  headphone correction curves.
* Plays Monkey's Audio (APE), WavPack and DSD (DSF/DFF) with built-in decoders, besides the formats
  Android supports.
* Tag editor and lyrics editor that write into the audio file; tags from MusicBrainz, Deezer or
  iTunes and covers from the Cover Art Archive.
* Listening stats (totals, streaks, heat map, top songs/albums/artists) and search with history.
* Playlists: create, rename, reorder, import/export `.m3u`, smart lists.
* Settings: themes (light/dark/system, Material You, AMOLED, palettes), now-playing themes,
  tabs and home rows, blacklist, multi-artist/genre splitting, images, audio (fade, crossfade,
  gapless, ReplayGain), backup and restore (manual and scheduled; restore also reads Oto Music backups).
* Two playback engines (in-app DSP or platform audio effects), true two-decoder crossfade,
  Google Cast to speakers and TVs.
* 7 home-screen widgets (with favourite button), 4 launcher shortcuts, Android Auto browsing,
  media buttons and playback resumption, "Open with" for audio files.

## Build

Requirements: JDK 21 and the Android SDK with platform 37.2 (`platforms;android-37.2`), NDK 29.0.14206865 and
CMake 4.1.2.

```powershell
./gradlew :app:assembleDebug
```

The APK is written to `app/build/outputs/apk/debug/`. Minimum Android version is 9 (API 28).

Releases are built by GitHub Actions from `vX.Y.Z` tags, with notes taken from [CHANGELOG.md](CHANGELOG.md); the app
updates itself from them (**Settings › About › Check for updates**). See [docs/development.md](docs/development.md).

## Licences

Fonts: Google Sans and Roboto Mono, both under the SIL Open Font License. Decoders: WavPack and the Monkey's Audio
SDK, both BSD-3-Clause. AutoEq data (fetched at run time) is MIT. Texts in [docs/licenses](docs/licenses).
