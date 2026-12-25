package app.musicplayer.data

import android.content.Context
import android.graphics.BitmapFactory
import android.media.MediaScannerConnection
import android.net.Uri
import android.provider.MediaStore
import android.widget.Toast
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.jaudiotagger.audio.AudioFileIO
import org.jaudiotagger.audio.flac.metadatablock.MetadataBlockDataPicture
import org.jaudiotagger.tag.FieldKey
import org.jaudiotagger.tag.Tag
import org.jaudiotagger.tag.TagOptionSingleton
import org.jaudiotagger.tag.flac.FlacTag
import org.jaudiotagger.tag.images.AndroidArtwork
import org.jaudiotagger.tag.vorbiscomment.VorbisCommentTag
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.nio.channels.Channels
import java.security.MessageDigest

internal enum class Recovery { DISCARD, RESTORE, KEEP }

/**
 * What to do about a save that didn't finish. [now] is the hash of the song file, null when it can't be read; [before] and
 * [after] are those of its old and new content; [broken] is the one it had after a restore failed.
 */
internal fun recoveryFor(hasCopy: Boolean, now: String?, before: String, after: String, broken: String?): Recovery = when {
    !hasCopy -> Recovery.DISCARD
    now == null -> Recovery.KEEP
    now == before || now == after -> Recovery.DISCARD
    // Something else has rewritten the file since: the old copy must not replace that
    broken != null && now != broken -> Recovery.DISCARD
    else -> Recovery.RESTORE
}

/**
 * Reads and writes audio tags. The file is edited as a copy and written back through MediaStore. Until the new content is
 * verified, an untouched copy and a journal are kept, so a failed or killed save never leaves a broken song.
 */
object TagWriter {
    init { TagOptionSingleton.getInstance().isAndroid = true }

    /** Change to the embedded cover: null bytes removes it. */
    class CoverEdit(val bytes: ByteArray?)

    /** What the tag editor shows of a file. */
    class Contents(val values: Map<String, String>, val cover: ByteArray?)

    val FIELDS = linkedMapOf(
        "Title" to FieldKey.TITLE, "Album" to FieldKey.ALBUM, "Artist" to FieldKey.ARTIST,
        "Album artist" to FieldKey.ALBUM_ARTIST, "Composer" to FieldKey.COMPOSER, "Genre" to FieldKey.GENRE, "Year" to FieldKey.YEAR,
        "Track number" to FieldKey.TRACK, "Track total" to FieldKey.TRACK_TOTAL,
        "Disc number" to FieldKey.DISC_NO, "Disc total" to FieldKey.DISC_TOTAL,
    )

    /** The formats jaudiotagger can write: not Opus, APE, WavPack, DFF or raw AAC. */
    private val WRITABLE = setOf("mp3", "flac", "ogg", "oga", "mp4", "m4a", "m4b", "m4p", "wav", "wma", "aif", "aiff", "aifc", "dsf")

    /** One read, save or restore of a song file at a time. */
    private val lock = Mutex()

    private fun ext(song: Song) = song.fileName.substringAfterLast('.', "mp3")

    fun canWrite(song: Song): Boolean = ext(song).lowercase() in WRITABLE

    private inline fun <T> withCopy(ctx: Context, song: Song, block: (File) -> T): T {
        val tmp = File.createTempFile("tag_", ".${ext(song)}", ctx.cacheDir)
        try {
            ctx.contentResolver.openInputStream(song.uri)!!.use { i -> tmp.outputStream().use { i.copyTo(it) } }
            return block(tmp)
        } finally { tmp.delete() }
    }

    /** The tags and cover in the file, or null when they can't be read. */
    suspend fun read(ctx: Context, song: Song): Contents? = withContext(Dispatchers.IO) {
        lock.withLock {
            runCatching {
                withCopy(ctx, song) { tmp ->
                    val tag = AudioFileIO.read(tmp).tagOrCreateAndSetDefault
                    Contents(
                        FIELDS.mapValues { (_, k) -> runCatching { tag.getFirst(k) }.getOrDefault("") },
                        runCatching { tag.firstArtwork?.binaryData }.getOrNull(),
                    )
                }
            }.getOrNull()
        }
    }

    /** The lyrics stored in the file's own tags (ID3 USLT, Vorbis LYRICS, MP4 ©lyr), or null. Reads the file in place when it can. */
    suspend fun readLyrics(ctx: Context, song: Song): String? = withContext(Dispatchers.IO) {
        lock.withLock {
            if (song.fileName.endsWith(".opus", ignoreCase = true)) return@withLock runCatching {
                ctx.contentResolver.openInputStream(song.uri)?.buffered()?.use { OpusTags.read(it, "LYRICS", "UNSYNCEDLYRICS") }?.trim()
            }.getOrNull()
            // Copying a large file that can't be opened anyway would only get in the way of playback
            if (!canWrite(song)) return@withLock null
            fun from(f: File) = AudioFileIO.read(f).tag?.getFirst(FieldKey.LYRICS)?.trim('\u0000', ' ', '\n', '\r')?.takeIf { it.isNotBlank() }
            val direct = File(song.path)
            if (direct.canRead()) runCatching { return@withLock from(direct) }
            runCatching { withCopy(ctx, song) { from(it) } }.getOrNull()
        }
    }

