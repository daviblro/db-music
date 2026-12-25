# Changelog

What changed in each release, for the people using the app. The release workflow publishes the section of the
version being released as its release notes (on the release page and in the app's changelog), and refuses
to release a version that has no section here.

The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/); versions follow
[Semantic Versioning](https://semver.org/spec/v2.0.0.html). The rules for writing entries are in `AGENTS.md`
(*Changelog*).

## Unreleased

## [0.2.0] - 2026-12-25

### Added

- Playlists, favorites, history, lyrics and pins stay with a song when its file is moved to another folder or renamed.
- **Now playing** has a layout for landscape, with the artwork or lyrics on the left and the controls on the right, and
  a slow swipe down closes it too.
- **Settings › Backup & restore:** backups also include lyrics, pins and songs that are hidden or on a card that
  is out. Restoring twice no longer duplicates anything, songs that weren't found are reported, and the page shows when
  the last automatic backup ran or why it failed.
- **Edit lyrics** keeps your unsaved changes if Android closes the app while you are away.
- **Settings › Find a setting** finds single settings, not only pages.
- **Include Singles** in the albums list, folders you can jump back to from the path on top in **Folders**, and a choice
  of artist in *Go to artist* when a song has several.
- Songs in DSF files show their title, artist and album, and APE, WavPack and DSF albums are ordered by disc.
- TalkBack describes the player's controls, the equalizer and the sliders in settings.

### Changed

- The next song in the queue plays when one can't be played, with a message, instead of the music stopping.
- **Equalizer:** changing **EQ Band Count** keeps the shape of your curve.
- **Favorites** starts with the songs you added last, and genres that differ only in capitals, such as *Rock* and
  *rock*, are one.
- Search finds names with accents when you type them without, and accented names are sorted along with their letter.
- Lists use more columns in landscape, and rows grow with a large font size.
- **Settings › Images › Clear image cache** also clears the saved song covers and artist pictures.
- Sharing is limited to 500 songs at a time, as Android can't pass on more.

### Removed

- The lock screen album art, blur album cover and cache images switches, which did nothing.

### Fixed

- Songs no longer skip in quiet parts while **Gapless playback** is on in **Settings › Audio**. It now only removes
  silence where one song ends and the next begins.
- The app keeps more audio ready while playing, so a busy phone is less likely to make a song stutter.
- **Crossfade:** the ending song no longer cuts out for a moment when the next one comes in, and skipping to another
  song starts it at full volume.
- **ReplayGain:** pausing and resuming no longer makes a song louder, and the next song starts at its own volume.
- **Equalizer:** changing one band no longer puts the others back as they were, and adjusting it while a song plays no
  longer clicks.
- **Sleep timer:** it stops at the right moment also when it waits for the song to end, and its page shows when a
  running timer will stop the music.
- **Auto play** in **Settings › Audio** also works with Bluetooth and USB headphones.
- **Casting:** the repeat mode carries over to the device, and songs keep coming with the phone's screen off.
- **Tag editor:** only the fields you changed are written, so songs with several artists or genres keep them all. A
  save that is interrupted no longer damages the file, going back asks before discarding changes, and files that can't
  be edited say so.
- New covers and edited titles show at once everywhere, also in the notification. Pictures taken sideways are upright,
  and artists no longer get the photo of another artist with a similar name.
- **Now playing:** text is readable on every background in the light theme, the seek bar goes to the right place after
  the song has changed, and lyrics no longer show the previous song's text for a moment.
- **Now playing › Queue:** tapping, moving and removing act on the song you touched when the queue has songs that are
  hidden from the library, and reopening the app continues with the right song.
- **Playlists:** sorting no longer removes songs that are hidden from the library at that moment, quick edits in a row
  are all kept, and *Remove from playlist* removes only the copy you touched when a song is in it twice.
- Importing playlist files (.m3u) finds songs with accents and with paths relative to the playlist.
- Playlists that follow a folder no longer lose songs while the memory card is out.
- **Listening stats** uses your local time for days and hours.
- **Widgets:** previous, next and play work while the app is closed, and covers are no longer stretched.
- Rotating the phone no longer closes **Now playing**, the queue or an editor, and no longer starts a song opened from
  another app again.
- The app no longer crashes on **Home** or in the artists list when an artist's name is written with different capitals
  or shares songs with another artist.
- Damaged APE, WavPack and DSD files no longer crash the app or hold up the library scan.
- Buttons and text no longer hide behind a camera cutout or the navigation bar in landscape, and the status bar's icons
  are visible in the light theme.
- **Home** and **Listening stats** no longer make the app hang for a moment with a large library.

### Security

- Updates are only installed when the release has a checksum and the download matches it.

## [0.1.17] - 2026-12-23

### Added

- **Edit lyrics:** move a line and everything after it to the current moment of the song in one tap. Find where the
  singing starts, tap the first line, then **This + all after**, and the rest of the lyrics follow.

### Changed

- **Edit lyrics:** tapping a line no longer jumps the song to it, so you can set the line to the moment you are at. Use
  the new play button under the line to play from there.

## [0.1.16] - 2026-12-23

### Added

- **Folders › Turn into playlist** makes a playlist from a folder in one tap. The playlist follows the folder, so songs
  you add to or remove from it show up in the playlist too. If a playlist with that name exists, it is updated instead.
- **Folders:** long-press a folder to select several, then turn each one into its own playlist, add them to the queue or
  a playlist, or blacklist them.
- **Settings › Library** has a **Whitelist**: choose folders such as Music, and only songs in them and their subfolders
  appear in your library.

### Fixed

- Going back while the side menu is open now closes the menu instead of leaving the app.
- Blacklisting a folder no longer also hides other folders whose names start the same way, such as *Music 2* when you
  blacklist *Music*.

## [0.1.15] - 2026-12-23

### Fixed

- Song, artist and album names with accents or symbols no longer show wrong characters, such as *EssÃªncia* for
  *Essência* or *Tităs* for *Titãs*. The files were fine: Android misread some of them, and the app now corrects that.

## [0.1.14] - 2026-12-22

### Added

- **Now playing › Lyrics:** word-synced lyrics (enhanced LRC) light up word by word as the song plays. Songs or lines
  that only have a time per line look the same as before.
- **Edit lyrics** understands word-synced lyrics: the times of the words are kept when you edit a line's text, and move
  along when you change its time or the offset. **Search online** offers word-synced lyrics for songs that have them.

### Changed

- **Now playing › Lyrics** and **Edit lyrics** use the best lyrics a song comes with, word-synced first, then synced,
  then plain. If a song's file gets a better kind than the lyrics you saved in the app, the file's are shown.

### Fixed

- **Now playing › Lyrics** and **Edit lyrics** now show the lyrics stored in `.opus` files.

## [0.1.13] - 2026-12-22

### Changed

- The app is now called **OwnMusic** (it was DLMusic, then briefly DB Music on GitHub), on the home screen, in
  **Settings › About** and in the names of new backup files. It installs as a normal update: your library data,
  playlists and settings stay, and backups made under the old names, or by Oto Music, can still be restored.

### Fixed

- **Settings › Backup & restore**: automatic backups are now made when you open the app and one is due. Before, they
  were almost never made.

## [0.1.12] - 2026-12-22

### Changed

- **Settings › About › Changelog** opens inside the app instead of on GitHub, and works offline. It shows the
  installed version with its highlights and every earlier release on a timeline, and tapping a highlighted screen
  name in it opens that screen.
- The pop-up for a new version has the same layout and also lists any versions in between. The download, its
  progress and any error now stay in that pop-up.
- After an update, the app shows the full changelog instead of a short text.

## [0.1.11] - 2026-12-22

### Changed

- The app is now called **DLMusic** and has a new icon, on the home screen, in **Settings › About** and in
  notifications. It installs as a normal update, and your library data, playlists and settings stay as they are.
- On Android 13 and later, the icon follows your wallpaper colors when themed icons are turned on.

## [0.1.10] - 2026-12-21

### Added

- **Edit lyrics:** play the song while you edit, with a seek bar and 3-second jumps, and see synced lyrics follow it
  live. Tap a line to jump to it, set it to the current time, nudge it by 0.1 s, or edit, add and delete lines.
- **Edit lyrics:** time plain lyrics by tapping **Stamp** as each line starts.
- **Edit lyrics:** an offset with − / + buttons shows all lines earlier or later. The original times are kept, so it
  can be changed or reset at any time.
- **Edit lyrics:** undo and redo, and a question before leaving with unsaved changes.

### Changed

- **Edit lyrics** has more room for the text. Writing the lyrics into the audio file is now a switch in its ⋮ menu
  instead of a question after every save.

### Fixed

- **Now playing › Lyrics:** the offset stored in some synced lyrics files is no longer ignored.

## [0.1.9] - 2026-12-20

### Fixed

- **Shuffle:** the queue is now shuffled too, so *Up next* shows the songs in the order they will play.
  Shuffle no longer stops partway through the queue (where even Next did nothing); after the last song it
  shuffles everything again and keeps going.

## [0.1.8] - 2026-12-19

### Changed

- **Now playing › Lyrics:** synced lyrics are larger, bold and centered, with the current line kept in the middle.
  Each new line glides into place and slowly brightens while the others dim, and the edges fade out.
- **Back gesture:** with gesture navigation, swiping back plays the same fade between pages as the back button,
  following your finger, instead of shrinking the page.

## [0.1.7] - 2026-12-19

### Fixed

- **Now playing › Lyrics** shows lyrics embedded in the song file (plain or synced), instead of saying none were
  found. **Edit lyrics** also starts from them.

## [0.1.6] - 2026-12-18

### Added

- **Playlists:** the grid can show 2, 3, 4 or 5 columns. With the grid on, tap the grid button to choose.
- **Playlists › + › Playlist from folder** has a *Follow this folder* checkbox. Untick it to copy the folder's songs
  once without keeping the playlist in step with the folder.

### Changed

- **Playlists:** the + button is smaller.
- Choosing a folder for a playlist now opens the system folder picker instead of a list of folders.

## [0.1.5] - 2026-12-18

### Added

- **Mini player:** swipe it down to stop playback and clear the queue, so it goes away.
- **Playlists:** a playlist can follow a folder, so songs added to, removed from or edited in that folder update it
  automatically. Use **Playlists › + › Playlist from folder**, or **Follow a folder** in a playlist's menu. Backups
  keep the link.

## [0.1.4] - 2026-12-18

### Changed

- The About page has a new layout: an app card with the version and project links, then Updates and Support sections.
- Moving between pages now uses a quick fade-through animation, in both directions.
- The automatic update check now runs every time the app is opened (at most once an hour) instead of only when the app process starts.

### Fixed

- Deleting a playlist from its menu did nothing: the confirmation never appeared. Choose artwork and Save as file from the same menu had the same problem.
- A failed automatic update check no longer delays the next one by half a day.
- The Open source licences row on the About page now opens the list of libraries.

## [0.1.3] - 2026-12-18

### Added

- A Queue tab can be added to the bottom bar, and the home screen has new rows: Daily mixes, Hidden gems,
  On repeat, Favorites, Listening stats and Trending up. The For you row gains a Rediscover mix.
- AutoEq shows the correction curve, can be switched off without losing the profile, and offers Neutral, Bass+,
  Treble+ and V-shape targets. The headphone list can be filtered by Over-ear, IEM and Earbud.
- The sleep timer can fade the music out over its last 10 seconds.
- Playlists tab: Favorites and History cards, sort and grid or list view, M3U import, device playlists, and a menu
  on every playlist (rename, choose artwork, save as file, pin to home).
- Album, artist and playlist pages have Oto's menus: sort songs and albums, choose artwork, share, edit tags for
  a whole album, remove duplicates.
- Lyrics editor: paste, search LRCLIB for plain or synced lyrics, or open a .lrc, .ttml or .txt file.
- ReplayGain is applied, with separate preamps for tagged and untagged songs.
- Song details show the format, sample rate, bit depth, channels, file, artwork and tags. Hi-Res Lossless files
  are marked on the now playing screen.
- Now playing themes Colored, Glow, Material You, Shimmer, Editorial and Editorial Blur, chosen from previews.
- Search suggests a close match ("Did you mean?") when nothing is found.
- Adding songs a playlist already has asks before adding them again.
- Artist and genre separators can be words as well as symbols, and the drawer has an About entry.
- Long-press a song to select several: play them next, add them to the queue or a playlist, share or delete them,
  or select the whole list.
- Listening stats show your sessions (count, average and longest), top albums as covers and a Genres breakdown.
  The home screen's Listening stats card shows plays, time listened, tracks explored and your top track.

### Changed

- Settings choices, sort options, the tab bar and the home rows open as bottom sheets laid out like Oto Music.
- The equalizer allows ±15 dB with the Enhanced engine.
- "Lower volume on focal loss" replaces Audio ducking; when it is off, the music pauses instead.
- The blacklist page is called Hidden folders.
- The cast sheet is called Cast audio and names the local output: Phone speaker, or Headphones when they are
  connected.
- Long-pressing a song selects it instead of opening its menu; the menu stays on the ⋮ button.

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

[0.2.0]: https://github.com/daviblro/own-music/releases/tag/v0.2.0
[0.1.17]: https://github.com/daviblro/own-music/releases/tag/v0.1.17
[0.1.16]: https://github.com/daviblro/own-music/releases/tag/v0.1.16
[0.1.15]: https://github.com/daviblro/own-music/releases/tag/v0.1.15
[0.1.14]: https://github.com/daviblro/own-music/releases/tag/v0.1.14
[0.1.13]: https://github.com/daviblro/own-music/releases/tag/v0.1.13
[0.1.12]: https://github.com/daviblro/own-music/releases/tag/v0.1.12
[0.1.11]: https://github.com/daviblro/own-music/releases/tag/v0.1.11
[0.1.10]: https://github.com/daviblro/own-music/releases/tag/v0.1.10
[0.1.9]: https://github.com/daviblro/own-music/releases/tag/v0.1.9
[0.1.8]: https://github.com/daviblro/own-music/releases/tag/v0.1.8
[0.1.7]: https://github.com/daviblro/own-music/releases/tag/v0.1.7
[0.1.6]: https://github.com/daviblro/own-music/releases/tag/v0.1.6
[0.1.5]: https://github.com/daviblro/own-music/releases/tag/v0.1.5
[0.1.4]: https://github.com/daviblro/own-music/releases/tag/v0.1.4
[0.1.3]: https://github.com/daviblro/own-music/releases/tag/v0.1.3
[0.1.2]: https://github.com/daviblro/own-music/releases/tag/v0.1.2
[0.1.1]: https://github.com/daviblro/own-music/releases/tag/v0.1.1
[0.1.0]: https://github.com/daviblro/own-music/releases/tag/v0.1.0
