package app.musicplayer.data

import android.content.Context
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

private val Context.dataStore by preferencesDataStore("settings")

enum class ThemeMode { LIGHT, DARK, SYSTEM }

enum class HomeRow(val title: String) {
    SHORTCUTS("Shortcuts"),
    MIXES("For you"),
    PINNED("Pinned"),
    DAILY_MIXES("Daily mixes"),
    HIDDEN_GEMS("Hidden gems"),
    ON_REPEAT("On repeat"),
    TOP_TRACKS("Top tracks"),
    FORGOTTEN("Forgotten"),
    TOP_ALBUMS("Top albums"),
    TOP_ARTISTS("Top artists"),
    RECENTLY_ADDED("Recently added songs"),
    RECENT_ALBUMS("Recently played albums"),
    RECENT_ARTISTS("Recent Artists"),
    FAVORITES("Favorites"),
    STATS("Listening stats"),
    TRENDING("Trending up"),
    PLAYLISTS("Your playlists"),
}

enum class BottomTab(val title: String) { HOME("Home"), ALBUMS("Albums"), SONGS("Songs"), PLAYLISTS("Playlists"), ARTISTS("Artists"), GENRES("Genres"), FOLDERS("Folders"), QUEUE("Queue") }

enum class NowPlayingTheme(val title: String, val animated: Boolean = false) {
    DEFAULT("Default"), COLORED("Colored"), GRADIENT("Gradient"), BLUR("Blur"), GRADIENT_BLUR("Gradient Blur"),
    GLOW("Glow", true), MATERIAL_YOU("Material You"), SHIMMER("Shimmer", true), EDITORIAL("Editorial"), EDITORIAL_BLUR("Editorial Blur");

    val blurred get() = this == BLUR || this == GRADIENT_BLUR || this == EDITORIAL_BLUR
    val editorial get() = this == EDITORIAL || this == EDITORIAL_BLUR
}

enum class Palette(val title: String, val seed: Long) {
    OTO_CUSTOM("Custom", 0xFF1474E8), HUE("Hue", 0xFF6750A4), VIBRANT("Vibrant", 0xFFE8590C),
    MIST("Mist", 0xFF5F7D8C), GLOW("Glow", 0xFFD4A017), DEEP("Deep", 0xFF283593),
    SHIMMER("Shimmer", 0xFFB0458A), LIQUID("Liquid", 0xFF00897B), FOCUS("Focus", 0xFF2E7D32),
    EARBUD("Earbud", 0xFFC62828), NEUTRAL("Neutral", 0xFF757575),
}

