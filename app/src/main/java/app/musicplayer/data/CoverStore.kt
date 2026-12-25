package app.musicplayer.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.compose.runtime.mutableStateMapOf
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.withContext
import java.io.File
import java.security.MessageDigest

internal fun sha256(text: String): String =
    MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).joinToString("") { "%02x".format(it) }

/**
 * The name a custom artwork file should have, or null for a file that isn't one. The key is hashed (marked "h"), as long
 * artist names didn't fit in a file name; older files are named with the key itself in hex.
 */
internal fun hashedArtName(name: String): String? {
    val id = name.substringBefore('_', "")
    val rest = name.substringAfter('_', "")
    if (id.isEmpty() || !rest.endsWith(".jpg")) return null
    if (id.startsWith("h")) return name
    val key = runCatching { String(id.chunked(2).map { it.toInt(16).toByte() }.toByteArray()) }.getOrNull() ?: return null
    return "h${sha256(key)}_$rest"
}

/** A picked picture, upright (EXIF) and at most [maxSize] on its longer side; null when it can't be read. */
suspend fun decodePicked(ctx: Context, uri: Uri, maxSize: Int): Bitmap? = withContext(Dispatchers.IO) {
    runCatching {
        ImageDecoder.decodeBitmap(ImageDecoder.createSource(ctx.contentResolver, uri)) { decoder, info, _ ->
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            val width = info.size.width
            val height = info.size.height
            val long = maxOf(width, height)
            if (long > maxSize) decoder.setTargetSize(
                (width.toLong() * maxSize / long).toInt().coerceAtLeast(1), (height.toLong() * maxSize / long).toInt().coerceAtLeast(1),
            )
        }
    }.getOrNull()
}

/**
 * Album covers downloaded or chosen in the app ("Fetch cover art" on an album). They are kept in the
 * app's files and take precedence over MediaStore artwork; the audio files are left untouched.
 */
object CoverStore {
    // Snapshot maps: a composable that asked for a cover recomposes when it changes
    private val covers = mutableStateMapOf<Long, File>()
    private val custom = mutableStateMapOf<String, File>()
    private lateinit var dir: File
    private lateinit var customDir: File
    private val changes = MutableStateFlow(0)
    /** Bumped on every cover or custom artwork change. */
    val version: StateFlow<Int> = changes.asStateFlow()

    fun init(context: Context) {
        dir = File(context.filesDir, "covers").apply { mkdirs() }
        // Oldest first, so of two covers left for one album the newer one counts
        dir.listFiles()?.filter { it.name.endsWith(".jpg") }?.sortedBy { it.name }?.forEach { f ->
            f.name.substringBefore('_').toLongOrNull()?.let { id -> covers.put(id, f)?.delete() }
        }
        customDir = File(context.filesDir, "custom_art").apply { mkdirs() }
        customDir.listFiles()?.sortedBy { it.name.substringAfter('_') }?.forEach { f ->
            val name = hashedArtName(f.name) ?: return@forEach
            val file = if (name == f.name) f else File(customDir, name).takeIf { f.renameTo(it) } ?: f
            custom.put(name.substringBefore('_').drop(1), file)?.delete()
        }
    }

    /** A new file name each time so image caches see the change. */
    private fun store(folder: File, prefix: String, bytes: ByteArray): File {
        val f = File(folder, "${prefix}_${System.currentTimeMillis()}.jpg")
        val tmp = File(folder, "${f.name}.tmp")
        try {
            tmp.writeBytes(bytes)
            check(tmp.renameTo(f))
        } finally { tmp.delete() }
        return f
    }

    /** Artwork the user chose for an artist ("artist:Name") or a playlist ("playlist:12"). */
    fun customUri(key: String): Uri? = custom[sha256(key)]?.let { Uri.fromFile(it) }

    fun setCustom(key: String, bytes: ByteArray) {
        val hash = sha256(key)
        val f = store(customDir, "h$hash", bytes)
        custom.put(hash, f)?.takeIf { it != f }?.delete()
        changes.update { it + 1 }
    }

    fun removeCustom(key: String) { custom.remove(sha256(key))?.delete(); changes.update { it + 1 } }

    fun uri(albumId: Long): Uri? = covers[albumId]?.let { Uri.fromFile(it) }

    /** Tells one cover of an album from the next. */
    fun name(albumId: Long): String? = covers[albumId]?.name

    fun has(albumId: Long) = covers.containsKey(albumId)

    fun set(albumId: Long, bytes: ByteArray) {
        val f = store(dir, "$albumId", bytes)
        covers.put(albumId, f)?.takeIf { it != f }?.delete()
        changes.update { it + 1 }
    }

    fun remove(albumId: Long) { covers.remove(albumId)?.delete(); changes.update { it + 1 } }
}
