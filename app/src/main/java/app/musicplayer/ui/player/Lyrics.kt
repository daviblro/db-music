package app.musicplayer.ui.player

import app.musicplayer.data.Song
import java.io.File

data class LyricLine(val timeMs: Long, val text: String)

data class Lyrics(val lines: List<LyricLine>, val synced: Boolean) {
    companion object {
        /** Parses LRC (synced) or plain text lyrics. Times include the file's `[offset:]`. */
        fun parse(text: String): Lyrics {
            val doc = LyricsDoc.parse(text)
            return if (doc.synced) Lyrics(doc.lines.mapNotNull { l -> doc.shownAt(l)?.let { LyricLine(it, l.text.replace(LyricsDoc.timeTag, "")) } }.sortedBy { it.timeMs }, true)
            else Lyrics(doc.lines.map { LyricLine(-1, it.text) }, false)
        }

        /** Looks for a sidecar .lrc / .txt next to the audio file. */
        fun sidecar(song: Song): String? {
            val base = song.path.substringBeforeLast('.')
            return listOf("$base.lrc", "$base.LRC", "$base.txt").map(::File).firstOrNull { it.canRead() }?.let { runCatching { it.readText() }.getOrNull() }
        }
    }
}
