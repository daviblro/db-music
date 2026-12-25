package app.musicplayer.data

import android.Manifest
import android.content.ContentResolver
import android.content.Context
import android.content.pm.PackageManager
import android.database.ContentObserver
import android.media.MediaScannerConnection
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.util.Log
import androidx.core.content.edit
import app.musicplayer.data.db.MusicDao
import app.musicplayer.data.db.SongRefEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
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
    /** Every song found, including the ones the blacklist, whitelist or length limits keep out of [songs]. */
    val all: List<Song> = songs,
    // Not used to build anything: they make a new library when artwork changes, so screens draw it again
    val artVersion: Int = 0,
    val mediaStoreArt: Boolean = false,
) {
    val byId: Map<Long, Song> by lazy { songs.associateBy { it.id } }
    private val albumsById by lazy { albums.associateBy { it.id } }
    private val artistsByName by lazy { (albumArtists + artists).associateBy { it.name.lowercase() } }

    /** The artists each song counts for: more than one when its tag names several and that setting is on. */
    val artistsOf: Map<Long, List<Artist>> by lazy {
        val out = HashMap<Long, MutableList<Artist>>()
        artists.forEach { a -> a.songs.forEach { out.getOrPut(it.id) { ArrayList(1) }.add(a) } }
        out
    }

    fun album(id: Long) = albumsById[id]
    fun artist(name: String) = artistsByName[name.lowercase()]
}

