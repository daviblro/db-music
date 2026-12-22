package app.musicplayer.update

import android.content.Context
import app.musicplayer.BuildConfig
import java.time.LocalDate

/** The changelog categories, in the order they are shown. [tag] labels one entry, [group] a list of them, [count] a total. */
enum class ChangeKind(val heading: String, val tag: String, val group: String, private val one: String, private val many: String) {
    ADDED("Added", "New", "New", "new", "new"),
    CHANGED("Changed", "Tweak", "Tweaks", "tweak", "tweaks"),
    FIXED("Fixed", "Fixed", "Fixed", "fixed", "fixed"),
    SECURITY("Security", "Security", "Security", "security fix", "security fixes"),
    DEPRECATED("Deprecated", "Going away", "Going away", "going away", "going away"),
    REMOVED("Removed", "Removed", "Removed", "removed", "removed");

    fun count(n: Int) = "$n ${if (n == 1) one else many}"
}

data class Change(val kind: ChangeKind, val text: String)

/** What changed in one version. [note] is text outside any category, such as "No user-facing changes." */
data class ReleaseNotes(val version: String, val date: LocalDate?, val changes: List<Change>, val note: String = "") {
    private val semVer = SemVer.parse(version)

    /** X.Y.Z; the pre-release part is in [channel]. */
    val number = version.substringBefore('-')
    val stable = semVer?.pre.isNullOrEmpty()

    /** "Stable", or the pre-release part: "beta 2". */
    val channel = if (stable) "Stable" else semVer!!.pre.joinToString(" ")

    val counts: List<Pair<ChangeKind, Int>> = ChangeKind.entries.map { k -> k to changes.count { it.kind == k } }.filter { it.second > 0 }
}

/** Reads `CHANGELOG.md`, which the build puts into the app, and the release notes on GitHub, which are sections of it. */
object Changelog {
    private const val ASSET = "changelog.md"
    private val RELEASE = Regex("""^## \[([^\]]+)]\s*(?:-\s*(\d{4}-\d{2}-\d{2}))?\s*$""")
    private val LINK = Regex("""^\[[^\]]+]:\s""")

    /** Every release up to the running version, newest first; [extraNotes] stand in when the running version has no section. */
    fun load(ctx: Context, extraNotes: String? = null): List<ReleaseNotes> {
        val all = runCatching { ctx.assets.open(ASSET).bufferedReader().use { it.readText() } }.map(::parse).getOrDefault(emptyList())
        if (extraNotes.isNullOrBlank() || all.any { it.version == BuildConfig.VERSION_NAME }) return all
        return listOf(section(BuildConfig.VERSION_NAME, null, extraNotes)) + all
    }

    /** The released versions of a Keep a Changelog file, in file order. "Unreleased" is left out. */
    fun parse(markdown: String): List<ReleaseNotes> {
        val out = mutableListOf<ReleaseNotes>()
        var head: MatchResult? = null
        val body = StringBuilder()
        fun flush() {
            head?.let { out += section(it.groupValues[1], date(it.groupValues[2]), body.toString()) }
            head = null
            body.clear()
        }
        for (line in markdown.lineSequence().map { it.trimEnd() }) when {
            line.startsWith("## ") -> { flush(); head = RELEASE.matchEntire(line) }
            LINK.containsMatchIn(line) -> flush()
            head != null -> body.append(line).append('\n')
        }
        flush()
        return out
    }

    /** One version's section: "### Category" headings, "- " entries with wrapped lines, or plain text. */
    fun section(version: String, date: LocalDate?, body: String): ReleaseNotes {
        val changes = mutableListOf<Change>()
        val note = mutableListOf<String>()
        var kind: ChangeKind? = null
        var inEntry = false
        for (raw in body.lineSequence()) {
            val line = raw.trimEnd()
            when {
                line.isBlank() -> inEntry = false
                line.startsWith("### ") -> {
                    val name = line.removePrefix("### ").trim()
                    kind = ChangeKind.entries.firstOrNull { it.heading.equals(name, ignoreCase = true) } ?: ChangeKind.CHANGED
                    inEntry = false
                }
                line.startsWith("- ") -> { changes += Change(kind ?: ChangeKind.CHANGED, line.removePrefix("- ").trim()); inEntry = true }
                inEntry -> changes[changes.lastIndex] = changes.last().let { it.copy(text = it.text + " " + line.trim()) }
                else -> note += line.trim()
            }
        }
        return ReleaseNotes(version, date, changes.sortedBy { it.kind }, note.joinToString(" "))
    }

    /** The first ten characters of [s] as a date (`2026-12-22`, or the start of a GitHub timestamp). */
    fun date(s: String): LocalDate? = runCatching { LocalDate.parse(s.take(10)) }.getOrNull()
}
