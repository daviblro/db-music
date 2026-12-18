package app.musicplayer.data

import android.content.ContentUris
import android.net.Uri
import android.provider.MediaStore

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
    val artUri: Uri get() = if (SongArt.useMediaStore) albumArtUri(albumId) else SongArt.uri(this)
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
    val artUri: Uri get() = albumArtUri(id)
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

fun List<Song>.sortedSongs(o: SortOrder): List<Song> {
    val c: Comparator<Song> = when (o.key) {
        SortKey.ARTIST -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.artist }
        SortKey.ALBUM -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.album }
        SortKey.ALBUM_ARTIST -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.albumArtist }
        SortKey.GENRE -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.genre }
        SortKey.COMPOSER -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.composer }
        SortKey.YEAR -> compareBy { it.year }
        SortKey.DURATION -> compareBy { it.duration }
        SortKey.DATE_ADDED -> compareBy { it.dateAdded }
        SortKey.DATE_MODIFIED -> compareBy { it.dateModified }
        SortKey.TRACK -> compareBy<Song> { it.discNumber }.thenBy { it.trackNumber }
        else -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.title }
    }
    return if (o.ascending) sortedWith(c) else sortedWith(c.reversed())
}

fun List<Album>.sortedAlbums(o: SortOrder): List<Album> {
    val c: Comparator<Album> = when (o.key) {
        SortKey.ARTIST -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.artist }
        SortKey.YEAR -> compareBy { it.year }
        SortKey.SONG_COUNT -> compareBy { it.songs.size }
        SortKey.DATE_ADDED -> compareBy { it.dateAdded }
        SortKey.DURATION -> compareBy { it.duration }
        else -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.title }
    }
    return if (o.ascending) sortedWith(c) else sortedWith(c.reversed())
}

fun List<Artist>.sortedArtists(o: SortOrder): List<Artist> {
    val c: Comparator<Artist> = when (o.key) {
        SortKey.SONG_COUNT -> compareBy { it.songs.size }
        SortKey.ALBUM_COUNT -> compareBy { it.albums.size }
        else -> compareBy(String.CASE_INSENSITIVE_ORDER) { it.name }
    }
    return if (o.ascending) sortedWith(c) else sortedWith(c.reversed())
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
