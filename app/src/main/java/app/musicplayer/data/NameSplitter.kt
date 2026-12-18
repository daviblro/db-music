package app.musicplayer.data

/** Splits artist / genre tags on separator symbols and words. A backslash before a symbol escapes it (AC\/DC). */
object NameSplitter {
    fun split(value: String, symbols: String, words: String): List<String> {
        if (symbols.isEmpty() && words.isBlank()) return listOf(value)
        val parts = mutableListOf<String>()
        val sb = StringBuilder()
        var i = 0
        while (i < value.length) {
            val ch = value[i]
            if (ch == '\\' && i + 1 < value.length) { sb.append(value[i + 1]); i += 2; continue }
            if (symbols.contains(ch)) { parts += sb.toString(); sb.clear() } else sb.append(ch)
            i++
        }
        parts += sb.toString()
        val wordList = words.split('|').map { it.trim() }.filter { it.isNotEmpty() }
        val out = if (wordList.isEmpty()) parts else {
            val re = Regex("\\s+(?:" + wordList.joinToString("|") { Regex.escape(it) } + ")\\s+", RegexOption.IGNORE_CASE)
            parts.flatMap { it.split(re) }
        }
        return out.map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { listOf(value) }
    }
}
