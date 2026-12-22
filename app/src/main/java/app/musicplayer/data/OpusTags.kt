package app.musicplayer.data

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.InputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Reads the comments of .opus files (RFC 7845), which jaudiotagger can't open. */
object OpusTags {
    /** Far above any real tag, even with a large cover in it. */
    private const val MAX_BYTES = 32 * 1024 * 1024

    /** The value of the first of [keys] the file has, or null. */
    fun read(input: InputStream, vararg keys: String): String? {
        val b = ByteBuffer.wrap(secondPacket(DataInputStream(input)) ?: return null).order(ByteOrder.LITTLE_ENDIAN)
        fun string(): String? {
            if (b.remaining() < 4) return null
            val n = b.int
            if (n !in 0..b.remaining()) return null
            return String(b.array(), b.position(), n).also { b.position(b.position() + n) }
        }
        if (b.remaining() < 8 || String(b.array(), 0, 8) != "OpusTags") return null
        b.position(8)
        string() ?: return null // the encoder's name
        if (b.remaining() < 4) return null
        val found = HashMap<String, String>()
        for (i in 0 until b.int) {
            val comment = string() ?: break
            found.putIfAbsent(comment.substringBefore('=').uppercase(), comment.substringAfter('=', ""))
        }
        return keys.firstNotNullOfOrNull { k -> found[k.uppercase()]?.takeIf { it.isNotBlank() } }
    }

    /** The comments are the second packet of the Ogg stream, usually spread over several pages. */
    private fun secondPacket(input: DataInputStream): ByteArray? {
        val packet = ByteArrayOutputStream()
        var index = 0
        val header = ByteArray(27)
        try {
            while (packet.size() < MAX_BYTES) {
                input.readFully(header)
                if (String(header, 0, 4, Charsets.ISO_8859_1) != "OggS") return null
                val sizes = ByteArray(header[26].toInt() and 0xFF).also(input::readFully)
                for (s in sizes) {
                    val n = s.toInt() and 0xFF
                    val part = ByteArray(n).also(input::readFully)
                    if (index == 1) packet.write(part)
                    if (n < 255 && index++ == 1) return packet.toByteArray()
                }
            }
        } catch (_: EOFException) { }
        return null
    }
}
