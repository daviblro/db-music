package app.musicplayer.data

import android.content.Context
import android.media.MediaScannerConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.tag.FieldKey
import java.io.File

/** Reads and writes audio tags. The file is edited as a cache copy and streamed back through MediaStore. */
object TagWriter {
    val FIELDS = linkedMapOf(
        "Title" to FieldKey.TITLE, "Artist" to FieldKey.ARTIST, "Album" to FieldKey.ALBUM,
        "Album artist" to FieldKey.ALBUM_ARTIST, "Genre" to FieldKey.GENRE, "Year" to FieldKey.YEAR,
        "Track number" to FieldKey.TRACK, "Track total" to FieldKey.TRACK_TOTAL,
        "Disc number" to FieldKey.DISC_NO, "Disc total" to FieldKey.DISC_TOTAL, "Composer" to FieldKey.COMPOSER,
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

    /** Writes the given fields (label -> value, "Lyrics" allowed). Caller must hold write access to [Song.uri]. */
    suspend fun write(ctx: Context, song: Song, values: Map<String, String>): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val tmp = copyToCache(ctx, song)
            val af = AudioFileIO.read(tmp)
            val tag = af.tagOrCreateAndSetDefault
            values.forEach { (label, v) ->
                val key = if (label == "Lyrics") FieldKey.LYRICS else FIELDS[label] ?: return@forEach
                if (v.isBlank()) runCatching { tag.deleteField(key) } else tag.setField(key, v)
            }
            af.commit()
            ctx.contentResolver.openOutputStream(song.uri, "wt")!!.use { o -> tmp.inputStream().use { it.copyTo(o) } }
            tmp.delete()
            MediaScannerConnection.scanFile(ctx, arrayOf(song.path), null, null)
            Unit
        }
    }
}