data class AppSettings(
    val themeMode: ThemeMode = ThemeMode.DARK,
    val materialYou: Boolean = true,
    val amoled: Boolean = false,
    val palette: Palette = Palette.OTO_CUSTOM,
    val nowPlayingTheme: NowPlayingTheme = NowPlayingTheme.DEFAULT,
    val showSongInfo: Boolean = true,
    val showVolumeSlider: Boolean = false,
    val extraControls: Boolean = false,
    val tabs: List<BottomTab> = listOf(BottomTab.HOME, BottomTab.ALBUMS, BottomTab.SONGS, BottomTab.PLAYLISTS, BottomTab.ARTISTS),
    val homeRows: List<HomeRow> = HomeRow.entries.filter { it != HomeRow.TRENDING && it != HomeRow.PLAYLISTS },
    val showSeeAll: Boolean = true,
    val songSort: SortOrder = SortOrder(),
    val albumSort: SortOrder = SortOrder(),
    val albumSongSort: SortOrder = SortOrder(SortKey.TRACK),
    val artistSongSort: SortOrder = SortOrder(),
    val artistAlbumSort: SortOrder = SortOrder(SortKey.YEAR, false),
    val playlistSort: SortOrder = SortOrder(),
    val playlistsGrid: Boolean = true,
    /** Columns of the Playlists grid (2-5). */
    val playlistColumns: Int = 2,
    val artistSort: SortOrder = SortOrder(),
    val albumsGrid: Boolean = true,
    val artistsGrid: Boolean = true,
    val multipleArtists: Boolean = false,
    val artistSeparators: String = ",&;",
    /** Word separators, "|"-joined (e.g. "feat.|ft."). */
    val artistWords: String = "",
    val multipleGenres: Boolean = false,
    val genreSeparators: String = ",&;",
    val genreWords: String = "",
    val showAlbumArtist: Boolean = false,
    val alwaysFirstArtist: Boolean = false,
    val includeSingles: Boolean = true,
    val minDurationSec: Int = 0,
    /** Longest song shown, in seconds; 0 = no upper limit. */
    val maxDurationSec: Int = 0,
    val lastAddedIntervalDays: Int = 90,
    val recentlyPlayedIntervalDays: Int = 90,
    val cacheImages: Boolean = true,
    /** Album art from MediaStore (one picture per album) instead of each song's own embedded picture. */
    val mediaStoreArt: Boolean = false,
    val autoDownloadMeta: Int = 0,
    val lockscreenArt: Boolean = true,
    val blurLockscreen: Boolean = false,
    val fadeMs: Int = 0,
    val crossfadeSec: Int = 0,
    val gapless: Boolean = false,
    /** "enhanced" = in-app DSP chain, "system" = platform audio effects */
    val engine: String = "enhanced",
    val castResumeOnPhone: Boolean = false,
    val replayGainMode: Int = 0,
    val replayGainPreamp: Float = 0f,
    val replayGainPreampUntagged: Float = 0f,
    val autoPlay: Boolean = false,
    val keepShuffle: Boolean = false,
    /** Saving in the lyrics editor also writes the lyrics into the audio file. */
    val embedLyrics: Boolean = false,
    val duckOnFocusLoss: Boolean = true,
    val eqEnabled: Boolean = false,
    val eqBands: String = "",
    val eqPreset: String = "Flat",
    val bassBoost: Int = 0,
    val virtualizer: Int = 0,
    val loudness: Int = 0,
    val speed: Float = 1f,
    val pitch: Float = 1f,
    val lockPitch: Boolean = false,
    val autoBackup: Boolean = false,
    val backupFrequency: Int = 0,
    /** Plays APE, WavPack and DSD files through the bundled native decoder (applies on restart). */
    val customDecoder: Boolean = true,
    /** AutoEq headphone model ("" = no correction) and its parametric profile, see AutoEq.kt. */
    val autoEqName: String = "",
    val autoEqProfile: String = "",
    val autoEqEnabled: Boolean = true,
    val autoEqTarget: String = "NEUTRAL",
    /** Folders (SAF tree URIs, one per line) scanned for APE, WavPack and DSD files. */
    val extraFolders: List<String> = emptyList(),
    /** Folders whose songs make up the library (whitelist); empty = every folder. */
    val onlyFolders: List<String> = emptyList(),
)

