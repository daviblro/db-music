# Changelog

What changed in each release, for the people using the app. The release workflow publishes the section of the
version being released as its release notes (on the release page and in the app's *What's new* dialog), and refuses
to release a version that has no section here.

The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/); versions follow
[Semantic Versioning](https://semver.org/spec/v2.0.0.html). The rules for writing entries are in `AGENTS.md`
(*Changelog*).

## Unreleased

## [0.1.2] - 2026-12-18

### Added

- Restore can read Oto Music backups (.otobak.zip): playlists, favorites, pinned folders, play history and the
  settings that have a match here.
- The Library settings have a duration range with a maximum length, and the artist and genre separators are shown
  as their own rows.
- Folders can be pinned to the home screen.

### Changed

- The Folders screen matches Oto Music: plain folder icons, a menu on each folder, a play button and a breadcrumb
  that reaches the top folder even when a home directory is set.

### Fixed

- The "Use MediaStore provided artworks" switch now changes which covers are shown. It is off by default.

## [0.1.1] - 2026-12-18

### Fixed

- Songs show their own cover art. Songs without an album tag in the same folder all showed the same cover.
- Imported playlists keep the name of the .m3u file, and their cover is the first song's own art.

## [0.1.0] - 2026-12-18

### Added

- First release: a local music player with library tabs (home, albums, songs, playlists, artists, genres and a
  folder browser), the now-playing screen with queue, lyrics and sleep timer, and listening stats.
- **Equalizer** with 10, 16 or 32 bands, presets, bass boost, surround and volume boost, and a choice of
  playback engine in **Settings › Audio**.
- **Tag editor** and **lyrics editor** that save into the song file. The tag editor can download tags from
  MusicBrainz, Deezer or iTunes, and change, fetch or remove the song's cover.
- Crossfade, fade on play/pause, gapless playback and ReplayGain in **Settings › Audio**.
- Play on Cast speakers and TVs from the cast button on the home screen.
- Seven home-screen widgets and launcher shortcuts for shuffle, most played, favorites and search.
- Backup and restore of playlists, favorites, history and settings, by hand or on a schedule.
- **AutoEq** headphone correction on the **Equalizer** screen: pick your headphones from thousands of measured
  models and their correction curve is applied before your own EQ settings.
- Plays Monkey's Audio (APE), WavPack and DSD (DSF, DFF) files. Android doesn't list these formats in its music
  library, so add the folders that hold them in **Settings › Library › Extra formats folders**. The decoder can be
  turned off in **Settings › Audio**.
- **Fetch cover art** in an album's menu finds the album's cover on the MusicBrainz Cover Art Archive and shows it
  in the app without changing the files.
- **Settings › About › Check for updates** installs new versions from inside the app, and a *What's new* dialog
  after an update shows what changed.

[0.1.0]: https://github.com/daviblro/music-player/releases/tag/v0.1.0
