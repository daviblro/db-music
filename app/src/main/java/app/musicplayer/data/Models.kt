package app.musicplayer.data

import android.content.ContentUris
import android.net.Uri
import android.provider.MediaStore
import java.text.CollationKey
import java.text.Collator

data class Song(
    val id: Long,
    val title: String,
    val artist: String,
    val album: String,
    val albumId: Long,
    val albumArtist: String,
    val artistId: Long,
    val duration: Long,
    val track: Int,
    val year: Int,
    val path: String,
    val dateAdded: Long,
    val dateModified: Long,
    val size: Long,
    val mimeType: String,
    val genre: String,
    val composer: String,
    val bitrate: Int,
    /** Storage Access Framework document, for files MediaStore does not index as audio (see ExtraFormats). */
    val docUri: String = "",
) {
    val uri: Uri get() = if (docUri.isNotEmpty()) Uri.parse(docUri) else ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
    val isDocument: Boolean get() = docUri.isNotEmpty()
    // MediaStore has no album art for files it doesn't list
    val artUri: Uri get() = if (SongArt.useMediaStore && !isDocument) albumArtUri(albumId) else SongArt.uri(this)
    val folder: String get() = path.substringBeforeLast('/', "")
    val fileName: String get() = path.substringAfterLast('/')
    val trackNumber: Int get() = if (track >= 1000) track % 1000 else track
    val discNumber: Int get() = if (track >= 1000) track / 1000 else 1
}

data class Album(
    val id: Long,
    val title: String,
    val artist: String,
    val year: Int,
    val songs: List<Song>,
) {
    val artUri: Uri get() = CoverStore.uri(id) ?: songs.firstOrNull()?.takeIf { it.isDocument }?.artUri ?: albumArtUri(id)
    val duration: Long get() = songs.sumOf { it.duration }
    val dateAdded: Long get() = songs.maxOfOrNull { it.dateAdded } ?: 0
}

data class Artist(
    val name: String,
    val songs: List<Song>,
    val albums: List<Album>,
) {
    val artUri: Uri? get() = albums.firstOrNull()?.artUri
    val genres: List<String> get() = songs.map { it.genre }.filter { it.isNotBlank() }.distinct()
}

data class Genre(val name: String, val songs: List<Song>)

data class Folder(val path: String, val songs: List<Song>) {
    val name: String get() = path.substringAfterLast('/')
}

data class Playlist(
    val id: Long, val name: String, val songs: List<Song>, val created: Long,
    /** The folder this playlist follows, if any. */
    val folder: String? = null, val subfolders: Boolean = true,
) {
    /** Artwork the user chose, else the first song's. */
    val artUri: Any? get() = CoverStore.customUri("playlist:$id") ?: songs.firstOrNull()?.artUri
}

fun albumArtUri(albumId: Long): Uri =
    CoverStore.uri(albumId) ?: ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), albumId)

enum class SortKey(val label: String) {
    NAME("NAME"), ARTIST("ARTIST"), ALBUM("ALBUM"), YEAR("YEAR"),
    DURATION("DURATION"), DATE_ADDED("DATE ADDED"), DATE_MODIFIED("DATE MODIFIED"),
    SONG_COUNT("SONG COUNT"), ALBUM_COUNT("ALBUM COUNT"), TRACK("TRACK"),
    ALBUM_ARTIST("ALBUM ARTIST"), GENRE("GENRE"), COMPOSER("COMPOSER");

    /** "Date Added", "Album artist" ... as shown in the sort sheet. */
    val title: String get() = when (this) {
        DATE_ADDED -> "Date Added"; DATE_MODIFIED -> "Date modified"; TRACK -> "Track number"
        else -> label.lowercase().replaceFirstChar { it.uppercase() }
    }
}

data class SortOrder(val key: SortKey = SortKey.NAME, val ascending: Boolean = true) {
    fun encode() = "${key.name}:$ascending"