class SettingsStore(private val context: Context, scope: CoroutineScope) {
    private object K {
        val theme = stringPreferencesKey("theme")
        val materialYou = booleanPreferencesKey("material_you")
        val amoled = booleanPreferencesKey("amoled")
        val palette = stringPreferencesKey("palette")
        val npTheme = stringPreferencesKey("np_theme")
        val songInfo = booleanPreferencesKey("song_info")
        val volume = booleanPreferencesKey("volume_slider")
        val extra = booleanPreferencesKey("extra_controls")
        val tabs = stringPreferencesKey("tabs")
        val homeRows = stringPreferencesKey("home_rows")
        val seeAll = booleanPreferencesKey("see_all")
        val songSort = stringPreferencesKey("song_sort")
        val albumSort = stringPreferencesKey("album_sort")
        val albumSongSort = stringPreferencesKey("album_song_sort")
        val artistSongSort = stringPreferencesKey("artist_song_sort")
        val artistAlbumSort = stringPreferencesKey("artist_album_sort")
        val playlistSort = stringPreferencesKey("playlist_sort")
        val playlistsGrid = booleanPreferencesKey("playlists_grid")
        val playlistColumns = intPreferencesKey("playlist_columns")
        val artistSort = stringPreferencesKey("artist_sort")
        val albumsGrid = booleanPreferencesKey("albums_grid")
        val artistsGrid = booleanPreferencesKey("artists_grid")
        val multiArtists = booleanPreferencesKey("multi_artists")
        val artistSep = stringPreferencesKey("artist_sep")
        val artistWords = stringPreferencesKey("artist_words")
        val genreWords = stringPreferencesKey("genre_words")
        val multiGenres = booleanPreferencesKey("multi_genres")
        val genreSep = stringPreferencesKey("genre_sep")
        val showAlbumArtist = booleanPreferencesKey("show_album_artist")
        val firstArtist = booleanPreferencesKey("first_artist")
        val singles = booleanPreferencesKey("singles")
        val minDur = intPreferencesKey("min_duration")
        val maxDur = intPreferencesKey("max_duration")
        val lastAdded = intPreferencesKey("last_added_days")
        val recentPlayed = intPreferencesKey("recent_played_days")
        val cache = booleanPreferencesKey("cache_images")
        val msArt = booleanPreferencesKey("mediastore_art")
        val autoMeta = intPreferencesKey("auto_meta")
        val lockArt = booleanPreferencesKey("lock_art")
        val blurLock = booleanPreferencesKey("blur_lock")
        val fade = intPreferencesKey("fade_ms")
        val crossfade = intPreferencesKey("crossfade")
        val gapless = booleanPreferencesKey("gapless")
        val engine = stringPreferencesKey("engine")
        val castResume = booleanPreferencesKey("cast_resume")
        val rgMode = intPreferencesKey("rg_mode")
        val rgPre = floatPreferencesKey("rg_preamp")
        val rgPreUntagged = floatPreferencesKey("rg_preamp_untagged")
        val autoPlay = booleanPreferencesKey("auto_play")
        val keepShuffle = booleanPreferencesKey("keep_shuffle")
        val embedLyrics = booleanPreferencesKey("embed_lyrics")
        val duck = booleanPreferencesKey("duck")
        val eqOn = booleanPreferencesKey("eq_on")
        val eqBands = stringPreferencesKey("eq_bands")
        val eqPreset = stringPreferencesKey("eq_preset")
        val bass = intPreferencesKey("bass")
        val virt = intPreferencesKey("virt")
        val loud = intPreferencesKey("loud")
        val speed = floatPreferencesKey("speed")
        val pitch = floatPreferencesKey("pitch")
        val lockPitch = booleanPreferencesKey("lock_pitch")
        val autoBackup = booleanPreferencesKey("auto_backup")
        val backupFreq = intPreferencesKey("backup_freq")
        val customDecoder = booleanPreferencesKey("custom_decoder")
        val autoEqName = stringPreferencesKey("autoeq_name")
        val autoEqProfile = stringPreferencesKey("autoeq_profile")
        val autoEqEnabled = booleanPreferencesKey("autoeq_enabled")
        val autoEqTarget = stringPreferencesKey("autoeq_target")
        val extraFolders = stringPreferencesKey("extra_folders")
        val onlyFolders = stringPreferencesKey("only_folders")
    }

    private val _state = MutableStateFlow(AppSettings())
    private val loaded = CompletableDeferred<Unit>()

    /** The current settings. Holds the defaults until the stored ones are read; see [awaitLoaded]. */
    val state: StateFlow<AppSettings> = _state.asStateFlow()

    init {
        scope.launch { context.dataStore.data.collect { p -> _state.value = read(p); loaded.complete(Unit) } }
    }

    /** The stored settings, waiting for them right after the app starts. */
    suspend fun awaitLoaded(): AppSettings { loaded.await(); return state.value }

