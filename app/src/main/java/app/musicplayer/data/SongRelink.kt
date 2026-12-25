package app.musicplayer.data

import app.musicplayer.data.db.SongRefEntity
import kotlin.math.abs

/**
 * A file gets a new id when it is moved or its storage is indexed again, and its old id can go to another file.
 * Playlists, favorites, history, lyrics and pins are kept by id, so they are followed here by what the file was.
 */
object SongRelink {
    /** Ids from here up hold the data of a song whose id another file took, until that song is found again. */
    const val PARKED = 1L shl 62

    /** [moves]: old id to new id, for everything kept by id. [refs]: what each id in use stands for afterwards. */
    data class Plan(val moves: Map<Long, Long>, val refs: List<SongRefEntity>)

    /**
     * [referenced]: the ids the app has data for. [songs]: everything the latest scan found. [legacy]: ids an earlier
     * release gave to files that have another id now.
     */
    fun plan(referenced: Set<Long>, refs: List<SongRefEntity>, songs: List<Song>, legacy: Map<Long, Long> = emptyMap()): Plan {
        val byId = songs.associateBy { it.id }
        val byPath = songs.associateBy { it.path.lowercase() }
        val byFile = songs.groupBy { Triple(it.fileName.lowercase(), it.size, it.duration) }
        val known = refs.associateBy { it.songId }
        var parked = maxOf(PARKED - 1, refs.maxOfOrNull { it.songId } ?: 0L, referenced.maxOrNull() ?: 0L)
        val moves = LinkedHashMap<Long, Long>()
        val out = LinkedHashMap<Long, SongRefEntity>()
        fun refTo(s: Song) = SongRefEntity(s.id, s.path, s.size, s.duration)

        referenced.sorted().forEach { id ->
            val current = byId[id]
            val renumbered = if (current == null) legacy[id]?.let(byId::get) else null
            val old = known[id]
            val target = if (old == null) current ?: renumbered else {
                fun sameLength(s: Song) = abs(s.duration - old.duration) <= 1000
                val atPath = byPath[old.path.lowercase()]
                current?.takeIf { it.path.equals(old.path, true) }
                    ?: renumbered
                    // The same file under another id: at its old path, or the only one with its name, size and length
                    ?: atPath?.takeIf(::sameLength)
                    ?: byFile[Triple(old.path.substringAfterLast('/').lowercase(), old.size, old.duration)]?.singleOrNull()?.takeIf { old.size > 0 }
                    // Renamed, moved or changed, keeping its id
                    ?: current?.takeIf { sameLength(it) && (it.size == old.size || it.path.substringBeforeLast('/').equals(old.path.substringBeforeLast('/'), true) || it.fileName.equals(old.path.substringAfterLast('/'), true)) }
                    ?: atPath
            }
            when {
                target != null -> {
                    if (target.id != id) moves[id] = target.id
                    out[target.id] = refTo(target)
                }
                // Another file has this id now: set the data aside so it isn't shown as that file's
                old != null && current != null -> {
                    val aside = ++parked
                    moves[id] = aside
                    out[aside] = old.copy(songId = aside)
                }
                // Not found (deleted, or its card is out): left as it is so that it can be matched later
                old != null -> out.getOrPut(id) { old }
            }
        }
        return Plan(moves, out.values.toList())
    }

    /** A saved list of ids ("12,15,9") with [moves] applied; anything that isn't a moved id stays as it was. */
    fun remapIds(ids: String, moves: Map<Long, Long>): String =
        ids.split(',').joinToString(",") { s -> s.toLongOrNull()?.let { moves[it] }?.toString() ?: s }
}
