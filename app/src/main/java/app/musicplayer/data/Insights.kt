package app.musicplayer.data

import app.musicplayer.data.db.PlayEvent
import java.util.Calendar
import java.util.TimeZone
import kotlin.random.Random

/** A generated home-screen mix. */
data class Mix(val id: String, val title: String, val eyebrow: String, val kind: Kind, val songs: List<Song>, val accent: Long) {
    enum class Kind { NOW, CLOCK, REDISCOVER, DAILY }
}

enum class DayPart(val label: String, val short: String, val hours: IntRange) {
    NIGHT("Night", "Night", 0..4), EARLY("Early", "Early", 5..7), MORNING("Morning", "Morn", 8..11),
    MIDDAY("Midday", "Midday", 12..15), EVENING("Evening", "Eve", 16..19), LATE("Late Night", "Late", 20..23);

    companion object { fun of(hour: Int) = entries.first { hour in it.hours } }
}

object Insights {
    private const val DAY_MS = 86_400_000L

    /** The number of the calendar day, where the phone is, that [ts] falls on. */
    fun localDay(ts: Long, zone: TimeZone = TimeZone.getDefault()): Long = Math.floorDiv(ts + zone.getOffset(ts), DAY_MS)

    private fun hourOf(ts: Long, zone: TimeZone = TimeZone.getDefault()) = (Math.floorMod(ts + zone.getOffset(ts), DAY_MS) / 3_600_000).toInt()

    /** Days in a row up to [today] (yesterday when nothing was played yet today), and the longest run ever. */
    fun streaks(days: Set<Long>, today: Long): Pair<Int, Int> {
        var streak = 0
        var d = today
        if (d !in days) d -= 1
        while (d in days) { streak++; d-- }
        var longest = 0; var run = 0; var last = Long.MIN_VALUE
        days.sorted().forEach { x -> run = if (x == last + 1) run + 1 else 1; longest = maxOf(longest, run); last = x }
        return streak to longest
    }

    fun playCounts(events: List<PlayEvent>): Map<Long, Int> = events.groupingBy { it.songId }.eachCount()

    fun mostPlayed(events: List<PlayEvent>, lib: Library, limit: Int = 100): List<Song> =
        playCounts(events).entries.sortedByDescending { it.value }.mapNotNull { lib.byId[it.key] }.take(limit)

    fun recentlyPlayed(events: List<PlayEvent>, lib: Library, limit: Int = 100): List<Song> =
        events.sortedByDescending { it.timestamp }.map { it.songId }.distinct().mapNotNull { lib.byId[it] }.take(limit)

    fun recentAlbums(events: List<PlayEvent>, lib: Library, limit: Int = 20): List<Album> =
        recentlyPlayed(events, lib, 500).map { it.albumId }.distinct().mapNotNull { lib.album(it) }.take(limit)

    fun recentArtists(events: List<PlayEvent>, lib: Library, limit: Int = 20): List<Artist> =
        recentlyPlayed(events, lib, 500).flatMap { lib.artistsOf[it.id].orEmpty() }.distinctBy { it.name }.take(limit)

    fun topAlbums(events: List<PlayEvent>, lib: Library, limit: Int = 20): List<Pair<Album, Int>> =
        events.mapNotNull { lib.byId[it.songId] }.groupingBy { it.albumId }.eachCount().entries
            .sortedByDescending { it.value }.mapNotNull { e -> lib.album(e.key)?.let { it to e.value } }.take(limit)

    fun topArtists(events: List<PlayEvent>, lib: Library, limit: Int = 20): List<Pair<Artist, Int>> =
        events.flatMap { lib.byId[it.songId]?.let { s -> lib.artistsOf[s.id] }.orEmpty() }.groupingBy { it.name }.eachCount().entries
            .sortedByDescending { it.value }.mapNotNull { e -> lib.artist(e.key)?.let { it to e.value } }.take(limit)

    /** Played a lot in the past, but not in the last 30 days. */
    fun forgotten(events: List<PlayEvent>, lib: Library, limit: Int = 50): List<Song> {
        val cutoff = System.currentTimeMillis() - 30L * 86_400_000
        val recent = events.filter { it.timestamp >= cutoff }.map { it.songId }.toSet()
        return events.filter { it.timestamp < cutoff && it.songId !in recent }.groupingBy { it.songId }.eachCount()
            .entries.sortedByDescending { it.value }.mapNotNull { lib.byId[it.key] }.take(limit)
    }

