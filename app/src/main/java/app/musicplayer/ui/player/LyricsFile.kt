package app.musicplayer.ui.player

/**
 * LRCLIB's `lyricsfile`, the only place it has word times: YAML with `lines`, each with its `text`, `start_ms`, `end_ms`
 * and `words`. This reads just the shape LRCLIB writes, not YAML in general.
 */
object LyricsFile {
    private class Item { var text = ""; var start: Long? = null; var end: Long? = null; val words = mutableListOf<Item>() }

    private val field = Regex("""^( *)(- )?(\w+):(?: (.*))?$""")

    /** As enhanced LRC, or null when no line has word times or the file isn't as expected. */
    fun toWordSyncedLrc(yaml: String): String? {
        val lines = mutableListOf<Item>()
        var item: Item? = null
        val rows = yaml.lines().dropWhile { it.trimEnd() != "lines:" }.drop(1).takeWhile { it.startsWith("-") || it.startsWith(" ") || it.isBlank() }
        for (row in rows) {
            if (row.isBlank()) continue
            val (indent, dash, key, value) = field.matchEntire(row)?.destructured ?: return null
            if (dash.isNotEmpty()) {
                item = Item()
                if (indent.isEmpty()) lines += item else (lines.lastOrNull() ?: return null).words += item
            }
            // After its words, a line's own fields are less indented than theirs
            val target = (if (dash.isEmpty() && indent.length <= 2) lines.lastOrNull() else item) ?: return null
            when (key) {
                "text" -> target.text = (scalar(value) ?: return null).replace(Regex("""\s+"""), " ")
                "start_ms" -> target.start = value.trim().toLongOrNull()
                "end_ms" -> target.end = value.trim().toLongOrNull()
            }
        }
        val out = lines.mapNotNull { l ->
            val words = l.words.mapNotNull { w -> w.start?.let { LyricWord(round(it), w.text) } }
            val timed = words.isNotEmpty() && words.size == l.words.size && words.any { it.text.isNotBlank() }
            val start = l.start?.let(::round) ?: (if (timed) words.first().timeMs else return@mapNotNull null)
            if (!timed) return@mapNotNull EditLine(0, start, l.text.trim())
            val end = l.end?.let(::round)?.takeIf { it >= words.last().timeMs }?.let { LyricWord(it, "") }
            val all = words.dropLast(1) + words.last().let { it.copy(text = it.text.trimEnd()) } + listOfNotNull(end)
            EditLine(0, start, all.joinToString("") { it.text }, all)
        }
        return LyricsDoc(lines = out).takeIf { it.wordSynced }?.toLrc()
    }

    /** To the hundredths LRC has. */
    private fun round(ms: Long) = (ms + 5) / 10 * 10

    private fun scalar(v: String): String? {
        val s = v.trim()
        return when {
            s.length >= 2 && s.startsWith("'") && s.endsWith("'") -> s.substring(1, s.length - 1).replace("''", "'")
            s.length >= 2 && s.startsWith("\"") && s.endsWith("\"") -> unescape(s.substring(1, s.length - 1))
            s.isNotEmpty() && s[0] in "'\"|>&*!" -> null // over several rows, or something LRCLIB doesn't write
            else -> s
        }
    }

    private fun unescape(s: String): String? {
        val out = StringBuilder(); var i = 0
        while (i < s.length) {
            val c = s[i++]
            if (c != '\\') { out.append(c); continue }
            val e = s.getOrNull(i++) ?: return null
            val digits = when (e) { 'x' -> 2; 'u' -> 4; 'U' -> 8; else -> 0 }
            if (digits > 0) {
                val code = s.drop(i).take(digits).takeIf { it.length == digits }?.toIntOrNull(16)?.takeIf(Character::isValidCodePoint) ?: return null
                out.appendCodePoint(code); i += digits
            } else out.append(when (e) { 'n', 't', 'r' -> ' '; '"', '\\', '/', ' ' -> e; '_' -> '\u00A0'; 'e', 'a', 'b', 'f', 'v', '0' -> continue; else -> return null })
        }
        return out.toString()
    }
}
