package app.musicplayer.ui.player

import app.musicplayer.data.Song
import java.io.File

data class LyricLine(val timeMs: Long, val text: String)

data class Lyrics(val lines: List<LyricLine>, val synced: Boolean) {
    companion object {
        private val tag = Regex("""\[(\d{1,2}):(\d{1,2})(?:[.:](\d{1,3}))?]""")

        /** Parses LRC (synced) or plain text lyrics. */
        fun parse(text: String): Lyrics {
            val out = mutableListOf<LyricLine>()
            text.lines().forEach { raw ->
                val matches = tag.findAll(raw).toList()
                if (matches.isEmpty()) return@forEach
                val body = raw.substring(matches.last().range.last + 1).trim()
                matches.forEach { m ->
                    val min = m.groupValues[1].toLong(); val sec = m.groupValues[2].toLong()
                    val frac = m.groupValues[3].let { if (it.isEmpty()) 0 else it.padEnd(3, '0').take(3).toLong() }
                    out += LyricLine(min * 60_000 + sec * 1000 + frac, body)
                }
            }
            return if (out.isNotEmpty()) Lyrics(out.sortedBy { it.timeMs }, true)
            else Lyrics(text.lines().map { LyricLine(-1, it) }, false)
        }

        /** Looks for a sidecar .lrc / .txt next to the audio file. */
        fun sidecar(song: Song): String? {
            val base = song.path.substringBeforeLast('.')
            return listOf("$base.lrc", "$base.LRC", "$base.txt").map(::File).firstOrNull { it.canRead() }?.let { runCatching { it.readText() }.getOrNull() }
        }
    }
}
