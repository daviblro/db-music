package app.musicplayer.playback

import android.content.Context
import android.net.Uri
import kotlin.math.pow

/**
 * Reads ReplayGain values straight from the file bytes. ID3 TXXX frames, Vorbis/FLAC comments and APE tags all
 * store the key as text next to its value ("REPLAYGAIN_TRACK_GAIN", "-6.53 dB"), so a text scan of the head and
 * tail of the file finds them without a full tag parser. NUL bytes are dropped first so UTF-16 frames match too.
 */
object ReplayGain {
    private val cache = HashMap<String, Pair<Float?, Float?>>()

    /** Volume of the current song (1 = unchanged): what "full volume" means for fades. */
    @Volatile var current = 1f

    fun cached(uri: Uri): Pair<Float?, Float?>? = synchronized(cache) { cache[uri.toString()] }

    /** (track gain dB, album gain dB); either may be null. */
    fun read(context: Context, uri: Uri): Pair<Float?, Float?> = synchronized(cache) { cache[uri.toString()] } ?: run {
        val result = runCatching {
            context.contentResolver.openFileDescriptor(uri, "r")?.use { pfd ->
                java.io.FileInputStream(pfd.fileDescriptor).channel.use { ch ->
                    val size = ch.size()
                    fun chunk(pos: Long, len: Int): String {
                        val buf = java.nio.ByteBuffer.allocate(len.coerceAtMost((size - pos).toInt().coerceAtLeast(0)))
                        ch.position(pos.coerceAtLeast(0)); while (buf.hasRemaining() && ch.read(buf) > 0) Unit
                        return String(buf.array(), 0, buf.position(), Charsets.ISO_8859_1).replace("\u0000", "")
                    }
                    val text = chunk(0, 512 * 1024) + "\n" + chunk((size - 64 * 1024).coerceAtLeast(0), 64 * 1024)
                    find(text, "TRACK") to find(text, "ALBUM")
                }
            }
        }.getOrNull() ?: (null to null)
        synchronized(cache) { cache[uri.toString()] = result }
        result
    }

    private fun find(text: String, kind: String): Float? =
        Regex("REPLAYGAIN_${kind}_GAIN[^-+0-9]{0,8}([-+]?[0-9]+(?:\\.[0-9]+)?)\\s*dB", RegexOption.IGNORE_CASE)
            .find(text)?.groupValues?.get(1)?.toFloatOrNull()

    /**
     * Player volume for a track. [mode] 0 = off, 1 = track, 2 = album (falls back to the other gain when one is missing).
     * Volume can only attenuate, so positive gains are capped at unity.
     */
    fun volume(gains: Pair<Float?, Float?>, mode: Int, preampTagged: Float, preampUntagged: Float): Float {
        if (mode == 0) return 1f
        val (track, album) = gains
        val g = if (mode == 2) album ?: track else track ?: album
        val db = if (g != null) g + preampTagged else preampUntagged
        return 10f.pow(db / 20f).coerceIn(0f, 1f)
    }
}