    private fun read(p: Preferences): AppSettings {
        val d = AppSettings()
        return AppSettings(
            themeMode = p[K.theme]?.let { runCatching { ThemeMode.valueOf(it) }.getOrNull() } ?: d.themeMode,
            materialYou = p[K.materialYou] ?: d.materialYou,
            amoled = p[K.amoled] ?: d.amoled,
            palette = p[K.palette]?.let { runCatching { Palette.valueOf(it) }.getOrNull() } ?: d.palette,
            nowPlayingTheme = p[K.npTheme]?.let { runCatching { NowPlayingTheme.valueOf(it) }.getOrNull() } ?: d.nowPlayingTheme,
            showSongInfo = p[K.songInfo] ?: d.showSongInfo,
            showVolumeSlider = p[K.volume] ?: d.showVolumeSlider,
            extraControls = p[K.extra] ?: d.extraControls,
            tabs = p[K.tabs]?.split(',')?.mapNotNull { runCatching { BottomTab.valueOf(it) }.getOrNull() }?.ifEmpty { null } ?: d.tabs,
            homeRows = p[K.homeRows]?.split(',')?.mapNotNull { runCatching { HomeRow.valueOf(it) }.getOrNull() }?.ifEmpty { null } ?: d.homeRows,
            showSeeAll = p[K.seeAll] ?: d.showSeeAll,
            songSort = SortOrder.decode(p[K.songSort]),
            albumSort = SortOrder.decode(p[K.albumSort]),
            albumSongSort = p[K.albumSongSort]?.let(SortOrder::decode) ?: d.albumSongSort,
            artistSongSort = p[K.artistSongSort]?.let(SortOrder::decode) ?: d.artistSongSort,
            artistAlbumSort = p[K.artistAlbumSort]?.let(SortOrder::decode) ?: d.artistAlbumSort,
            playlistSort = SortOrder.decode(p[K.playlistSort]),
            playlistsGrid = p[K.playlistsGrid] ?: d.playlistsGrid,
            playlistColumns = (p[K.playlistColumns] ?: d.playlistColumns).coerceIn(2, 5),
            artistSort = SortOrder.decode(p[K.artistSort]),
            albumsGrid = p[K.albumsGrid] ?: d.albumsGrid,
            artistsGrid = p[K.artistsGrid] ?: d.artistsGrid,
            multipleArtists = p[K.multiArtists] ?: d.multipleArtists,
            artistSeparators = p[K.artistSep] ?: d.artistSeparators,
            artistWords = p[K.artistWords] ?: d.artistWords,
            genreWords = p[K.genreWords] ?: d.genreWords,
            multipleGenres = p[K.multiGenres] ?: d.multipleGenres,
            genreSeparators = p[K.genreSep] ?: d.genreSeparators,
            showAlbumArtist = p[K.showAlbumArtist] ?: d.showAlbumArtist,
            alwaysFirstArtist = p[K.firstArtist] ?: d.alwaysFirstArtist,
            includeSingles = p[K.singles] ?: d.includeSingles,
            minDurationSec = p[K.minDur] ?: d.minDurationSec,
            maxDurationSec = p[K.maxDur] ?: d.maxDurationSec,
            lastAddedIntervalDays = p[K.lastAdded] ?: d.lastAddedIntervalDays,
            recentlyPlayedIntervalDays = p[K.recentPlayed] ?: d.recentlyPlayedIntervalDays,
            cacheImages = p[K.cache] ?: d.cacheImages,
            mediaStoreArt = p[K.msArt] ?: d.mediaStoreArt,
            autoDownloadMeta = p[K.autoMeta] ?: d.autoDownloadMeta,
            lockscreenArt = p[K.lockArt] ?: d.lockscreenArt,
            blurLockscreen = p[K.blurLock] ?: d.blurLockscreen,
            fadeMs = p[K.fade] ?: d.fadeMs,
            crossfadeSec = p[K.crossfade] ?: d.crossfadeSec,
            gapless = p[K.gapless] ?: d.gapless,
            engine = p[K.engine] ?: d.engine,
            castResumeOnPhone = p[K.castResume] ?: d.castResumeOnPhone,
            replayGainMode = p[K.rgMode] ?: d.replayGainMode,
            replayGainPreamp = p[K.rgPre] ?: d.replayGainPreamp,
            replayGainPreampUntagged = p[K.rgPreUntagged] ?: d.replayGainPreampUntagged,
            autoPlay = p[K.autoPlay] ?: d.autoPlay,
            keepShuffle = p[K.keepShuffle] ?: d.keepShuffle,
            embedLyrics = p[K.embedLyrics] ?: d.embedLyrics,
            duckOnFocusLoss = p[K.duck] ?: d.duckOnFocusLoss,
            eqEnabled = p[K.eqOn] ?: d.eqEnabled,
            eqBands = p[K.eqBands] ?: d.eqBands,
            eqPreset = p[K.eqPreset] ?: d.eqPreset,
            bassBoost = p[K.bass] ?: d.bassBoost,
            virtualizer = p[K.virt] ?: d.virtualizer,
            loudness = p[K.loud] ?: d.loudness,
            speed = p[K.speed] ?: d.speed,
            pitch = p[K.pitch] ?: d.pitch,
            lockPitch = p[K.lockPitch] ?: d.lockPitch,
            autoBackup = p[K.autoBackup] ?: d.autoBackup,
            backupFrequency = p[K.backupFreq] ?: d.backupFrequency,
            customDecoder = p[K.customDecoder] ?: d.customDecoder,
            autoEqName = p[K.autoEqName] ?: d.autoEqName,
            autoEqProfile = p[K.autoEqProfile] ?: d.autoEqProfile,
            autoEqEnabled = p[K.autoEqEnabled] ?: d.autoEqEnabled,
            autoEqTarget = p[K.autoEqTarget] ?: d.autoEqTarget,
            extraFolders = p[K.extraFolders]?.split('\n')?.filter { it.isNotBlank() } ?: d.extraFolders,
            onlyFolders = p[K.onlyFolders]?.split('\n')?.filter { it.isNotBlank() } ?: d.onlyFolders,
        )
    }