    fun mixes(events: List<PlayEvent>, lib: Library, now: Long = System.currentTimeMillis()): List<Mix> {
        if (lib.songs.isEmpty()) return emptyList()
        val daySeed = localDay(now)
        val rnd = Random(daySeed)
        val hour = hourOf(now)
        val part = DayPart.of(hour)
        val out = mutableListOf<Mix>()

        // For You Now: what you play around this hour, topped up with library songs.
        val nearHour = events.filter { val h = hourOf(it.timestamp); minOf((h - hour + 24) % 24, (hour - h + 24) % 24) <= 2 }
        val nowSongs = (mostPlayed(nearHour, lib, 30) + lib.songs.shuffled(rnd)).distinctBy { it.id }.take(40)
        out += Mix("now", "For You\nNow", "TUNED TO RIGHT NOW", Mix.Kind.NOW, nowSongs, 0xFF5B7BA6)

        val partEvents = events.filter { DayPart.of(hourOf(it.timestamp)) == part }
        val partSongs = (mostPlayed(partEvents, lib, 30) + lib.songs.shuffled(Random(daySeed + part.ordinal))).distinctBy { it.id }.take(40)
        val partTitle = when (part) {
            DayPart.NIGHT, DayPart.LATE -> "Late Night\nMix"
            DayPart.EARLY, DayPart.MORNING -> "Morning\nMix"
            DayPart.MIDDAY -> "Afternoon\nMix"
            DayPart.EVENING -> "Evening\nMix"
        }
        out += Mix("part", partTitle, "FOR THIS HOUR", Mix.Kind.CLOCK, partSongs, 0xFF8A4F4A)

        // Rediscover: songs you used to play, then songs that were added long ago and barely played.
        val counts = playCounts(events)
        val old = lib.songs.sortedBy { it.dateAdded }.filter { (counts[it.id] ?: 0) <= 1 }.take(60).shuffled(Random(daySeed + 99))
        val rediscover = (forgotten(events, lib, 30) + old).distinctBy { it.id }.take(40)
        if (rediscover.isNotEmpty()) out += Mix("rediscover", "Rediscover", "FROM YOUR PAST", Mix.Kind.REDISCOVER, rediscover, 0xFF6B5B3E)
        return out
    }

    /** "Daily Mix One" … "Six", seeded by your top artists (or random artists when there is no history). */
    fun dailyMixes(events: List<PlayEvent>, lib: Library, now: Long = System.currentTimeMillis()): List<Mix> {
        if (lib.songs.isEmpty()) return emptyList()
        val daySeed = localDay(now)
        val rnd = Random(daySeed)
        val out = mutableListOf<Mix>()
        // Daily mixes: seeded by your top artists (or random artists when there is no history).
        val names = listOf("One", "Two", "Three", "Four", "Five", "Six")
        val seeds = (topArtists(events, lib, 6).map { it.first } + lib.artists.shuffled(rnd)).distinctBy { it.name }.take(6)
        val accents = listOf(0xFF4F7A5B, 0xFF7A5B9A, 0xFF9A7A3F, 0xFF3F7A8A, 0xFF9A4F6A, 0xFF5B6A9A)
        seeds.forEachIndexed { i, a ->
            val genres = a.genres.toSet()
            val own = a.songs.mapTo(HashSet()) { it.id }
            val related = lib.songs.filter { it.genre in genres && it.id !in own }.shuffled(Random(daySeed + i))
            val songs = (a.songs.shuffled(Random(daySeed + i)).take(15) + related.take(15)).shuffled(Random(daySeed * 7 + i))
            if (songs.isNotEmpty()) out += Mix("daily$i", "Daily Mix\n${names[i]}", "DAILY · ${a.name.uppercase()}", Mix.Kind.DAILY, songs, accents[i])
        }
        return out
    }

    /** Barely played songs by the artists you play the most. */
    fun hiddenGems(events: List<PlayEvent>, lib: Library, limit: Int = 20): List<Song> {
        val counts = playCounts(events)
        val artists = topArtists(events, lib, 15).map { it.first.name }.toSet()
        val pool = if (artists.isEmpty()) lib.songs else lib.songs.filter { s -> lib.artistsOf[s.id].orEmpty().any { it.name in artists } }
        return pool.filter { (counts[it.id] ?: 0) <= 1 }.shuffled(Random(localDay(System.currentTimeMillis()))).take(limit)
    }

    /** Most played over the last 30 days. */
    fun onRepeat(events: List<PlayEvent>, lib: Library, limit: Int = 20): List<Song> {
        val cutoff = System.currentTimeMillis() - 30L * 86_400_000
        return playCounts(events.filter { it.timestamp >= cutoff }).entries.filter { it.value >= 2 }
            .sortedByDescending { it.value }.mapNotNull { lib.byId[it.key] }.take(limit)
    }

