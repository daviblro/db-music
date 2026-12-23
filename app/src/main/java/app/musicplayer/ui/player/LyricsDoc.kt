package app.musicplayer.ui.player

import java.util.Locale
import kotlin.math.abs

/**
 * A piece of a line and when it starts: usually a word with the space after it, or a syllable. One without text marks
 * where the piece before it ends.
 */
data class LyricWord(val timeMs: Long, val text: String)

/**
 * One lyrics line while editing: [timeMs] is the time written in the file (no offset), null while the line has none.
 * [words] has the time of each word if the line has them; together they are [text], and the line then has a time too.
 */
data class EditLine(val id: Long, val timeMs: Long?, val text: String, val words: List<LyricWord> = emptyList()) {
    /** Moves the line, and its words with it, to [ms]; null takes the times away. */
    fun at(ms: Long?): EditLine {
        if (ms == null || timeMs == null) return copy(timeMs = ms, words = emptyList())
        return copy(timeMs = ms, words = words.map { it.copy(timeMs = (it.timeMs + ms - timeMs).coerceAtLeast(0)) })
    }

    /** Changes the text. Words that stay, or are replaced one for one, keep their times. */
    fun withText(new: String): EditLine = if (words.isEmpty() || new == text) copy(text = new) else copy(text = new, words = LyricsDoc.retext(words, text, new))
}

/**
 * Lyrics as the editor works on them. Lines keep their place while they are being timed; [toLrc] puts them in time order.
 * [offsetMs] is how much later (+) or earlier (-) the lines show. It is stored as the `[offset:]` tag, whose sign is the
 * opposite (LRC: a positive offset shows lyrics sooner), so the written times never change.
 */
data class LyricsDoc(val headers: List<String> = emptyList(), val offsetMs: Long = 0, val lines: List<EditLine> = emptyList()) {
    val synced: Boolean get() = lines.any { it.timeMs != null }
    val wordSynced: Boolean get() = lines.any { it.words.isNotEmpty() }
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

    /** Moves the line [id] to [ms], and every line below it by as much. */
    fun shiftFrom(id: Long, ms: Long): LyricsDoc {
        val from = lines.indexOfFirst { it.id == id }
        val by = ms - (lines.getOrNull(from)?.timeMs ?: return this)
        return copy(lines = lines.mapIndexed { i, l -> if (i < from || l.timeMs == null) l else l.at((l.timeMs + by).coerceAtLeast(0)) })
    }

    /** The next line with words after [id], or null. */
    fun nextTextLine(id: Long): EditLine? = lines.dropWhile { it.id != id }.drop(1).firstOrNull { it.text.isNotBlank() }

    fun insertAfter(id: Long, text: String): LyricsDoc {
        val at = lines.indexOfFirst { it.id == id } + 1
        val new = EditLine((lines.maxOfOrNull { it.id } ?: -1) + 1, null, text)
        return copy(lines = lines.take(at) + new + lines.drop(at))
    }

    fun toLrc(): String {
        val tags = if (offsetMs == 0L) headers else headers + "[offset:${if (offsetMs < 0) "+" else ""}${-offsetMs}]"
        return (tags + inTimeOrder().map { l ->
            when {
                l.timeMs == null -> l.text
                l.words.isEmpty() -> "${formatTag(l.timeMs)} ${l.text}".trimEnd()
                else -> formatTag(l.timeMs) + l.words.joinToString("") { "<${formatTime(it.timeMs)}>${it.text}" }
            }
        }).joinToString("\n")
    }

    /** Sorted by time once every line with words has one; empty lines stay under the line they follow. */
    private fun inTimeOrder(): List<EditLine> {
        if (!synced || lines.any { it.timeMs == null && it.text.isNotBlank() }) return lines
        val groups = mutableListOf<MutableList<EditLine>>()
        lines.forEach { if (it.timeMs != null || groups.isEmpty()) groups += mutableListOf(it) else groups.last() += it }
        return groups.sortedBy { it.first().timeMs ?: -1 }.flatten()
    }

