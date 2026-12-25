package app.musicplayer.ui.player

import app.musicplayer.data.Song
import app.musicplayer.data.db.LyricsEntity
import java.io.File
import java.nio.ByteBuffer
import java.nio.charset.CharacterCodingException
import java.nio.charset.Charset

/** The text of a lyrics file: mostly UTF-8, older ones UTF-16 with a byte order mark or Windows-1252. */
fun decodeLyrics(bytes: ByteArray, length: Int = bytes.size): String {
    val mark = if (length < 2) 0 else (bytes[0].toInt() and 0xFF shl 8) or (bytes[1].toInt() and 0xFF)
    if (mark == 0xFEFF || mark == 0xFFFE) return String(bytes, 0, length, Charsets.UTF_16)
    return try {
        Charsets.UTF_8.newDecoder().decode(ByteBuffer.wrap(bytes, 0, length)).toString().removePrefix("\uFEFF")
    } catch (e: CharacterCodingException) {
        String(bytes, 0, length, Charset.forName("windows-1252"))
    }
}

/** How good lyrics are, worst first: a time per line beats plain text, and a time per word beats that. */
enum class LyricsKind {
    NONE, PLAIN, SYNCED, WORD_SYNCED;

    companion object {
        fun of(text: String?): LyricsKind {
            val doc = LyricsDoc.parse(text.orEmpty())
            return when {
                doc.wordSynced -> WORD_SYNCED
                doc.synced -> SYNCED
                doc.textLines > 0 -> PLAIN
                else -> NONE
            }
        }
    }
}

/** [words] is empty for lines that only have a time for the whole line. */
data class LyricLine(val timeMs: Long, val text: String, val words: List<LyricWord> = emptyList())

data class Lyrics(val lines: List<LyricLine>, val synced: Boolean) {
    val wordSynced: Boolean = lines.any { it.words.isNotEmpty() }

    /** Index of the last line that has started at [positionMs], or -1. */
    fun lineAt(positionMs: Long): Int = if (synced) lines.indexOfLast { it.timeMs <= positionMs } else -1

    companion object {
        /** Parses LRC (synced by line or by word) or plain text lyrics. Times include the file's `[offset:]`. */
        fun parse(text: String): Lyrics {
            val doc = LyricsDoc.parse(text)
            if (!doc.synced) return Lyrics(doc.lines.map { LyricLine(-1, it.text) }, false)
            fun clean(s: String) = s.replace(LyricsDoc.timeTag, "")
            return Lyrics(doc.lines.mapNotNull { l ->
                doc.shownAt(l)?.let { at -> LyricLine(at, clean(l.text), l.words.map { LyricWord(it.timeMs + doc.offsetMs, clean(it.text)) }) }
            }.sortedBy { it.timeMs }, true)
        }

        /** Of the lyrics that come with a song, the best kind; its own tag wins a tie with a file next to it. */
        fun best(embedded: String?, sidecar: String?): String? =
            listOf(embedded, sidecar).filter { !it.isNullOrBlank() }.maxByOrNull { LyricsKind.of(it) }

        /**
         * What to show: lyrics saved in the app, unless the song's file has since got a better kind than both those and the
         * ones it had when they were saved.
         */
        fun choose(saved: LyricsEntity?, inFile: String?): String? {
            if (saved == null || saved.text.isBlank()) return inFile
            val file = LyricsKind.of(inFile)
            return if (file.ordinal > saved.fileKind && file > LyricsKind.of(saved.text)) inFile else saved.text
        }

        /** Looks for a sidecar .lrc / .txt next to the audio file. */
        fun sidecar(song: Song): String? {
            val base = song.path.substringBeforeLast('.')
            return listOf("$base.lrc", "$base.LRC", "$base.txt").map(::File).firstOrNull { it.canRead() }?.let { runCatching { decodeLyrics(it.readBytes()) }.getOrNull() }
        }
    }
}
