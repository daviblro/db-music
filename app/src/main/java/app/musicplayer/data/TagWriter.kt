package app.musicplayer.data

import android.content.Context
import android.media.MediaScannerConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import android.graphics.BitmapFactory
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.audio.flac.metadatablock.MetadataBlockDataPicture
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.Tag
import org.jaudiotagger.tag.TagOptionSingleton
import org.jaudiotagger.tag.flac.FlacTag
import org.jaudiotagger.tag.images.AndroidArtwork
import org.jaudiotagger.tag.vorbiscomment.VorbisCommentTag
import java.io.File

/** Reads and writes audio tags. The file is edited as a cache copy and streamed back through MediaStore. */
object TagWriter {
    init { TagOptionSingleton.getInstance().isAndroid = true }

    /** Change to the embedded cover: null bytes removes it. */
    class CoverEdit(val bytes: ByteArray?)

    val FIELDS = linkedMapOf(
        "Title" to FieldKey.TITLE, "Album" to FieldKey.ALBUM, "Artist" to FieldKey.ARTIST,
        "Album artist" to FieldKey.ALBUM_ARTIST, "Composer" to FieldKey.COMPOSER, "Genre" to FieldKey.GENRE, "Year" to FieldKey.YEAR,
        "Track number" to FieldKey.TRACK, "Track total" to FieldKey.TRACK_TOTAL,
        "Disc number" to FieldKey.DISC_NO, "Disc total" to FieldKey.DISC_TOTAL,
    )

    private fun copyToCache(ctx: Context, song: Song): File {
        val ext = song.fileName.substringAfterLast('.', "mp3")
        val tmp = File(ctx.cacheDir, "tag_${song.id}.$ext")
        ctx.contentResolver.openInputStream(song.uri)!!.use { i -> tmp.outputStream().use { i.copyTo(it) } }
        return tmp
    }

    suspend fun read(ctx: Context, song: Song): Map<String, String> = withContext(Dispatchers.IO) {
        runCatching {
            val tmp = copyToCache(ctx, song)
            val tag = AudioFileIO.read(tmp).tagOrCreateAndSetDefault
            val out = FIELDS.mapValues { (_, k) -> runCatching { tag.getFirst(k) }.getOrDefault("") }.toMutableMap()
            out["Lyrics"] = runCatching { tag.getFirst(FieldKey.LYRICS) }.getOrDefault("")
            tmp.delete()
            out
        }.getOrElse {
            mapOf("Title" to song.title, "Artist" to song.artist, "Album" to song.album, "Album artist" to song.albumArtist,
                "Genre" to song.genre, "Year" to if (song.year > 0) "${song.year}" else "", "Track number" to if (song.trackNumber > 0) "${song.trackNumber}" else "",
                "Composer" to song.composer)
        }
    }

    /** The lyrics stored in the file's own tags (ID3 USLT, Vorbis LYRICS, MP4 ©lyr), or null. Reads the file in place when it can. */
    suspend fun readLyrics(ctx: Context, song: Song): String? = withContext(Dispatchers.IO) {
        if (song.fileName.endsWith(".opus", ignoreCase = true)) return@withContext runCatching {
            ctx.contentResolver.openInputStream(song.uri)?.buffered()?.use { OpusTags.read(it, "LYRICS", "UNSYNCEDLYRICS") }?.trim()
        }.getOrNull()
        fun from(f: File) = AudioFileIO.read(f).tag?.getFirst(FieldKey.LYRICS)?.trim('\u0000', ' ', '\n', '\r')?.takeIf { it.isNotBlank() }
        val direct = File(song.path)
        if (direct.canRead()) runCatching { return@withContext from(direct) }
        runCatching {
            val tmp = copyToCache(ctx, song)
            try { from(tmp) } finally { tmp.delete() }
        }.getOrNull()
    }

    /** The embedded front cover, if any. */
    suspend fun readCover(ctx: Context, song: Song): ByteArray? = withContext(Dispatchers.IO) {
        runCatching {
            val tmp = copyToCache(ctx, song)
            try { AudioFileIO.read(tmp).tag?.firstArtwork?.binaryData } finally { tmp.delete() }
        }.getOrNull()
    }

    private fun setCover(tag: Tag, bytes: ByteArray?) {
        runCatching { tag.deleteArtworkField() }
        if (bytes == null) return
        val mime = if (bytes.size > 3 && bytes[0] == 0x89.toByte() && bytes[1] == 'P'.code.toByte()) "image/png" else "image/jpeg"
        when (tag) {
            // These two need the picture size, which jaudiotagger can only read with desktop Java's ImageIO.
            is FlacTag -> {
                val o = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                BitmapFactory.decodeByteArray(bytes, 0, bytes.size, o)
                tag.setField(MetadataBlockDataPicture(bytes, 3, mime, "", o.outWidth, o.outHeight, 24, 0))
            }
            is VorbisCommentTag -> tag.setArtworkField(bytes, mime)
            else -> tag.setField(AndroidArtwork().apply { binaryData = bytes; mimeType = mime; pictureType = 3 })
        }
    }

    /** Writes the given fields (label -> value, "Lyrics" allowed) and optionally the cover. Caller must hold write access to [Song.uri]. */
    suspend fun write(ctx: Context, song: Song, values: Map<String, String>, cover: CoverEdit? = null): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val tmp = copyToCache(ctx, song)
            val af = AudioFileIO.read(tmp)
            val tag = af.tagOrCreateAndSetDefault
            values.forEach { (label, v) ->
                val key = if (label == "Lyrics") FieldKey.LYRICS else FIELDS[label] ?: return@forEach
                if (v.isBlank()) runCatching { tag.deleteField(key) } else tag.setField(key, v)
            }
            if (cover != null) setCover(tag, cover.bytes)
            af.commit()
            ctx.contentResolver.openOutputStream(song.uri, "wt")!!.use { o -> tmp.inputStream().use { it.copyTo(o) } }
            tmp.delete()
            MediaScannerConnection.scanFile(ctx, arrayOf(song.path), null, null)
            Unit
        }
    }
}
