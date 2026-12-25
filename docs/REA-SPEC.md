# Reverse-engineering spec: Oto Music 5.1.8 (com.piyush.music)

Source: APKM bundle `com.piyush.music_5.1.8-280050108` (minSdk 28) plus runtime
observation on an Android 15 emulator (1080x1920 @ 480 dpi) with 12 tagged test MP3s.
This app is an independent re-implementation: no decompiled code, images, or branding
were copied. Only observed structure, behaviour and feature set are reproduced.

## Static findings

| Area | Observation |
|---|---|
| UI toolkit | Android Views + Material Components 3 (no Jetpack Compose classes in dex) |
| Images | Glide |
| Storage | Room (history, playlists, favourites), WorkManager (backups, metadata) |
| Playback | `MusicService` (MediaBrowserService, Android Auto + Cast options provider); two engines: "System (MediaPlayer)" and "Enhanced" (native `libaudiokit.so`, 10/16/32-band EQ, gapless) |
| Tags | native `libtaglib.so` (tag editor, lyrics embedding) |
| Other | Google Cast, Play Billing ("Oto Music+" one-time purchase), in-app review, 7 home-screen widgets, `ExternalPlayerActivity2` (open audio from other apps), shortcuts |
| Permissions | READ_MEDIA_AUDIO/IMAGES, POST_NOTIFICATIONS, FOREGROUND_SERVICE_MEDIA_PLAYBACK, BLUETOOTH_CONNECT, WAKE_LOCK, INTERNET |

The full English string table (~1000 entries) was extracted with `aapt dump --values resources`
and drives the feature list below.

## Screen map (observed)

* **Main shell**: rounded pill search bar on top (hamburger · "Search your music" · cast icon);
  bottom NavigationBar with 5 tabs: Home, Albums, Songs, Playlists, Artists (label only on
  selected tab, pill indicator). Mini player docked above the nav bar (art, title, artist,
  play/pause, thin progress line at bottom edge; swipe up opens the player, swipe down past half its
  height stops playback and clears the queue — a clone addition). Navigation drawer. Pages change with a fade through (Fragment 1.8 + Material transitions); the predictive
  back gesture scrubs that same fade through rather than the system default shrink.
* **Drawer**: hero header (current song art blurred background, art + title + artist), rows
  Library (count), Folders (count), Playing queue (count), Equalizer, Listening stats,
  Scan media, Settings; footer "Buy … Music+" card (omitted here — everything unlocked).
* **Home**: 4 round shortcut buttons (History blue, Favorites pink, Most played amber,
  Shuffle green) · horizontal carousel of large "mix" cards (For You Now / time-of-day mixes,
  Daily mixes) · "Recently added songs" (2-row horizontal grid of song chips, arrow → see all) ·
  "Recently played albums" · "Recent Artists" · Top artists/albums, Forgotten, etc. Rows can
  be reordered/hidden in settings.
* **Albums / Artists**: sort pill ("NAME ↑"), shuffle (albums), list/grid segmented toggle,
  2-column grid. Album card = rounded square art, overflow ⋮ top-right, play button
  bottom-left, title + artist below. Artist = circular image + name.
* **Songs**: sort pill + shuffle; rows with 56dp rounded art, title, "artist · mm:ss", ⋮.
  Now-playing row highlighted with accent title + animated bars.
* **Playlists**: empty state ("No playlists found" + hint) + FAB "+" (create / import m3u).
  Clone additions: grid of 2-5 columns (tap the selected grid button). A playlist can follow a folder
  chosen with the system folder picker (FAB "Playlist from folder", with a "Follow this folder" checkbox
  to copy the songs once instead; or "Follow a folder" / "Stop following folder" in its menu; optional
  subfolders). On every library rescan the songs still in
  the folder keep their order, ones that left are dropped and new ones are appended by path.
  "Turn into playlist" in the folder browser does this in one step for one or many folders (see Folders).
* **Song menu (bottom sheet)**: header (art, title, "artist · album", heart) then grouped
  cards: [Play next, Add to queue, Add to playlist, Pin to home] [Go to album, Go to artist,
  Go to album artist, Go to folder] [Tag editor, Edit lyrics] [Blacklist, Details, Share,
  Delete from device].
