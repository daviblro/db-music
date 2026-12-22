<p align="center">
  <img src="docs/branding/icon.png" width="96" alt="OwnMusic icon">
</p>

<h1 align="center">OwnMusic: an offline music player for Android</h1>

<p align="center">
  Free, open source local music player for the audio files on your phone: MP3, FLAC, APE, WavPack, DSD and more,
  with synced lyrics, a 32-band equalizer, a tag editor, gapless playback and Android Auto. No ads, no account.
</p>

<p align="center"><em>(formerly DB Music)</em></p>

<p align="center">
  <a href="https://github.com/daviblro/own-music/releases/latest"><img alt="Latest release" src="https://img.shields.io/github/v/release/daviblro/own-music?label=download"></a>
  <a href="https://github.com/daviblro/own-music/releases"><img alt="Downloads" src="https://img.shields.io/github/downloads/daviblro/own-music/total"></a>
  <a href="https://github.com/daviblro/own-music/actions/workflows/ci.yml"><img alt="CI" src="https://github.com/daviblro/own-music/actions/workflows/ci.yml/badge.svg?branch=main"></a>
  <img alt="Platform: Android 9 and later" src="https://img.shields.io/badge/platform-Android%209%2B-3DDC84">
</p>

## Download

**[Download the latest OwnMusic APK for Android](https://github.com/daviblro/own-music/releases/latest)**

Open the `.apk` file on your phone and allow your browser or file manager to install apps when Android asks.
`SHA256SUMS.txt` in each release lists the checksums. After that, OwnMusic updates itself from this repository
(**Settings › About › Check for updates**).

**Requirements:** Android 9 or later.

## Features

- **Music library**: Home, Albums, Songs, Playlists, Artists, Genres and a folder browser, with sorting, list or grid
  views and shuffle. Tabs and Home rows can be reordered or hidden.
- **Synced lyrics** (LRC), by line or word by word: tap a line to jump to it, find lyrics on
  [lrclib.net](https://lrclib.net), and edit or time them while the song plays.
- **Equalizer** with 10, 16 or 32 bands and 22 presets, bass boost, surround, volume boost and **AutoEq** headphone
  correction.
- **Lossless and hi-res audio**: built-in decoders for Monkey's Audio (APE), WavPack and DSD (DSF / DFF), besides FLAC,
  MP3, AAC, Opus and the other formats Android supports.
- **Gapless playback, crossfade and ReplayGain**, plus speed, pitch and a sleep timer.
- **Tag editor** that writes into the audio file, with tags from MusicBrainz, Deezer or iTunes and cover art
  from the Cover Art Archive.
- **Playlists**: smart playlists, and M3U import and export.
- **Listening stats**: totals, streaks, a heat map and your top songs, albums and artists.
- **Android Auto, Google Cast**, 7 home-screen widgets and launcher shortcuts.
- **Themes**: light, dark, AMOLED black, Material You and color palettes.
- **Backup and restore**, by hand or on a schedule. It also restores Oto Music backups.

## FAQ

**Is OwnMusic free?** Yes, and open source under the MIT license. No ads, no account, no premium tier; every feature is
included.

**I have DB Music or DLMusic. Is this the same app?** Yes, only the name changed (versions 0.1.11 and 0.1.12 were called
DLMusic). Update from inside the app; your library, playlists, listening stats and settings stay, and older backups
still restore.

**Can I move from Oto Music?** Yes. Make a backup in Oto Music and open it in **Settings › Backup & restore ›
Restore from backup**. It brings over playlists, favorites, play history and matching settings.

**Does it work offline?** Yes. It plays the files on your phone. It only uses the internet for optional things such as
artist images, looking up lyrics, tags and covers, AutoEq profiles, casting and app updates.

**Does it stream or download music?** No, it plays music you already have. To build a library on a Windows PC, see
[SimpleMediaDL](https://github.com/daviblro/simple-media-dl-releases) (formerly DLForge). It downloads video and audio
with tags, cover art and synced lyrics, manages the music library on the PC, and copies it to a phone or USB drive.

**Is it on Google Play?** No, only here on GitHub.

## Build from source

With JDK 21 and the Android SDK (platform `android-37.2`, NDK 29.0.14206865 and CMake 4.1.2):

```
./gradlew :app:assembleDebug
```

OwnMusic is written in Kotlin with Jetpack Compose and Media3. See [docs/development.md](docs/development.md) for
testing, signing and releases, and [CHANGELOG.md](CHANGELOG.md) for what changed in each version.

## Reporting a problem

[Open an issue](https://github.com/daviblro/own-music/issues/new/choose) with your OwnMusic version, phone model and
Android version. See [CONTRIBUTING.md](CONTRIBUTING.md) for what helps.

## License

OwnMusic is released under the [MIT License](LICENSE): use, change and share it freely. It includes parts by others under
their own licenses:

Fonts: Google Sans and Roboto Mono, both under the SIL Open Font License. Decoders: WavPack and the Monkey's Audio
SDK, both BSD-3-Clause. AutoEq data (fetched at run time) is MIT. Texts in [docs/licenses](docs/licenses).

---

OwnMusic is an independent project. Its screens and features are modelled on Oto Music
([docs/REA-SPEC.md](docs/REA-SPEC.md)), but it contains no code, images or branding from it and is not affiliated with
it.
