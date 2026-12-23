package app.musicplayer.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset
import java.util.concurrent.ConcurrentHashMap

/**
 * Undoes the damage of Android's media scanner, which guesses the encoding of tags even when they state it, and sometimes
 * guesses wrong: "Essência" is stored as "EssÃªncia" (UTF-8 taken for Windows-1252), "Titãs" as "Tităs" (Latin-1
 * taken for Windows-1250). The first kind shows in the text itself; for the second the file's ID3 tag is looked at.
 */
object ScannedNames {
    private class Checked(val modified: Long, val tag: Map<String, String>)

    private val checked = ConcurrentHashMap<String, Checked>()

    suspend fun repair(songs: List<Song>): List<Song> = coroutineScope {
        songs.chunked((songs.size / 8).coerceAtLeast(50)).map { part -> async(Dispatchers.IO) { part.map(::repair) } }.awaitAll().flatten()
    }

    private fun repair(s: Song): Song {
        if (listOf(s.title, s.artist, s.album, s.albumArtist, s.composer, s.genre).none(::suspicious)) return s
        val tag = (checked[s.path]?.takeIf { it.modified == s.dateModified }
            ?: Checked(s.dateModified, runCatching { readId3(File(s.path)) }.getOrDefault(emptyMap())).also { checked[s.path] = it }).tag
        val artist = choose(s.artist, tag["TPE1"])
        return s.copy(
            title = choose(s.title, tag["TIT2"]), artist = artist, album = choose(s.album, tag["TALB"]),
            // Without one of its own it was filled in from the artist
            albumArtist = if (s.albumArtist == s.artist) artist else choose(s.albumArtist, tag["TPE2"]),
            composer = choose(s.composer, tag["TCOM"]), genre = choose(s.genre, tag["TCON"]),
        )
    }

    /** Whether the scanner may have got [s] wrong: it has characters outside Latin-1, or is garbled UTF-8. */
    internal fun suspicious(s: String) = s.any { it.code > 0xFF || it.code in 0x80..0x9F } || ungarble(s) != s

    /** The name to show, given what the scanner made of it and the text in the file's tag, if that could be read. */
    internal fun choose(scanned: String, inFile: String?): String {
        val trust = !inFile.isNullOrBlank() && suspicious(scanned) && (
            inFile.any { it.code > 0xFF } ||
                // Old tags in other alphabets claim to be Latin-1, and there the scanner's guess is the right one
                inFile.none { it.code in 0x80..0x9F } && scanned.none { it.isLetter() && !it.isLatin() }
            )
        return ungarble(if (trust) inFile!!.trim() else scanned)
    }

    private fun Char.isLatin() = Character.UnicodeScript.of(code).let { it == Character.UnicodeScript.LATIN || it == Character.UnicodeScript.COMMON }

    /** The bytes of each character in the encodings UTF-8 gets mistaken for. */
    private val encodings = listOf("windows-1252", "windows-1250").map { name ->
        val decoded = String(ByteArray(128) { (it + 128).toByte() }, Charset.forName(name))
        // Bytes without a character become control characters
        (0x80..0x9F).associate { it.toChar() to it.toByte() } + decoded.mapIndexed { i, c -> c to (i + 128).toByte() }.filter { it.first != '\uFFFD' }
    }

    /** Turns "EssÃªncia" back into "Essência". Text that isn't garbled UTF-8 stays as it is. */
    internal fun ungarble(s: String): String {
        if (s.all { it.code < 0x80 }) return s
        for (bytes in encodings) {
            val b = ByteArray(s.length)
            if (s.indices.all { i -> (if (s[i].code < 0x80) s[i].code.toByte() else bytes[s[i]])?.also { b[i] = it } != null }) try {
                return Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(b)).toString()
            } catch (_: CharacterCodingException) { }
        }
        return s
    }

    private val v22 = mapOf("TT2" to "TIT2", "TP1" to "TPE1", "TAL" to "TALB", "TP2" to "TPE2", "TCM" to "TCOM")
    private val wanted = v22.values + "TCON"

    /** The text frames of an ID3v2 tag at the start of the file. Skips over everything else, such as the cover. */
    internal fun readId3(file: File): Map<String, String> = RandomAccessFile(file, "r").use { f ->
        val h = ByteArray(10).also(f::readFully)
        val version = h[3].toInt(); val flags = h[5].toInt() and 0xFF
        // Unsynchronised and extended tags are rare enough to leave to the scanner
        if (String(h, 0, 3, Charsets.ISO_8859_1) != "ID3" || version !in 2..4 || flags and 0xC0 != 0) return emptyMap()
        fun size(b: ByteArray, at: Int, n: Int, bits: Int) = (0 until n).fold(0) { a, i -> (a shl bits) or (b[at + i].toInt() and if (bits == 7) 0x7F else 0xFF) }
        val end = minOf(10L + size(h, 6, 4, 7), f.length())
        val head = ByteArray(if (version == 2) 6 else 10)
        val out = HashMap<String, String>()
        while (f.filePointer + head.size < end) {
            f.readFully(head)
            if (head[0].toInt() == 0) break // padding
            val name = String(head, 0, if (version == 2) 3 else 4, Charsets.ISO_8859_1)
            val n = if (version == 2) size(head, 3, 3, 8) else size(head, 4, 4, if (version == 4) 7 else 8)
            val next = f.filePointer + n
            if (n < 0 || next > end) break
            val id = if (version == 2) v22[name] else name
            val plain = version == 2 || head[9].toInt() == 0 // not compressed or encrypted
            // Genres can be numbers for the scanner to look up
            if (id != null && id in wanted && plain && n in 2..4096) text(ByteArray(n).also(f::readFully))?.takeIf { id != "TCON" || !it.first().let { c -> c == '(' || c.isDigit() } }?.let { out.putIfAbsent(id, it) }
            f.seek(next)
        }
        out
    }

    private fun text(b: ByteArray): String? {
        val charset = when (b[0].toInt()) { 0 -> Charsets.ISO_8859_1; 1 -> Charsets.UTF_16; 2 -> Charsets.UTF_16BE; 3 -> Charsets.UTF_8; else -> return null }
        return String(b, 1, b.size - 1, charset).substringBefore('\u0000').trim().takeIf { it.isNotEmpty() && '\uFFFD' !in it }
    }
}