* **Now playing**: large rounded art, title, artist, controls row (repeat, prev, big circular
  play/pause, next, shuffle), seek bar with times, format line "MP3 · 128 kb/s · 44.1 kHz",
  bottom actions (lyrics, favourite, sleep timer, queue, more).
  - More menu: Equalizer, Speed & Pitch, Save playing queue, Clear playing queue, Go to …,
    Add to playlist, Tag editor, Edit lyrics…
  - Queue sheet "Up next": numbered art badges, ⋮, drag handle, current row highlighted.
  - Shuffle reorders the queue itself: the current song first, the rest in random order, so "Up next" is the
    real play order. Turning it off restores the earlier order (songs added meanwhile at the end). When the
    last song starts with shuffle on (repeat one excepted), the others are shuffled again after it, so it never ends.
  - Sleep timer sheet: "PLAYBACK / Sleep timer", circular dial (minutes), "STOPS AT hh:mm",
    preset chips 5m 10m 15m 30m 45m 1h 1h 30m, "Finish current song" switch, Cancel / Start.
  - Lyrics mode replaces art. It shows saved lyrics, else the better kind (word-synced > line-synced > plain) of the file's
    embedded lyrics tag and a sidecar .lrc, the tag on a tie; with none, "No embedded lyrics found · Tap to edit". The
    file's lyrics replace saved ones only when they are a better kind than both those and what the file had when they were
    saved (`LyricsEntity.fileKind`), so lyrics picked over better ones in the file stay.
    Synced view: Roboto bold 32sp / 37sp line height, centered; current line held at the vertical centre; other lines
    at 28% opacity; on each line change a ~1.6 s eased glide while the new line brightens and the old one dims;
    48dp top / 64dp bottom edge fades. Runs even with system animations off. Line times include the `[offset:]` tag.
    Word-synced lines (enhanced LRC, `[mm:ss.xx]<mm:ss.xx>word <mm:ss.xx>word<mm:ss.xx>`, the last time being the end of
    the line): the current line's words to come are at 50%, and each brightens as it is sung (80–350 ms). Spaces around
    the times are accepted too. One file can mix them with lines that only have a line time.
* **Edit lyrics** (clone's own design): no mini player; a dock with offset, seek bar, −3 s / play / +3 s and Stamp, which
  shrinks to one row above the keyboard. Two views of the same text: *Timing* (*Lines* while plain) and *Raw*.
  - Timing: a row per line, the playing one highlighted and kept a third of the way down; dragging the list stops that
    until **Follow** or Play. Tapping a row opens its tools without seeking: move to the current position (*This line*, or
    *This + all after*, which moves the timed lines below by as much), −0.1 s / +0.1 s, play from the line, edit, insert
    below, clear time, delete. Long-pressing a time sets that line to now. Repeated timestamps become separate lines.
  - Stamp times the picked line, else the first without a time, and moves to the next line with words.
  - Word times are only shown in Raw. They move with their line (This line, This + all after, ±0.1 s, Stamp, Time) and go with Clear time. When a
    line's text is edited, unchanged words keep their times, and so do changed ones if there are as many as before.
  - Offset: ±100 ms steps (hold to repeat), ±30 s, tap the value to type it. + shows lines later. Saved as the LRC
    `[offset:]` tag, whose sign is the opposite; line times never change, and times below zero are held at 00:00.
  - It controls the song being edited: if another one is loaded, Play adds the edited song after it and jumps there.
    While the screen is open, playback stops at the end of the song and doesn't crossfade.
  - Saving stores the text in the app and, with "Embed in audio file" on, in the file's tag too.
* **Search**: back arrow + text field, filter chips All/Songs/Albums/Artists/…, sections
  "RECENTLY PLAYED", results grouped "4 SONGS", "1 ALBUM" with matched text highlighted.
* **Album detail**: blurred art backdrop, centered art, title, "2018 · 4 Songs · 2m",
  artist card, Play all / Shuffle buttons, numbered song list; collapsing toolbar with art.
* **Artist detail**: full-bleed image with gradient, large name, chips (1 Album, 4 Songs,
  genre), Play all + shuffle + pin, Songs, Albums.
* **Folders**: file browser titled "Files" (N Songs), breadcrumb from the home directory, sub-folders
  then songs; "Set home directory" toolbar button.
  Clone additions: long-press selects folders (Play next, Add to queue, Add to playlist, Blacklist, Select all).
  "Turn into playlist" makes a playlist that follows the folder and its subfolders. It reuses the playlist already
  following that folder, else one with the folder's name (asking first if that would drop songs from outside the
  folder); if that name belongs to a playlist following another folder, the new one is named "Folder (Parent)".
* **Listening stats**: Week/Month/All time segmented; total listening card; streak card;
  top artist card; "When you listen" heatmap (days × Night/Early/Morn/Midday/Eve/Late);
  Top songs/albums/artists.
* **Equalizer**: "10 BANDS · ±12 DB", big title, vertical band sliders (scrollable), presets
  chips (Flat, Acoustic, Bass Booster, Bass Reducer, …), cards for Bass boost, Surround
  sound, Volume boost; toggle + system EQ shortcut in the toolbar.
* **Settings**: large title, "Find a setting" search, grouped cards:
  LOOK & FEEL (Themes & Colors, Now playing, Customization) · CONTENT (Library, Playlists,
  Images) · PLAYBACK (Audio) · APP (Backup & restore, About). Sub-pages documented by their
  observed rows (theme Light/Dark/System, Material You, AMOLED; fade, crossfade, gapless,
  ReplayGain; tabs/home-rows management; blacklist, whitelist (clone addition: only these folders make up the library); multi-artist separators; backups …).

## Shell integration (observed via `dumpsys`)

* 7 home-screen widgets (card, coloured card, MD2/MD3/MD4/MD5, text, text with image). Minimum
  sizes 250x40, 250x80, 250x60, 110x110, 160x120, 160x80, 160x80 dp.