    private val ioScope = scope

    private fun <T> set(key: Preferences.Key<T>, value: T) {
        ioScope.launch { context.dataStore.edit { it[key] = value } }
    }

    fun setTheme(v: ThemeMode) = set(K.theme, v.name)
    fun setMaterialYou(v: Boolean) = set(K.materialYou, v)
    fun setAmoled(v: Boolean) = set(K.amoled, v)
    fun setPalette(v: Palette) = set(K.palette, v.name)
    fun setNowPlayingTheme(v: NowPlayingTheme) = set(K.npTheme, v.name)
    fun setShowSongInfo(v: Boolean) = set(K.songInfo, v)
    fun setShowVolume(v: Boolean) = set(K.volume, v)
    fun setExtraControls(v: Boolean) = set(K.extra, v)
    fun setTabs(v: List<BottomTab>) = set(K.tabs, v.joinToString(",") { it.name })
    fun setHomeRows(v: List<HomeRow>) = set(K.homeRows, v.joinToString(",") { it.name })
    fun setShowSeeAll(v: Boolean) = set(K.seeAll, v)
    fun setSongSort(v: SortOrder) = set(K.songSort, v.encode())
    fun setAlbumSort(v: SortOrder) = set(K.albumSort, v.encode())
    fun setAlbumSongSort(v: SortOrder) = set(K.albumSongSort, v.encode())
    fun setArtistSongSort(v: SortOrder) = set(K.artistSongSort, v.encode())
    fun setArtistAlbumSort(v: SortOrder) = set(K.artistAlbumSort, v.encode())
    fun setPlaylistSort(v: SortOrder) = set(K.playlistSort, v.encode())
    fun setPlaylistsGrid(v: Boolean) = set(K.playlistsGrid, v)
    fun setPlaylistColumns(v: Int) = set(K.playlistColumns, v.coerceIn(2, 5))
    fun setArtistSort(v: SortOrder) = set(K.artistSort, v.encode())
    fun setAlbumsGrid(v: Boolean) = set(K.albumsGrid, v)
    fun setArtistsGrid(v: Boolean) = set(K.artistsGrid, v)
    fun setMultipleArtists(v: Boolean) = set(K.multiArtists, v)
    fun setArtistSeparators(v: String) = set(K.artistSep, v)
    fun setArtistWords(v: String) = set(K.artistWords, v)
    fun setGenreWords(v: String) = set(K.genreWords, v)
    fun setMultipleGenres(v: Boolean) = set(K.multiGenres, v)
    fun setGenreSeparators(v: String) = set(K.genreSep, v)
    fun setShowAlbumArtist(v: Boolean) = set(K.showAlbumArtist, v)
    fun setAlwaysFirstArtist(v: Boolean) = set(K.firstArtist, v)
    fun setIncludeSingles(v: Boolean) = set(K.singles, v)
    fun setMinDuration(v: Int) = set(K.minDur, v)
    fun setDurationRange(min: Int, max: Int) = ioScope.launch { context.dataStore.edit { it[K.minDur] = min; it[K.maxDur] = max } }
    fun setLastAddedInterval(v: Int) = set(K.lastAdded, v)
    fun setRecentlyPlayedInterval(v: Int) = set(K.recentPlayed, v)
    fun setCacheImages(v: Boolean) = set(K.cache, v)
    fun setMediaStoreArt(v: Boolean) = set(K.msArt, v)
    fun setAutoDownloadMeta(v: Int) = set(K.autoMeta, v)
    fun setLockscreenArt(v: Boolean) = set(K.lockArt, v)
    fun setBlurLockscreen(v: Boolean) = set(K.blurLock, v)
    fun setFade(v: Int) = set(K.fade, v)
    fun setCrossfade(v: Int) = set(K.crossfade, v)
    fun setGapless(v: Boolean) = set(K.gapless, v)
    fun setEngine(v: String) = set(K.engine, v)
    fun setCastResumeOnPhone(v: Boolean) = set(K.castResume, v)
    fun setReplayGainMode(v: Int) = set(K.rgMode, v)
    fun setReplayGainPreamp(v: Float) = set(K.rgPre, v)
    fun setReplayGainPreampUntagged(v: Float) = set(K.rgPreUntagged, v)
    fun setAutoPlay(v: Boolean) = set(K.autoPlay, v)
    fun setKeepShuffle(v: Boolean) = set(K.keepShuffle, v)
    fun setEmbedLyrics(v: Boolean) = set(K.embedLyrics, v)
    fun setDuck(v: Boolean) = set(K.duck, v)
    fun setEqEnabled(v: Boolean) = set(K.eqOn, v)
    fun setEqBands(v: List<Int>) = set(K.eqBands, v.joinToString(","))
    fun setEqPreset(v: String) = set(K.eqPreset, v)
    fun setBassBoost(v: Int) = set(K.bass, v)
    fun setVirtualizer(v: Int) = set(K.virt, v)
    fun setLoudness(v: Int) = set(K.loud, v)
    fun setSpeed(v: Float) = set(K.speed, v)
    fun setPitch(v: Float) = set(K.pitch, v)
    fun setLockPitch(v: Boolean) = set(K.lockPitch, v)
    fun setAutoBackup(v: Boolean) = set(K.autoBackup, v)
    fun setBackupFrequency(v: Int) = set(K.backupFreq, v)
    fun setCustomDecoder(v: Boolean) = set(K.customDecoder, v)
    fun setExtraFolders(v: List<String>) = set(K.extraFolders, v.joinToString("\n"))
    fun setOnlyFolders(v: List<String>) = set(K.onlyFolders, v.joinToString("\n"))
    fun setAutoEqEnabled(v: Boolean) = set(K.autoEqEnabled, v)
    fun setAutoEqTarget(v: String) = set(K.autoEqTarget, v)
    fun setAutoEq(name: String, profile: String) {
        ioScope.launch { context.dataStore.edit { it[K.autoEqName] = name; it[K.autoEqProfile] = profile } }
    }

    /** Raw preference snapshot used by backup (name -> "type:value"). */
    suspend fun exportAll(): Map<String, String> =
        context.dataStore.data.first().asMap().entries.associate { (k, v) ->
            val type = when (v) { is Boolean -> "b"; is Int -> "i"; is Float -> "f"; else -> "s" }
            k.name to "$type:$v"
        }

    suspend fun importAll(values: Map<String, String>) {
        context.dataStore.edit { p ->
            values.forEach { (name, tv) ->
                val type = tv.substringBefore(':'); val v = tv.substringAfter(':')
                when (type) {
                    "b" -> p[booleanPreferencesKey(name)] = v.toBoolean()
                    "i" -> v.toIntOrNull()?.let { p[intPreferencesKey(name)] = it }
                    "f" -> v.toFloatOrNull()?.let { p[floatPreferencesKey(name)] = it }
                    else -> p[stringPreferencesKey(name)] = v
                }
            }
        }
    }
}
