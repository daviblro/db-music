package app.musicplayer.playback.decoder

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.Closeable
import java.io.File
import java.nio.ByteBuffer

/**
 * The "custom decoder": Monkey's Audio (.ape), WavPack (.wv, also WavPack DSD) and DSD (.dsf, .dff)
 * decoded by libaudiodecoders (src/main/cpp) to interleaved 32-bit float PCM.
 */
class NativeDecoder private constructor(private var handle: Long) : Closeable {
    val sampleRate: Int
    val channels: Int
    val totalFrames: Long
    val kind: Int

    init {
        val info = nativeInfo(handle)
        sampleRate = info[0].toInt(); channels = info[1].toInt(); totalFrames = info[2]; kind = info[3].toInt()
    }

    val durationUs: Long get() = if (sampleRate > 0) totalFrames * 1_000_000L / sampleRate else 0

    /** Decodes up to [maxFrames] frames into the direct [buffer] from position 0. Returns frames, 0 at the end. */
    fun read(buffer: ByteBuffer, maxFrames: Int): Int = nativeRead(handle, buffer, maxFrames)

    fun seek(frame: Long): Boolean = nativeSeek(handle, frame.coerceIn(0, totalFrames))

    /** Title, artist, album, album artist, genre, year, track, disc from APEv2 tags ("" when missing). */
    fun tags(): List<String> = nativeTags(handle).map { String(it, Charsets.UTF_8).trim() }

    override fun close() {
        if (handle != 0L) { nativeClose(handle); handle = 0 }
    }

    companion object {
        const val KIND_APE = 1
        const val KIND_WAVPACK = 2
        const val KIND_DSD = 3
        val EXTENSIONS = setOf("ape", "wv", "dsf", "dff")

        val available: Boolean by lazy { runCatching { System.loadLibrary("audiodecoders") }.isSuccess }

        /** Opens [uri] if it is a file this decoder handles, else null. */
        fun open(context: Context, uri: Uri): NativeDecoder? {
            if (!available) return null
            val pfd = runCatching {
                if (uri.scheme == "file" || uri.scheme == null) ParcelFileDescriptor.open(File(uri.path ?: return null), ParcelFileDescriptor.MODE_READ_ONLY)
                else context.contentResolver.openFileDescriptor(uri, "r")
            }.getOrNull() ?: return null
            // The native side owns the descriptor from here on, and closes it on failure too.
            val h = nativeOpen(pfd.detachFd())
            return if (h == 0L) null else NativeDecoder(h)
        }

        @JvmStatic private external fun nativeOpen(fd: Int): Long
        @JvmStatic private external fun nativeInfo(handle: Long): LongArray
        @JvmStatic private external fun nativeRead(handle: Long, buffer: ByteBuffer, maxFrames: Int): Int
        @JvmStatic private external fun nativeSeek(handle: Long, frame: Long): Boolean
        @JvmStatic private external fun nativeTags(handle: Long): Array<ByteArray>
        @JvmStatic private external fun nativeClose(handle: Long)
    }
}