    companion object {
        private const val TIME = """(\d{1,3}):(\d{1,2})(?:[.:](\d{1,3}))?"""
        val timeTag = Regex("""\[$TIME]""")
        /** The time before a word (enhanced LRC). */
        val wordTag = Regex("<$TIME>")
        /** The time tags a line starts with. */
        val leadingTags = Regex("""^\s*(?:\[$TIME]\s*)+""")
        private val token = Regex("""\S+""")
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
                val times = tags?.let { t -> timeTag.findAll(t.value).map(::millis).toList() }.orEmpty()
                val body = if (tags == null) raw.trimEnd() else raw.substring(tags.range.last + 1).trim()
                val first = wordTag.find(body)?.let(::millis)
                if (first == null) {
                    if (tags == null) lines += EditLine(lines.size.toLong(), null, body)
                    else times.forEach { lines += EditLine(lines.size.toLong(), it, body) }
                    return@forEach
                }
                // The words are timed for one of the line's times: the closest one. Repeats of the line get them moved along.
                val own = times.minByOrNull { abs(it - first) } ?: first
                val words = parseWords(body, own)
                val line = EditLine(0, own, words.joinToString("") { it.text }, words)
                times.ifEmpty { listOf(own) }.forEach { lines += line.at(it).copy(id = lines.size.toLong()) }
            }
            val doc = LyricsDoc(headers, offset, lines)
            return doc.copy(lines = doc.inTimeOrder())
        }

        /** `<mm:ss.xx>word <mm:ss.xx>word…`, also with spaces around the times. Empty if there is nothing but times. */
        private fun parseWords(body: String, lineMs: Long): List<LyricWord> {
            val tags = wordTag.findAll(body).toList()
            val parts = mutableListOf<LyricWord>()
            var spaced = true // nothing yet, or a space at the end: more space would be extra
            fun add(ms: Long, raw: String) {
                val text = if (spaced) raw.trimStart() else raw
                if (text.isNotEmpty()) spaced = text.last().isWhitespace()
                parts += LyricWord(ms, text)
            }
            body.substring(0, tags.first().range.first).takeIf { it.isNotBlank() }?.let { add(lineMs, it) }
            tags.forEachIndexed { i, t -> add(millis(t), body.substring(t.range.last + 1, tags.getOrNull(i + 1)?.range?.first ?: body.length)) }
            return trimmed(parts)
        }

        /** Without the space after the last word; empty when there are no words at all. */
        private fun trimmed(words: List<LyricWord>): List<LyricWord> {
            val last = words.indexOfLast { it.text.isNotBlank() }
            return if (last < 0) emptyList() else words.mapIndexed { i, w -> if (i < last) w else w.copy(text = w.text.trimEnd()) }
        }

        /**
         * The times of [words] (which make up [old]) put on the text [new]. Words before and after the change keep their
         * times, and so do changed words when there are as many as before; otherwise the first time goes to all of them.
         */
        internal fun retext(words: List<LyricWord>, old: String, new: String): List<LyricWord> {
            val a = token.findAll(old).toList(); val b = token.findAll(new).toList()
            if (b.isEmpty()) return emptyList()
            val head = a.zip(b).takeWhile { (x, y) -> x.value == y.value }.size
            val tail = a.drop(head).asReversed().zip(b.drop(head).asReversed()).takeWhile { (x, y) -> x.value == y.value }.size
            val changed = a.size - head - tail; val changedTo = b.size - head - tail
            var spent = false
            // Where the piece starting at `pos` in the old text starts in the new one; null drops its time
            fun move(pos: Int): Int? {
                val i = a.indexOfFirst { it.range.last >= pos }
                if (i < 0) return new.length
                val into = (pos - a[i].range.first).coerceAtLeast(0)
                val to = when {
                    i < head -> b[i]
                    i >= a.size - tail -> b[i + b.size - a.size]
                    changed == changedTo -> b[i]
                    spent || changedTo == 0 -> return null
                    else -> { spent = true; return b[head].range.first }
                }
                return to.range.first + into.coerceAtMost(to.value.length)
            }
            var pos = 0
            val starts = words.mapIndexedNotNull { i, w ->
                val at = move(pos)
                pos += w.text.length
                if (i == 0) w.timeMs to 0 else at?.let { w.timeMs to it }
            }
            return trimmed(starts.mapIndexed { i, (ms, at) -> LyricWord(ms, new.substring(at, starts.getOrNull(i + 1)?.second ?: new.length)) }.dropWhile { it.text.isEmpty() })
        }

        /** [body], a line without its time tags, with the word times in it moved by [byMs]. */
        fun shiftWords(body: String, byMs: Long): String = body.replace(wordTag) { "<${formatTime((millis(it) + byMs).coerceAtLeast(0))}>" }

        fun millis(m: MatchResult): Long {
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