    companion object {
        fun decode(s: String?): SortOrder {
            if (s.isNullOrBlank()) return SortOrder()
            val p = s.split(':')
            return SortOrder(runCatching { SortKey.valueOf(p[0]) }.getOrDefault(SortKey.NAME), p.getOrNull(1) != "false")
        }
    }
}

/**
 * Compares names the way a reader expects: accented letters sort with the plain ones, and case hardly matters.
 * Each name's sort key is worked out once. Not for sharing between threads.
 */
fun <T> byName(name: (T) -> String): Comparator<T> {
    val collator = Collator.getInstance()
    val keys = HashMap<String, CollationKey>()
    fun key(t: T) = name(t).let { n -> keys.getOrPut(n) { collator.getCollationKey(n) } }
    return Comparator { a, b -> key(a).compareTo(key(b)) }
}

// Descending turns the chosen key around only: within an album the tracks still run first to last
private fun <T> List<T>.ordered(o: SortOrder, key: Comparator<T>, ties: Comparator<T>? = null): List<T> {
    val c = if (o.ascending) key else key.reversed()
    return sortedWith(if (ties == null) c else c.then(ties))
}

fun List<Song>.sortedSongs(o: SortOrder): List<Song> {
    val inAlbum: Comparator<Song> = compareBy<Song> { it.discNumber }.thenBy { it.trackNumber }.then(byName { it.title })
    val albums: Comparator<Song> = byName<Song> { it.album }.then(inAlbum)
    return when (o.key) {
        SortKey.ARTIST -> ordered(o, byName { it.artist }, albums)
        SortKey.ALBUM -> ordered(o, byName { it.album }, inAlbum)
        SortKey.ALBUM_ARTIST -> ordered(o, byName { it.albumArtist }, albums)
        SortKey.GENRE -> ordered(o, byName { it.genre }, byName { it.title })
        SortKey.COMPOSER -> ordered(o, byName { it.composer }, byName { it.title })
        SortKey.YEAR -> ordered(o, compareBy { it.year }, albums)
        SortKey.DURATION -> ordered(o, compareBy { it.duration }, byName { it.title })
        SortKey.DATE_ADDED -> ordered(o, compareBy { it.dateAdded }, albums)
        SortKey.DATE_MODIFIED -> ordered(o, compareBy { it.dateModified }, albums)
        SortKey.TRACK -> ordered(o, compareBy<Song> { it.discNumber }.thenBy { it.trackNumber }, byName { it.title })
        else -> ordered(o, byName { it.title })
    }
}

fun List<Album>.sortedAlbums(o: SortOrder): List<Album> {
    val title: Comparator<Album> = byName { it.title }
    return when (o.key) {
        SortKey.ARTIST -> ordered(o, byName { it.artist }, title)
        SortKey.YEAR -> ordered(o, compareBy { it.year }, title)
        SortKey.SONG_COUNT -> ordered(o, compareBy { it.songs.size }, title)
        SortKey.DATE_ADDED -> ordered(o, compareBy { it.dateAdded }, title)
        SortKey.DURATION -> ordered(o, compareBy { it.duration }, title)
        else -> ordered(o, title)
    }
}

fun List<Artist>.sortedArtists(o: SortOrder): List<Artist> {
    val name: Comparator<Artist> = byName { it.name }
    return when (o.key) {
        SortKey.SONG_COUNT -> ordered(o, compareBy { it.songs.size }, name)
        SortKey.ALBUM_COUNT -> ordered(o, compareBy { it.albums.size }, name)
        else -> ordered(o, name)
    }
}

fun formatDuration(ms: Long): String {
    val total = (ms / 1000).coerceAtLeast(0)
    val h = total / 3600
    val m = (total % 3600) / 60
    val s = total % 60
    return if (h > 0) "%d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}

/** "2m", "1h 5m" style used in album headers and stats. */
fun formatShortDuration(ms: Long): String {
    val mins = ms / 60000
    return if (mins >= 60) "${mins / 60}h ${mins % 60}m" else "${mins}m"
}