    private fun setCover(tag: Tag, bytes: ByteArray?) {
        // A failed delete must fail the save, or a removed cover would be reported as gone
        if (runCatching { tag.firstArtwork != null }.getOrDefault(true)) tag.deleteArtworkField()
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

    /**
     * Writes the given fields (label -> value, "Lyrics" allowed, blank removes) and optionally the cover; everything else in
     * the file stays as it is. Caller must hold write access to [Song.uri].
     */
    suspend fun write(ctx: Context, song: Song, values: Map<String, String>, cover: CoverEdit? = null): Result<Unit> =
        withContext(Dispatchers.IO + NonCancellable) {
            lock.withLock {
                runCatching {
                    check(canWrite(song)) { "This file format's tags can't be edited" }
                    // Editing a half-written file would keep the damage, so an interrupted save is undone first
                    check(settle(ctx, song)) { "An earlier save of this file was interrupted and it couldn't be restored" }
                    save(ctx, song, values, cover)
                    MediaScannerConnection.scanFile(ctx, arrayOf(song.path), null, null)
                }
            }
        }

    private fun edit(file: File, values: Map<String, String>, cover: CoverEdit?) {
        val af = AudioFileIO.read(file)
        val tag = af.tagOrCreateAndSetDefault
        values.forEach { (label, v) ->
            val key = if (label == "Lyrics") FieldKey.LYRICS else FIELDS[label] ?: return@forEach
            if (v.isBlank()) tag.deleteField(key) else tag.setField(key, v)
        }
        if (cover != null) setCover(tag, cover.bytes)
        af.commit()
        AudioFileIO.read(file) // what goes back must still open
    }

    private fun save(ctx: Context, song: Song, values: Map<String, String>, cover: CoverEdit?) {
        val dir = journalDir(ctx)
        val key = "${System.currentTimeMillis()}_${song.id}"
        val original = File(dir, "$key.orig")
        val edited = File(dir, "$key.${ext(song)}")
        val journalFile = File(dir, "$key.json")
        try {
            val before = original.outputStream().use { out ->
                ctx.contentResolver.openInputStream(song.uri)!!.use { it.sha256(out) }.also { out.fd.sync() }
            }
            original.copyTo(edited)
            edit(edited, values, cover)
            val journal = Journal(journalFile, song.uri, song.path, song.title, before, edited.inputStream().use { it.sha256() })
            journal.store()
            try {
                overwrite(ctx, song.uri, edited)
                check(hash(ctx, song.uri) == journal.after) { "The file didn't take the change" }
                journal.discard()
            } catch (e: Throwable) {
                if (!settle(ctx, journal)) throw IOException("Couldn't save the file. A copy was kept to restore it.", e)
                throw e
            }
        } finally {
            edited.delete()
            // With a journal left behind, the copy is still needed
            if (!journalFile.exists()) original.delete()
        }
    }

    /** Replaces the content in place. The space is taken first, so a full disk leaves the old content whole. */
    private fun overwrite(ctx: Context, uri: Uri, source: File) {
        (ctx.contentResolver.openFileDescriptor(uri, "rw") ?: throw IOException("Couldn't open the file")).use { pfd ->
            val ch = FileOutputStream(pfd.fileDescriptor).channel
            val old = ch.size()
            val length = source.length()
            if (length > old) try {
                ch.position(old)
                val zeros = ByteBuffer.allocate(64 * 1024)
                var left = length - old
                while (left > 0) {
                    zeros.clear()
                    zeros.limit(minOf(left, zeros.capacity().toLong()).toInt())
                    left -= ch.write(zeros)
                }
                ch.force(false)
            } catch (e: IOException) {
                ch.truncate(old)
                throw e
            }
            ch.position(0)
            source.inputStream().use { it.copyTo(Channels.newOutputStream(ch)) }
            ch.truncate(length)
            ch.force(false)
        }
    }

    private fun InputStream.sha256(copyTo: OutputStream? = null): String {
        val digest = MessageDigest.getInstance("SHA-256")
        val buf = ByteArray(64 * 1024)
        while (true) {
            val n = read(buf)
            if (n < 0) break
            digest.update(buf, 0, n)
            copyTo?.write(buf, 0, n)
        }
        return digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun hash(ctx: Context, uri: Uri): String = ctx.contentResolver.openInputStream(uri)!!.use { it.sha256() }

    // ---- interrupted saves ----------------------------------------------------------------------

    private fun journalDir(ctx: Context) = File(ctx.noBackupFilesDir, "tagsave").apply { mkdirs() }

    /** One save that may have left [path] half written. Its copy of the old content sits next to [file]. */
    private class Journal(
        val file: File, val uri: Uri, val path: String, val title: String, val before: String, val after: String,
        var broken: String? = null, var told: Boolean = false,
    ) {
        val original get() = File(file.parentFile, "${file.nameWithoutExtension}.orig")

        fun store() {
            val json = JSONObject().put("uri", uri.toString()).put("path", path).put("title", title)
                .put("before", before).put("after", after).put("told", told)
            broken?.let { json.put("broken", it) }
            val tmp = File(file.parentFile, "${file.name}.tmp")
            FileOutputStream(tmp).use { it.write(json.toString().toByteArray()); it.fd.sync() }
            if (!tmp.renameTo(file)) throw IOException("Couldn't keep track of the save")
        }

        /** The journal goes first: without it, the copies are only leftovers. */
        fun discard() {
            file.delete()
            val prefix = "${file.nameWithoutExtension}."
            file.parentFile?.listFiles()?.filter { it.name.startsWith(prefix) }?.forEach { it.delete() }
        }
    }

    private fun journals(ctx: Context): List<Journal> = journalDir(ctx).listFiles { f -> f.name.endsWith(".json") }.orEmpty().mapNotNull { f ->
        runCatching {
            val o = JSONObject(f.readText())
            Journal(
                f, Uri.parse(o.getString("uri")), o.getString("path"), o.getString("title"), o.getString("before"), o.getString("after"),
                o.optString("broken").ifEmpty { null }, o.optBoolean("told"),
            )
        }.getOrNull()
    }

    /** MediaStore can give an id to another file after it rebuilds; an old copy must never go over that one. */
    private fun isAt(ctx: Context, uri: Uri, path: String): Boolean = uri.authority != MediaStore.AUTHORITY || runCatching {
        ctx.contentResolver.query(uri, arrayOf(MediaStore.MediaColumns.DATA), null, null, null)?.use { it.moveToFirst() && it.getString(0) == path }
    }.getOrNull() == true

    /** Finishes with one interrupted save. False while the song may still be half written. */
    private fun settle(ctx: Context, journal: Journal, uri: Uri = journal.uri): Boolean {
        val now = if (isAt(ctx, uri, journal.path)) runCatching { hash(ctx, uri) }.getOrNull() else null
        return when (recoveryFor(journal.original.exists(), now, journal.before, journal.after, journal.broken)) {
            Recovery.DISCARD -> { journal.discard(); true }
            Recovery.KEEP -> false
            Recovery.RESTORE -> runCatching {
                // A restore that is cut short must not later look like someone else's change
                if (journal.broken != null) { journal.broken = null; journal.store() }
                overwrite(ctx, uri, journal.original)
                check(hash(ctx, uri) == journal.before)
                journal.discard()
                MediaScannerConnection.scanFile(ctx, arrayOf(journal.path), null, null)
            }.onFailure { runCatching { journal.broken = hash(ctx, uri); journal.store() } }.isSuccess
        }
    }

    private fun settle(ctx: Context, song: Song): Boolean = journals(ctx).filter { it.path == song.path }.all { settle(ctx, it, song.uri) }

    /** Undoes an interrupted save of [song], if there is one; false when that isn't possible yet (no write access). */
    suspend fun restore(ctx: Context, song: Song): Boolean = withContext(Dispatchers.IO + NonCancellable) {
        lock.withLock { runCatching { settle(ctx, song) }.getOrDefault(false) }
    }

    /** At app start: finishes with saves that were cut short. Says so once for a song that still needs write access. */
    suspend fun recover(ctx: Context) {
        val stuck = withContext(Dispatchers.IO + NonCancellable) {
            lock.withLock {
                runCatching {
                    val dir = journalDir(ctx)
                    // Copies without a journal are from a save that never got to the song
                    dir.listFiles()?.filterNot { File(dir, "${it.name.substringBefore('.')}.json").exists() }?.forEach { it.delete() }
                    journals(ctx).filterNot { settle(ctx, it) }.filterNot { it.told }.onEach { it.told = true; it.store() }
                }.getOrNull()?.firstOrNull()?.title
            }
        } ?: return
        withContext(Dispatchers.Main) {
            Toast.makeText(ctx, "Saving “$stuck” was interrupted. Open its tag editor to restore it.", Toast.LENGTH_LONG).show()
        }
    }
}
