package app.musicplayer.ui.player

import java.util.Locale

/** One lyrics line while editing: [timeMs] is the time written in the file (no offset), null while the line has none. */
data class EditLine(val id: Long, val timeMs: Long?, val text: String)

/**
 * Lyrics as the editor works on them. Lines keep their place while they are being timed; [toLrc] puts them in time order.
 * [offsetMs] is how much later (+) or earlier (-) the lines show. It is stored as the `[offset:]` tag, whose sign is the
 * opposite (LRC: a positive offset shows lyrics sooner), so the written times never change.
 */
data class LyricsDoc(val headers: List<String> = emptyList(), val offsetMs: Long = 0, val lines: List<EditLine> = emptyList()) {
    val synced: Boolean get() = lines.any { it.timeMs != null }
    val textLines: Int get() = lines.count { it.text.isNotBlank() }
    val timedTextLines: Int get() = lines.count { it.timeMs != null && it.text.isNotBlank() }
    /** Lines the offset would move before the start of the song. */
    val clampedLines: Int get() = lines.count { it.timeMs != null && it.timeMs + offsetMs < 0 }

    /** When the line shows during playback, or null if it has no time. */
    fun shownAt(line: EditLine): Long? = line.timeMs?.let { (it + offsetMs).coerceAtLeast(0) }

    /** The time to write so that a line shows at [positionMs]. */
    fun stampFor(positionMs: Long): Long = ((positionMs - offsetMs).coerceAtLeast(0) + 5) / 10 * 10

    /** Index of the line showing at [positionMs]; -1 before the first line and after an empty closing line. */
    fun activeIndex(positionMs: Long): Int {
        var best = -1; var bestAt = -1L; var lastAt = -1L
        lines.forEachIndexed { i, l ->
            val at = shownAt(l) ?: return@forEachIndexed
            if (at > lastAt) lastAt = at
            if (at in bestAt..positionMs) { best = i; bestAt = at }
        }
        return if (best >= 0 && bestAt == lastAt && lines[best].text.isBlank()) -1 else best
    }

    fun update(id: Long, change: (EditLine) -> EditLine) = copy(lines = lines.map { if (it.id == id) change(it) else it })

    /** The next line with words after [id], or null. */
    fun nextTextLine(id: Long): EditLine? = lines.dropWhile { it.id != id }.drop(1).firstOrNull { it.text.isNotBlank() }

    fun insertAfter(id: Long, text: String): LyricsDoc {
        val at = lines.indexOfFirst { it.id == id } + 1
        val new = EditLine((lines.maxOfOrNull { it.id } ?: -1) + 1, null, text)
        return copy(lines = lines.take(at) + new + lines.drop(at))
    }

    fun toLrc(): String {
        val tags = if (offsetMs == 0L) headers else headers + "[offset:${if (offsetMs < 0) "+" else ""}${-offsetMs}]"
        return (tags + inTimeOrder().map { l -> if (l.timeMs == null) l.text else "${formatTag(l.timeMs)} ${l.text}".trimEnd() }).joinToString("\n")
    }

    /** Sorted by time once every line with words has one; empty lines stay under the line they follow. */
    private fun inTimeOrder(): List<EditLine> {
        if (!synced || lines.any { it.timeMs == null && it.text.isNotBlank() }) return lines
        val groups = mutableListOf<MutableList<EditLine>>()
        lines.forEach { if (it.timeMs != null || groups.isEmpty()) groups += mutableListOf(it) else groups.last() += it }
        return groups.sortedBy { it.first().timeMs ?: -1 }.flatten()
    }

    companion object {
        private const val TIME = """\[(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?]"""
        val timeTag = Regex(TIME)
        /** The time tags a line starts with. */
        val leadingTags = Regex("""^\s*(?:$TIME\s*)+""")
        private val header = Regex("""^\s*\[(ti|ar|al|au|by|lr|re|ve|tool|length|offset|#)\s*:(.*)]\s*$""", RegexOption.IGNORE_CASE)

        fun parse(text: String): LyricsDoc {
            if (text.isBlank()) return LyricsDoc()
            val headers = mutableListOf<String>(); var offset = 0L
            val lines = mutableListOf<EditLine>()
            text.removePrefix("\uFEFF").lines().forEach { raw ->
                val h = header.matchEntire(raw)
                if (h != null) {
                    if (h.groupValues[1].equals("offset", true)) offset = -(h.groupValues[2].trim().removePrefix("+").toLongOrNull() ?: 0)
                    else headers += raw.trim()
                    return@forEach
                }
                val tags = leadingTags.find(raw)
                if (tags == null) lines += EditLine(lines.size.toLong(), null, raw.trimEnd())
                else {
                    val body = raw.substring(tags.range.last + 1).trim()
                    timeTag.findAll(tags.value).forEach { lines += EditLine(lines.size.toLong(), millis(it), body) }
                }
            }
            val doc = LyricsDoc(headers, offset, lines)
            return doc.copy(lines = doc.inTimeOrder())
        }

        private fun millis(m: MatchResult): Long {
            val (min, sec, frac) = m.destructured
            return min.toLong() * 60_000 + sec.toLong() * 1000 + if (frac.isEmpty()) 0 else frac.padEnd(3, '0').toLong()
        }

        /** `mm:ss.xx`, or `mm:ss.xxx` for times that aren't whole hundredths. */
        fun formatTime(ms: Long): String {
            val f = ms % 1000
            return String.format(Locale.ROOT, "%02d:%02d.", ms / 60_000, ms / 1000 % 60) +
                if (f % 10 == 0L) String.format(Locale.ROOT, "%02d", f / 10) else String.format(Locale.ROOT, "%03d", f)
        }

        fun formatTag(ms: Long) = "[${formatTime(ms)}]"
    }
}
