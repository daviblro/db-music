package app.musicplayer.data

import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import java.io.File
import java.io.FileNotFoundException
import java.util.concurrent.atomic.AtomicInteger

/**
 * Artwork for one song, served by [SongArtProvider] as `content://<app>.songart/song/<id>?...`.
 *
 * MediaStore's album art is per album, and files without an album tag are grouped by folder name,
 * so every untagged song in a folder would show the same picture. This uses the song's own
 * embedded picture first. The query parameters carry what the provider needs without the library
 * being loaded: `m` (modification time, so a changed file gets a new cache entry and image-cache
 * key), `a` (album id), `c` (the album's downloaded cover, only for the image-cache key), `d` (SAF
 * document) and `t=0` when the album tag is missing.
 */
object SongArt {
    const val AUTHORITY_SUFFIX = ".songart"
    private var authority = "app.musicplayer$AUTHORITY_SUFFIX"

    /** Settings › Images › "Use MediaStore provided artworks": faster, but untagged songs in a folder share one picture. */
    @Volatile var useMediaStore = false

    fun init(packageName: String) { authority = packageName + AUTHORITY_SUFFIX }

    fun uri(s: Song): Uri = Uri.Builder().scheme("content").authority(authority)
        .appendPath("song").appendPath(s.id.toString())
        .appendQueryParameter("m", s.dateModified.toString())
        .appendQueryParameter("a", s.albumId.toString())
        .apply {
            CoverStore.name(s.albumId)?.let { appendQueryParameter("c", it) }
            if (s.isDocument) appendQueryParameter("d", s.docUri)
            if (!hasAlbumTag(s)) appendQueryParameter("t", "0")
        }
        .build()

    /** MediaStore names the album after the folder when the file has no album tag. */
    private fun hasAlbumTag(s: Song): Boolean {
        val a = s.album.trim()
        if (a.isEmpty() || a.equals("<unknown>", true)) return false
        val folder = s.folder.substringAfterLast('/')
        return !(folder.isNotEmpty() && a.equals(folder, true))
    }
}

class SongArtProvider : ContentProvider() {
    override fun onCreate() = true

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        // Exported so System UI and car/watch controllers can show the artwork; read-only.
        if (mode != "r") throw SecurityException("read-only")
        val ctx = context ?: throw FileNotFoundException()
        val id = uri.lastPathSegment?.toLongOrNull() ?: throw FileNotFoundException(uri.toString())
        val albumId = uri.getQueryParameter("a")?.toLongOrNull()

        // A cover chosen in the app for the album wins.
        albumId?.let { CoverStore.uri(it) }?.path?.let { return open(File(it)) }

        val modified = uri.getQueryParameter("m")?.let { it.toLongOrNull() ?: throw FileNotFoundException(uri.toString()) } ?: 0L
        val document = uri.getQueryParameter("d")?.let { granted(ctx, Uri.parse(it)) ?: throw FileNotFoundException(uri.toString()) }

        val dir = File(ctx.cacheDir, "song_art").apply { mkdirs() }
        // The document is part of the key: another one must not be able to take a song's place in the cache
        val key = "${id}_$modified" + document?.let { "_" + sha256(it.toString()).take(16) }.orEmpty()
        val art = File(dir, "$key.jpg")
        val none = File(dir, "$key.none")
        if (art.exists()) art.setLastModified(System.currentTimeMillis())
        else if (!none.exists()) {
            extract(ctx, document ?: ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id), art, none)
            prune(dir)
        }
        if (art.exists()) return open(art)

        // No embedded picture: use the album's art, but only when the album is a real tagged album.
        if (albumId != null && uri.getQueryParameter("t") != "0") {
            return ctx.contentResolver.openFileDescriptor(
                ContentUris.withAppendedId(Uri.parse("content://media/external/audio/albumart"), albumId), "r",
            ) ?: throw FileNotFoundException(uri.toString())
        }
        throw FileNotFoundException(uri.toString())
    }

    private fun open(f: File) = ParcelFileDescriptor.open(f, ParcelFileDescriptor.MODE_READ_ONLY)

    /** [d] if it is a file in a folder the user granted: any app can call this provider, and it reads with our permissions. */
    private fun granted(ctx: Context, d: Uri): Uri? {
        val path = d.pathSegments
        if (d.scheme != "content" || path.size != 4 || path[0] != "tree" || path[2] != "document") return null
        return d.takeIf {
            ctx.contentResolver.persistedUriPermissions.any {
                it.isReadPermission && it.uri.authority == d.authority && it.uri.pathSegments.getOrNull(1) == path[1]
            }
        }
    }

    private fun extract(ctx: Context, src: Uri, art: File, none: File) {
        // A file that can't be opened just now (volume not ready, no permission yet) is not a file without a picture
        val file = runCatching { ctx.contentResolver.openFileDescriptor(src, "r") }.getOrNull() ?: return
        val bytes = file.use { pfd ->
            runCatching {
                val r = MediaMetadataRetriever()
                try { r.setDataSource(pfd.fileDescriptor); r.embeddedPicture } finally { r.release() }
            }.getOrNull()
        }
        val bmp = try { bytes?.let { decodeScaled(it, 640) } } catch (_: OutOfMemoryError) { return }
        if (bmp == null) { runCatching { none.createNewFile() }; return }
        val tmp = File(art.parentFile, "${art.name}.${Thread.currentThread().id}.tmp")
        runCatching {
            tmp.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            if (!tmp.renameTo(art)) tmp.delete()
        }.onFailure { tmp.delete() }
        bmp.recycle()
    }

    private val added = AtomicInteger()

    /** Keeps the cache bounded, whoever asks for entries: the longest unused go first. */
    private fun prune(dir: File) {
        if (added.getAndIncrement() % 64 != 0) return
        var bytes = 0L
        dir.listFiles()?.map { it to it.lastModified() }?.sortedByDescending { it.second }?.forEachIndexed { i, (f, _) ->
            bytes += f.length()
            if (i >= MAX_FILES || bytes > MAX_BYTES) f.delete()
        }
    }

    private fun decodeScaled(bytes: ByteArray, max: Int): Bitmap? {
        val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
        if (o.outWidth <= 0 || o.outHeight <= 0) return null
        var sample = 1
        while (o.outWidth / (sample * 2) >= max && o.outHeight / (sample * 2) >= max) sample *= 2
        return BitmapFactory.decodeByteArray(bytes, 0, bytes.size, BitmapFactory.Options().apply { inSampleSize = sample })
    }

    override fun getType(uri: Uri) = "image/jpeg"
    override fun query(uri: Uri, p: Array<out String>?, s: String?, a: Array<out String>?, o: String?): Cursor? = null
    override fun insert(uri: Uri, values: ContentValues?): Uri? = null
    override fun delete(uri: Uri, s: String?, a: Array<out String>?) = 0
    override fun update(uri: Uri, v: ContentValues?, s: String?, a: Array<out String>?) = 0

    private companion object {
        const val MAX_FILES = 4000
        const val MAX_BYTES = 128L * 1024 * 1024
    }
}
