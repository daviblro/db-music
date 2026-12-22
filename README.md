<p align="center">
  <img src="docs/branding/icon.png" width="96" alt="DB Music icon">
</p>

<h1 align="center">DB Music: an offline music player for Android</h1>

<p align="center">
  Free local music player for the songs on your phone (MP3, FLAC, APE, WavPack, DSD and more),
  with synced lyrics, a 32-band equalizer, a tag editor, gapless playback and Android Auto.
</p>

<p align="center">
  <a href="https://github.com/daviblro/db-music/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/daviblro/db-music?label=download"></a>
  <a href="https://github.com/daviblro/db-music/releases"><img alt="Downloads" src="https://img.shields.io/github/downloads/daviblro/db-music/total"></a>
  <a href="https://github.com/daviblro/db-music/actions/workflows/ci.yml"><img alt="CI" src="https://github.com/daviblro/db-music/actions/workflows/ci.yml/badge.svg?branch=main"></a>
  <img alt="Platform: Android 9 and later" src="https://img.shields.io/badge/platform-Android%209%2B-3DDC84">
</p>

## Download

**[Download the latest DB Music APK for Android](https://github.com/daviblro/db-music/releases/latest)**

Open the `.apk` file on your phone and allow your browser or file manager to install apps when Android asks.
`SHA256SUMS.txt` in each release lists the checksums. After that, DB Music updates itself from this repository
(**Settings › About › Check for updates**).

**Requirements:** Android 9 or later.

## Features

- **Music library**: Home, Albums, Songs, Playlists, Artists, Genres and a folder browser, with sorting, list or grid
  views and shuffle. Tabs and Home rows can be reordered or hidden.
- **Synced lyrics** (LRC): tap a line to jump to it, find lyrics on lrclib.net, and edit or time them while the song
  plays.
- **Equalizer** with 10, 16 or 32 bands and 22 presets, bass boost, surround, volume boost and **AutoEq** headphone
  correction.
- **Hi-res and lossless formats**: Monkey's Audio (APE), WavPack and DSD (DSF / DFF) with built-in decoders, besides
  FLAC, MP3, AAC, Opus and the other formats Android supports.
- **Gapless playback, crossfade and ReplayGain**, plus speed, pitch and a sleep timer.
- **Tag editor** that writes into the audio file, with tags from MusicBrainz, Deezer or iTunes and covers from the
  Cover Art Archive.
- **Playlists**: smart lists, and `.m3u` import and export.
- **Listening stats**: totals, streaks, a heat map and your top songs, albums and artists.
- **Android Auto, Google Cast**, 7 home-screen widgets and launcher shortcuts.
- **Themes**: light, dark, AMOLED black, Material You and color palettes.
- **Backup and restore**, by hand or on a schedule. It also reads Oto Music backups.
- No ads, no account.

## FAQ

**Is DB Music free?** Yes. No ads, no premium tier; every feature is included.

**Does it work offline?** Yes. It plays the files on your phone. It only uses the internet for optional things such as
artist images, looking up lyrics, tags and covers, AutoEq profiles, casting and app updates.

**Does it stream or download music?** No, it plays music you already have. To build a library from a Windows PC, see
[DLForge](https://github.com/daviblro/dl-forge-releases), which downloads audio with tags, cover art and synced lyrics.

**Is it on Google Play?** No, only here on GitHub.

## Build from source

With JDK 21 and the Android SDK (platform `android-37.2`, NDK 29.0.14206865 and CMake 4.1.2):

```
./gradlew :app:assembleDebug
```

DB Music is written in Kotlin with Jetpack Compose and Media3. See [docs/development.md](docs/development.md) for
testing, signing and releases, and [CHANGELOG.md](CHANGELOG.md) for what changed in each version.

## Reporting a problem

[Open an issue](https://github.com/daviblro/db-music/issues/new/choose) with your DB Music version, phone model and
Android version. See [CONTRIBUTING.md](CONTRIBUTING.md) for what helps.

## License

DB Music is released under the [MIT License](LICENSE): use, change and share it freely. It includes parts by others under
their own licenses:

Fonts: Google Sans and Roboto Mono, both under the SIL Open Font License. Decoders: WavPack and the Monkey's Audio
SDK, both BSD-3-Clause. AutoEq data (fetched at run time) is MIT. Texts in [docs/licenses](docs/licenses).

---

DB Music is an independent project. Its screens and features are modelled on Oto Music
([docs/REA-SPEC.md](docs/REA-SPEC.md)), but it contains no code, images or branding from it and is not affiliated with
it.