    /** Songs played more in the last 14 days than in the 14 days before. */
    fun trendingUp(events: List<PlayEvent>, lib: Library, limit: Int = 20): List<Song> {
        val now = System.currentTimeMillis(); val w = 14L * 86_400_000
        val recent = playCounts(events.filter { it.timestamp >= now - w })
        val before = playCounts(events.filter { it.timestamp in (now - 2 * w) until (now - w) })
        return recent.entries.map { it.key to it.value - (before[it.key] ?: 0) }.filter { it.second > 0 }
            .sortedByDescending { it.second }.mapNotNull { lib.byId[it.first] }.take(limit)
    }

    data class Stats(
        val totalMs: Long,
        val tracks: Int,
        val artists: Int,
        val albums: Int,
        val streak: Int,
        val longestStreak: Int,
        val topSongs: List<Pair<Song, Int>>,
        val topArtists: List<Pair<String, Int>>,
        val topAlbums: List<Pair<Album, Int>>,
        val heat: Array<IntArray>, // [weekday 0=Mon][daypart]
        val previousTotalMs: Long,
        val sessions: Int = 0,
        val avgSessionMs: Long = 0,
        val longestSessionMs: Long = 0,
        /** Genre name to its share of plays, in percent, most played first. */
        val genres: List<Pair<String, Int>> = emptyList(),
        val plays: Int = 0,
    )

    fun stats(all: List<PlayEvent>, lib: Library, rangeDays: Int?): Stats {
        val now = System.currentTimeMillis()
        val since = rangeDays?.let { now - it * 86_400_000L } ?: 0L
        val ev = all.filter { it.timestamp >= since }
        val prev = rangeDays?.let { all.filter { e -> e.timestamp in (since - it * 86_400_000L) until since } }.orEmpty()
        val songs = ev.mapNotNull { e -> lib.byId[e.songId]?.let { it to e } }
        val heat = Array(7) { IntArray(6) }
        ev.forEach { e ->
            val c = Calendar.getInstance().apply { timeInMillis = e.timestamp }
            val wd = (c.get(Calendar.DAY_OF_WEEK) + 5) % 7
            heat[wd][DayPart.of(c.get(Calendar.HOUR_OF_DAY)).ordinal]++
        }
        val zone = TimeZone.getDefault()
        val (streak, longest) = streaks(all.mapTo(HashSet()) { localDay(it.timestamp, zone) }, localDay(now, zone))
        val played = songs.flatMap { lib.artistsOf[it.first.id].orEmpty() }.groupingBy { it.name }.eachCount()
        return Stats(
            totalMs = ev.sumOf { it.listenedMs },
            tracks = songs.map { it.first.id }.distinct().size,
            artists = played.size,
            albums = songs.map { it.first.albumId }.distinct().size,
            streak = streak,
            longestStreak = longest,
            topSongs = songs.groupingBy { it.first.id }.eachCount().entries.sortedByDescending { it.value }.mapNotNull { e -> lib.byId[e.key]?.let { it to e.value } }.take(10),
            topArtists = played.entries.sortedByDescending { it.value }.map { it.key to it.value }.take(10),
            topAlbums = songs.groupingBy { it.first.albumId }.eachCount().entries.sortedByDescending { it.value }.mapNotNull { e -> lib.album(e.key)?.let { it to e.value } }.take(10),
            heat = heat,
            previousTotalMs = prev.sumOf { it.listenedMs },
            plays = ev.size,
        ).let { st ->
            // A session ends when nothing plays for 30 minutes.
            val lengths = mutableListOf<Long>()
            var start = -1L; var end = -1L
            ev.sortedBy { it.timestamp }.forEach { e ->
                if (start < 0 || e.timestamp - end > 30 * 60_000L) { if (start >= 0) lengths += end - start; start = e.timestamp }
                end = maxOf(end, e.timestamp + e.listenedMs)
            }
            if (start >= 0) lengths += end - start
            val g = songs.map { it.first.genre.ifBlank { "Unknown Genre" } }.groupBy { it.lowercase() }.values.associate { it.first() to it.size }
            val gTotal = g.values.sum().coerceAtLeast(1)
            st.copy(
                sessions = lengths.size,
                avgSessionMs = if (lengths.isEmpty()) 0 else lengths.sum() / lengths.size,
                longestSessionMs = lengths.maxOrNull() ?: 0,
                genres = g.entries.sortedByDescending { it.value }.take(8).map { it.key to (it.value * 100 / gTotal) },
            )
        }
    }
}
