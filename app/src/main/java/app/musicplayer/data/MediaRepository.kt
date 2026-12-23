package app.musicplayer.data

import android.content.ContentResolver
import android.content.Context
import android.database.ContentObserver
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import app.musicplayer.data.db.MusicDao
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

data class Library(
    val songs: List<Song> = emptyList(),
    val albums: List<Album> = emptyList(),
    val artists: List<Artist> = emptyList(),
    val albumArtists: List<Artist> = emptyList(),
    val genres: List<Genre> = emptyList(),
    val folders: List<Folder> = emptyList(),
    val loaded: Boolean = false,
) {
    val byId: Map<Long, Song> by lazy { songs.associateBy { it.id } }
    fun album(id: Long) = albums.firstOrNull { it.id == id }
    fun artist(name: String) = artists.firstOrNull { it.name.equals(name, true) }
        ?: albumArtists.firstOrNull { it.name.equals(name, true) }
}

class MediaRepository(
    private val context: Context,
    private val dao: MusicDao,
    private val settings: SettingsStore,
    private val scope: CoroutineScope,
) {
    private val raw = MutableStateFlow<List<Song>>(emptyList())
    private val loaded = MutableStateFlow(false)

    private data class LibOpts(
        val multiArtists: Boolean, val artistSep: String, val artistWords: String, val multiGenres: Boolean, val genreSep: String, val genreWords: String,
        val minDur: Int, val maxDur: Int, val singles: Boolean, val onlyFolders: List<String>,
    )

    val library: StateFlow<Library> = combine(
        raw, loaded, dao.blacklist(),
        settings.state.map {
            LibOpts(it.multipleArtists, it.artistSeparators, it.artistWords, it.multipleGenres, it.genreSeparators, it.genreWords, it.minDurationSec, it.maxDurationSec, it.includeSingles, it.onlyFolders)
        }.distinctUntilChanged(),
    ) { songs, isLoaded, blacklist, o ->
        build(songs, blacklist, o, isLoaded)
    }.stateIn(scope, SharingStarted.Eagerly, Library())

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) { refresh() }
    }

    init {
        context.contentResolver.registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, observer)
        // Picking or removing an extra formats folder rescans.
        scope.launch {
            var first = true
            settings.state.map { it.extraFolders }.distinctUntilChanged().collect { if (!first) refresh(); first = false }
        }
    }

    fun refresh() {
        scope.launch {
            // The stored settings decide which folders and songs count, so a loaded library must be based on them
            val extraFolders = settings.awaitLoaded().extraFolders
            raw.value = withContext(Dispatchers.IO) {
                val media = ScannedNames.repair(runCatching { query(context.contentResolver) }.getOrDefault(emptyList()))
                val paths = media.mapTo(HashSet()) { it.path }
                // Files a folder grant found that MediaStore does not already list as audio
                val extra = runCatching { ExtraFormats.scan(context, extraFolders) }.getOrDefault(emptyList())
                media + extra.filter { it.path !in paths }
            }
            loaded.value = true
        }
    }

    /** "Scan media": asks the system scanner to rescan the music folders, then reloads. */
    fun scanMedia(onDone: (Int) -> Unit = {}) {
        scope.launch(Dispatchers.IO) {
            val roots = listOf(
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_MUSIC),
                Environment.getExternalStoragePublicDirectory(Environment.DIRECTORY_DOWNLOADS),
            )
            val files = roots.flatMap { r -> r.walkTopDown().filter { it.isFile }.map(File::getAbsolutePath).toList() }
            if (files.isEmpty()) { refresh(); withContext(Dispatchers.Main) { onDone(0) }; return@launch }
            MediaScannerConnection.scanFile(context, files.toTypedArray(), null) { _, _ -> }
            kotlinx.coroutines.delay(1500)
            refresh()
            withContext(Dispatchers.Main) { onDone(files.size) }
        }
    }

    private fun query(cr: ContentResolver): List<Song> {
        val cols = mutableListOf(
            MediaStore.Audio.Media._ID, MediaStore.Audio.Media.TITLE, MediaStore.Audio.Media.ARTIST,
            MediaStore.Audio.Media.ALBUM, MediaStore.Audio.Media.ALBUM_ID, MediaStore.Audio.Media.ARTIST_ID,
            MediaStore.Audio.Media.DURATION, MediaStore.Audio.Media.TRACK, MediaStore.Audio.Media.YEAR,
            MediaStore.Audio.Media.DATA, MediaStore.Audio.Media.DATE_ADDED, MediaStore.Audio.Media.DATE_MODIFIED,
            MediaStore.Audio.Media.SIZE, MediaStore.Audio.Media.MIME_TYPE, MediaStore.Audio.Media.COMPOSER,
            "album_artist",
        )
        val hasGenre = Build.VERSION.SDK_INT >= 30
        if (hasGenre) { cols += MediaStore.Audio.Media.GENRE; cols += MediaStore.Audio.Media.BITRATE }
        val out = ArrayList<Song>()
        cr.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cols.toTypedArray(),
            "${MediaStore.Audio.Media.IS_MUSIC} != 0 OR ${MediaStore.Audio.Media.MIME_TYPE} LIKE 'audio/%'",
            null, null,
        )?.use { c ->
            fun s(n: String) = c.getColumnIndex(n).let { if (it >= 0) c.getString(it) else null }
            fun l(n: String) = c.getColumnIndex(n).let { if (it >= 0) c.getLong(it) else 0L }
            while (c.moveToNext()) {
                val artist = s(MediaStore.Audio.Media.ARTIST).orUnknown()
                out += Song(
                    id = l(MediaStore.Audio.Media._ID),
                    title = s(MediaStore.Audio.Media.TITLE) ?: "Unknown",
                    artist = artist,
                    album = s(MediaStore.Audio.Media.ALBUM).orUnknown(),
                    albumId = l(MediaStore.Audio.Media.ALBUM_ID),
                    albumArtist = s("album_artist")?.takeIf { it.isNotBlank() } ?: artist,
                    artistId = l(MediaStore.Audio.Media.ARTIST_ID),
                    duration = l(MediaStore.Audio.Media.DURATION),
                    track = l(MediaStore.Audio.Media.TRACK).toInt(),
                    year = l(MediaStore.Audio.Media.YEAR).toInt(),
                    path = s(MediaStore.Audio.Media.DATA) ?: "",
                    dateAdded = l(MediaStore.Audio.Media.DATE_ADDED) * 1000,
                    dateModified = l(MediaStore.Audio.Media.DATE_MODIFIED) * 1000,
                    size = l(MediaStore.Audio.Media.SIZE),
                    mimeType = s(MediaStore.Audio.Media.MIME_TYPE) ?: "",
                    genre = if (hasGenre) s(MediaStore.Audio.Media.GENRE) ?: "" else "",
                    composer = s(MediaStore.Audio.Media.COMPOSER) ?: "",
                    bitrate = if (hasGenre) l(MediaStore.Audio.Media.BITRATE).toInt() else 0,
                )
            }
        }
        return out
    }

    private fun String?.orUnknown() = if (this.isNullOrBlank() || this == "<unknown>") "Unknown" else this

    private fun split(value: String, enabled: Boolean, seps: String, words: String = ""): List<String> =
        if (!enabled) listOf(value) else NameSplitter.split(value, seps, words)

    private fun build(all: List<Song>, blacklist: List<String>, o: LibOpts, isLoaded: Boolean): Library {
        val songs = all.filter { s ->
            s.duration >= o.minDur * 1000L && (o.maxDur <= 0 || s.duration <= o.maxDur * 1000L) && isListed(s.path, o.onlyFolders, blacklist)
        }
        val albums = songs.groupBy { it.albumId }.map { (id, list) ->
            val sorted = list.sortedWith(compareBy<Song> { it.discNumber }.thenBy { it.trackNumber }.thenBy { it.title })
            Album(id, sorted.first().album, sorted.first().albumArtist, sorted.maxOf { it.year }, sorted)
        }
        val albumsById = albums.associateBy { it.id }

        fun artistsFrom(key: (Song) -> String): List<Artist> {
            val map = LinkedHashMap<String, MutableList<Song>>()
            songs.forEach { s ->
                split(key(s), o.multiArtists, o.artistSep, o.artistWords).forEach { name ->
                    map.getOrPut(name.lowercase()) { mutableListOf() }.add(s)
                }
            }
            return map.values.map { list ->
                val name = split(key(list.first()), o.multiArtists, o.artistSep, o.artistWords)
                    .firstOrNull { n -> list.all { s -> split(key(s), o.multiArtists, o.artistSep, o.artistWords).any { it.equals(n, true) } } }
                    ?: key(list.first())
                Artist(name, list, list.map { it.albumId }.distinct().mapNotNull { albumsById[it] })
            }
        }

        val genres = LinkedHashMap<String, MutableList<Song>>()
        songs.forEach { s ->
            if (s.genre.isNotBlank()) split(s.genre, o.multiGenres, o.genreSep, o.genreWords).forEach { g -> genres.getOrPut(g) { mutableListOf() }.add(s) }
        }
        val folders = songs.groupBy { it.folder }.map { (p, l) -> Folder(p, l.sortedBy { it.fileName.lowercase() }) }
            .sortedBy { it.name.lowercase() }

        return Library(
            songs = songs,
            albums = albums,
            artists = artistsFrom { it.artist },
            albumArtists = artistsFrom { it.albumArtist },
            genres = genres.map { Genre(it.key, it.value) }.sortedBy { it.name.lowercase() },
            folders = folders,
            loaded = isLoaded,
        )
    }

    companion object {
        /** Whether a file belongs in the library: inside one of [only] (when there are any) and not in, or itself, one of [hidden]. */
        fun isListed(path: String, only: List<String>, hidden: List<String>): Boolean =
            (only.isEmpty() || only.any { path.isAtOrUnder(it) }) && hidden.none { path.isAtOrUnder(it) }

        // Shared storage ignores case, so the same folder can be spelled in two ways
        private fun String.isAtOrUnder(folder: String): Boolean =
            startsWith(folder, ignoreCase = true) && (length == folder.length || this[folder.length] == '/')
    }

    /** Deletes the files (API 30+ goes through a system confirmation, see MainActivity). */
    fun deleteRequestUris(songs: List<Song>) = songs.map { it.uri }
}