class MediaRepository(
    private val context: Context,
    private val dao: MusicDao,
    private val settings: SettingsStore,
    private val scope: CoroutineScope,
) {
    private data class Scan(val songs: List<Song> = emptyList(), val loaded: Boolean = false)

    private val scan = MutableStateFlow(Scan())
    private val requests = Channel<Unit>(Channel.CONFLATED)

    /** Held while playlists are written and while song ids are moved, so that neither undoes the other. */
    val writeLock = Mutex()

    /**
     * For playback, which holds song ids in memory: told which moved (old to new) after songs have been handed out.
     * Unset when there is no player. The saved queue is rewritten here either way. Called on the main thread.
     */
    var onSongsRelinked: ((Map<Long, Long>) -> Unit)? = null

    @Volatile private var handedOut = false

    private data class LibOpts(
        val multiArtists: Boolean, val artistSep: String, val artistWords: String, val multiGenres: Boolean, val genreSep: String, val genreWords: String,
        val minDur: Int, val maxDur: Int, val mediaStoreArt: Boolean, val onlyFolders: List<String>,
    )

    val library: StateFlow<Library> = combine(
        scan, dao.blacklist(),
        settings.state.map {
            LibOpts(it.multipleArtists, it.artistSeparators, it.artistWords, it.multipleGenres, it.genreSeparators, it.genreWords, it.minDurationSec, it.maxDurationSec, it.mediaStoreArt, it.onlyFolders)
        }.distinctUntilChanged(),
        CoverStore.version,
    ) { s, blacklist, o, artVersion ->
        build(s.songs, blacklist, o, s.loaded, artVersion)
    }.flowOn(Dispatchers.Default).stateIn(scope, SharingStarted.Eagerly, Library())

    private val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
        override fun onChange(selfChange: Boolean) { refresh() }
    }

    init {
        context.contentResolver.registerContentObserver(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, true, observer)
        // One scan at a time, so an older one can never replace a newer one
        scope.launch {
            for (request in requests) {
                // One file operation can notify many times: wait for it to settle. The first scan doesn't wait.
                if (scan.value.loaded) { delay(300); requests.tryReceive() }
                try {
                    load()
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w("MediaRepository", "Scan failed", e)
                    scan.value = scan.value.copy(loaded = true)
                }
            }
        }
        // Picking or removing an extra formats folder rescans.
        scope.launch {
            var first = true
            settings.state.map { it.extraFolders }.distinctUntilChanged().collect { if (!first) refresh(); first = false }
        }
    }

    /** Rescans. Calls made while a scan is waiting or running add up to one more scan. */
    fun refresh() {
        requests.trySend(Unit)
    }

    private suspend fun load() {
        // The stored settings decide which folders and songs count, so a loaded library must be based on them
        val extraFolders = settings.awaitLoaded().extraFolders
        val previous = scan.value.songs
        val found = withContext(Dispatchers.IO) {
            // A failed query says nothing about what is on the phone
            val media = runCatching { query(context.contentResolver) }.getOrNull()?.let { ScannedNames.repair(it) }
                ?: return@withContext null
            val unreadable = HashSet<String>()
            // Files a folder grant found that MediaStore does not already list as audio
            val legacy = HashMap<Long, Long>()
            val extra = runCatching { ExtraFormats.scan(context, extraFolders, unreadable, legacy) }.getOrNull()
            val paths = media.mapTo(HashSet()) { it.path }
            val songs = media + (extra ?: previous.filter { it.isDocument }).filter { it.path !in paths }
            // Without the permission the scan sees only some files, which says nothing about the others
            if (songs.isNotEmpty() && canReadAudio()) relink(songs, legacy, extraComplete = extra != null && unreadable.isEmpty())
            songs
        }
        scan.value = Scan(found ?: previous, loaded = true)
        if (!found.isNullOrEmpty()) handedOut = true
    }

    private fun canReadAudio() = context.checkSelfPermission(
        if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO else Manifest.permission.READ_EXTERNAL_STORAGE,
    ) == PackageManager.PERMISSION_GRANTED

    /** Moves the app's data along when songs have other ids than at the last scan. Runs before the songs are shown. */
    private suspend fun relink(songs: List<Song>, legacy: Map<Long, Long>, extraComplete: Boolean) {
        try {
            val moves = writeLock.withLock {
                val referenced = dao.referencedSongIds().toHashSet()
                dao.pinnedSongKeys().mapNotNullTo(referenced) { it.toLongOrNull() }
                referenced += savedIds()
                val refs = dao.songRefs()
                val present = songs.mapTo(HashSet()) { it.id }
                // Extra formats have ids below zero. A folder that couldn't be read says nothing about where its songs went
                val known = if (extraComplete) referenced else referenced.filterTo(HashSet()) { it >= 0 || it in legacy || it in present }
                val plan = SongRelink.plan(known, refs, songs, legacy)
                val planned = plan.refs.mapTo(HashSet()) { it.songId }
                // Every song there is, not only those with data: one can be made a favorite and moved before the next scan
                val keep = refs.filter { it.songId in referenced && it.songId !in known && it.songId !in planned } + plan.refs +
                    songs.filter { it.id !in planned }.distinctBy { it.id }.map { SongRefEntity(it.id, it.path, it.size, it.duration) }
                if (plan.moves.isNotEmpty() || keep.toSet() != refs.toSet()) dao.relink(plan.moves, keep)
                plan.moves
            }
            if (moves.isEmpty()) return
            // The saved ids even when there is a player: it may have nothing loaded
            withContext(Dispatchers.Main) { remapSaved(moves); if (handedOut) onSongsRelinked?.invoke(moves) }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w("MediaRepository", "Couldn't relink songs", e)
        }
    }

    /** The ids in the saved queue and the widget. */
    private fun savedIds(): List<Long> {
        val queue = context.getSharedPreferences("queue", Context.MODE_PRIVATE)
        val widget = context.getSharedPreferences("widget", Context.MODE_PRIVATE).getLong("id", -1)
        return listOf("ids", "unshuffled").flatMap { key -> queue.getString(key, null).orEmpty().split(',').mapNotNull { it.toLongOrNull() } } +
            listOfNotNull(widget.takeIf { it != -1L })
    }

    private fun remapSaved(moves: Map<Long, Long>) {
        val queue = context.getSharedPreferences("queue", Context.MODE_PRIVATE)
        queue.edit {
            listOf("ids", "unshuffled").forEach { key ->
                queue.getString(key, null)?.let { putString(key, SongRelink.remapIds(it, moves)) }
            }
        }
        val widget = context.getSharedPreferences("widget", Context.MODE_PRIVATE)
        moves[widget.getLong("id", -1)]?.let { id -> widget.edit { putLong("id", if (id >= SongRelink.PARKED) -1 else id) } }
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

    /** Null when the query failed. */
    private fun query(cr: ContentResolver): List<Song>? {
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
        val cursor = cr.query(
            MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, cols.toTypedArray(),
            "${MediaStore.Audio.Media.IS_MUSIC} != 0 OR ${MediaStore.Audio.Media.MIME_TYPE} LIKE 'audio/%'",
            null, null,
        ) ?: return null
        cursor.use { c ->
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

    private fun build(all: List<Song>, blacklist: List<String>, o: LibOpts, isLoaded: Boolean, artVersion: Int): Library {
        val songs = all.filter { s ->
            s.duration >= o.minDur * 1000L && (o.maxDur <= 0 || s.duration <= o.maxDur * 1000L) && isListed(s.path, o.onlyFolders, blacklist)
        }
        val byTitle = byName<Song> { it.title }
        val albums = songs.groupBy { it.albumId }.map { (id, list) ->
            val sorted = list.sortedWith(compareBy<Song> { it.discNumber }.thenBy { it.trackNumber }.then(byTitle))
            Album(id, sorted.first().album, sorted.first().albumArtist, sorted.maxOf { it.year }, sorted)
        }
        val albumsById = albums.associateBy { it.id }

        fun artistsFrom(key: (Song) -> String): List<Artist> {
            val map = LinkedHashMap<String, MutableList<Song>>()
            songs.forEach { s ->
                split(key(s), o.multiArtists, o.artistSep, o.artistWords).distinctBy { it.lowercase() }.forEach { name ->
                    map.getOrPut(name.lowercase()) { mutableListOf() }.add(s)
                }
            }
            return map.entries.map { (lower, list) ->
                // This artist's own name: two artists sharing all their songs ("A, B") must not both be called "A"
                val name = split(key(list.first()), o.multiArtists, o.artistSep, o.artistWords).firstOrNull { it.lowercase() == lower }
                    ?: key(list.first())
                Artist(name, list, list.map { it.albumId }.distinct().mapNotNull { albumsById[it] })
            }
        }

        // "Rock" and "rock" are one genre, under the spelling seen first
        val genres = LinkedHashMap<String, Pair<String, MutableList<Song>>>()
        songs.forEach { s ->
            if (s.genre.isNotBlank()) split(s.genre, o.multiGenres, o.genreSep, o.genreWords).distinctBy { it.lowercase() }.forEach { g ->
                genres.getOrPut(g.lowercase()) { g to mutableListOf() }.second.add(s)
            }
        }
        val byFileName = byName<Song> { it.fileName }
        val folders = songs.groupBy { it.folder }.map { (p, l) -> Folder(p, l.sortedWith(byFileName)) }
            .sortedWith(byName { it.name })

        return Library(
            songs = songs,
            albums = albums,
            artists = artistsFrom { it.artist },
            albumArtists = artistsFrom { it.albumArtist },
            genres = genres.values.map { Genre(it.first, it.second) }.sortedWith(byName { it.name }),
            folders = folders,
            loaded = isLoaded,
            all = all,
            artVersion = artVersion,
            mediaStoreArt = o.mediaStoreArt,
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
