package app.musicplayer.data

import android.content.ContentProvider
import android.content.ContentUris
import android.content.ContentValues
import android.database.Cursor
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.MediaStore
import java.io.File
import java.io.FileNotFoundException

/**
 * Artwork for one song, served by [SongArtProvider] as `content://<app>.songart/song/<id>?...`.
 *
 * MediaStore's album art is per album, and files without an album tag are grouped by folder name,
 * so every untagged song in a folder would show the same picture. This uses the song's own
 * embedded picture first. The query parameters carry what the provider needs without the library
 * being loaded: `m` (modification time, so a changed file gets a new cache entry and image-cache
 * key), `a` (album id), `d` (SAF document) and `t=0` when the album tag is missing.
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

        val dir = File(ctx.cacheDir, "song_art").apply { mkdirs() }
        val key = "${id}_${uri.getQueryParameter("m") ?: "0"}"
        val art = File(dir, "$key.jpg")
        val none = File(dir, "$key.none")
        if (!art.exists() && !none.exists()) extract(uri, id, art, none)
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

    private fun extract(uri: Uri, id: Long, art: File, none: File) {
        val ctx = context ?: return
        val src = uri.getQueryParameter("d")?.let(Uri::parse)
            ?: ContentUris.withAppendedId(MediaStore.Audio.Media.EXTERNAL_CONTENT_URI, id)
        val bytes = runCatching {
            val r = MediaMetadataRetriever()
            try { r.setDataSource(ctx, src); r.embeddedPicture } finally { r.release() }
        }.getOrNull()
        val bmp = bytes?.let { decodeScaled(it, 640) }
        if (bmp == null) { runCatching { none.createNewFile() }; return }
        val tmp = File(art.parentFile, "${art.name}.${Thread.currentThread().id}.tmp")
        runCatching {
            tmp.outputStream().use { bmp.compress(Bitmap.CompressFormat.JPEG, 90, it) }
            if (!tmp.renameTo(art)) tmp.delete()
        }.onFailure { tmp.delete() }
        bmp.recycle()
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
}
