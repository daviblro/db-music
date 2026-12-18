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
    private lateinit var customDir: File
    private val custom = ConcurrentHashMap<String, File>()
    /** Bumped on every custom artwork change so the UI can recompose. */
    val version = kotlinx.coroutines.flow.MutableStateFlow(0)

    fun init(context: Context) {
        dir = File(context.filesDir, "covers").apply { mkdirs() }
        dir.listFiles()?.forEach { f -> f.name.substringBefore('_').toLongOrNull()?.let { id -> covers[id] = f } }
        customDir = File(context.filesDir, "custom_art").apply { mkdirs() }
        customDir.listFiles()?.forEach { f -> runCatching { custom[decode(f.name.substringBefore('_'))] = f } }
    }

    private fun encode(key: String) = key.toByteArray().joinToString("") { "%02x".format(it) }
    private fun decode(hex: String) = String(hex.chunked(2).map { it.toInt(16).toByte() }.toByteArray())

    /** Artwork the user chose for an artist ("artist:Name") or a playlist ("playlist:12"). */
    fun customUri(key: String): Uri? = custom[key]?.let { Uri.fromFile(it) }

    fun setCustom(key: String, bytes: ByteArray) {
        val f = File(customDir, "${encode(key)}_${System.currentTimeMillis()}.jpg")
        f.writeBytes(bytes)
        custom.put(key, f)?.delete()
        version.value++
    }

    fun removeCustom(key: String) { custom.remove(key)?.delete(); version.value++ }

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