* 4 static launcher shortcuts: Shuffle, Most played, Favorites, Search.

## Clone: implementation notes

| Oto | This app |
|---|---|
| Views + MDC3 | Jetpack Compose Material 3 |
| MusicService + MediaPlayer / native engine | Media3 ExoPlayer in a `MediaLibraryService` (Android Auto browse tree, media buttons, playback resumption) |
| native EQ (`libaudiokit`) | `EffectsProcessor`, a Media3 `AudioProcessor` with 10/16/32 peaking bands, bass boost, surround, volume boost |
| `libtaglib` | jaudiotagger (tag editor, embedded lyrics and covers) written back through `MediaStore.createWriteRequest`; it has no Opus support, so `OpusTags` reads the lyrics of .opus files and their tags can't be edited |
| library names | MediaStore, whose scanner sometimes guesses a tag's encoding wrong; `ScannedNames` corrects garbled UTF-8 and checks names outside Latin-1 against the file's ID3 tag |
| custom decoder (APE, WV, DSD) | `libaudiodecoders` (vendored WavPack and Monkey's Audio SDK, own DSD decimator) behind a Media3 extractor; files come from SAF "Extra formats folders" |
| AutoEq | AutoEq parametric profiles from the AutoEq GitHub repository, applied as biquads before the EQ |
| tag/cover download | MusicBrainz, Deezer and iTunes search; MusicBrainz Cover Art Archive |
| Glide | Coil 3 (+ Deezer artist images) |
| Room / WorkManager | Room + DataStore; automatic backups run on app start when due |
| Product Sans | Google Sans (OFL) and Roboto Mono (OFL) |

Measurements were taken from UI-automator dumps of both apps on the same emulator
(density 3.0) and compared in dp.

### Playback engines, crossfade and Cast

* **Enhanced** engine: the in-app DSP chain (`EffectsProcessor`) with 10/16/32 bands.
  **System** engine: the same EQ, bass, surround and loudness settings applied through the
  platform `android.media.audiofx` effects on the player's audio session.
* Crossfade runs two decoders: a second ExoPlayer keeps playing the outgoing track and fades
  out while the main player has moved to the next track and fades in. The second one is prepared
  up to 2 s ahead and the main player only moves on once it is playing; when it isn't ready in time the track plays to
  its end. How late it starts is measured and remembered. Other track changes don't fade.
* Gapless: ExoPlayer joins queued tracks without a gap by itself. The setting also trims silence
  below -60 dB, only in the last 10 s and the first 3 s of a track, never inside it.
* Cast uses Media3 `CastPlayer` with the default receiver. A small HTTP server on the phone
  (`LocalMediaServer`, random per-session token, Range support) serves the songs and artwork to
  the Cast device. Queue, position and play state move both ways; "Continue on this phone when
  casting ends" controls whether playback resumes locally.
* Widgets have a favourite button that toggles the current song.
* A track that can't be played is skipped with a message, up to a few in a row. *Auto play* reacts to wired, USB and
  Bluetooth outputs being connected.

### Library data

* Songs are known by their MediaStore id (extra formats: a negative hash of the document id). Every scan stores each
  song's path, size and length (`SongRefEntity`); when a song turns up under another id, `SongRelink` moves its
  playlist places, favorite, history, lyrics and pin, and the queue follows. An id that now belongs to a different file
  has its data set aside until the song is back.
* Backups hold settings, playlists (with followed folders), favorites, history, lyrics, pins and the blacklist, with
  songs by path so they fit another phone; a song that can't be found right now goes in under its last known path. Restoring merges, and lists what wasn't found.
* Tags are written to a copy first; a write that was cut short is finished or undone at the next start.

### Known differences

* No lock-screen art, blur or image-cache switches: Android draws the media controls and the cover cache is always on.
* Sharing is limited to 500 songs at a time (the system's limit for one intent).
* Now playing has its own landscape layout (artwork or lyrics left, controls right).
* No Play Billing: every paid feature is unlocked and the drawer's purchase card is omitted. The Music+ features
  (32-band EQ, AutoEq, custom decoder, tags and covers download) are all included.
* Oto's decoder also covers Opus and FLAC; here those use Android's own decoders. DSD is converted to PCM (no DoP).
* Visual identity is this app's own (OwnMusic): icons, widget artwork, launcher icon and font
  (Google Sans instead of the proprietary Product Sans) are not copied from Oto.
* Compared screen by screen with Oto premium. AutoEq's Bass+, Treble+ and V-shape targets are this app's own
  shelf filters, since Oto's target curves are not published.
* **Settings › About › Changelog** follows Oto's sheet: version card with counts, tagged highlights, *Show all*, and
  *Earlier releases* on a timeline (filled dot: stable, ring: pre-release). Oto picks its highlights by hand; here
  they are the first six entries with every category represented. The card says *Installed* instead of *Latest*. The
  update pop-up uses the same card, with any versions in between below it.
* Cast was verified up to device discovery on the emulator (no Cast device was available on
  that network); streaming to a real speaker or TV has not been tested.
