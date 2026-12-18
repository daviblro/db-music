package app.musicplayer.data

import android.content.Context
import android.net.Uri
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/**
 * Album covers downloaded or chosen in the app ("Fetch cover art" on an album). They are kept in the
 * app's files and take precedence over MediaStore artwork; the audio files are left untouched.
 */
object CoverStore {
    private val covers = ConcurrentHashMap<Long, File>()
    private lateinit var dir: File

    fun init(context: Context) {
        dir = File(context.filesDir, "covers").apply { mkdirs() }
        dir.listFiles()?.forEach { f -> f.name.substringBefore('_').toLongOrNull()?.let { id -> covers[id] = f } }
    }

    fun uri(albumId: Long): Uri? = covers[albumId]?.let { Uri.fromFile(it) }

    fun has(albumId: Long) = covers.containsKey(albumId)

    /** Saves [bytes] as the album's cover. A new file name each time so image caches see the change. */
    fun set(albumId: Long, bytes: ByteArray) {
        val f = File(dir, "${albumId}_${System.currentTimeMillis()}.jpg")
        f.writeBytes(bytes)
        covers.put(albumId, f)?.delete()
    }

    fun remove(albumId: Long) { covers.remove(albumId)?.delete() }
}
