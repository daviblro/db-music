package app.musicplayer.data

import app.musicplayer.data.PlaylistRepository.Companion.folderSongs
import app.musicplayer.data.PlaylistRepository.Companion.matchEntries
import app.musicplayer.data.PlaylistRepository.Companion.missingFrom
import app.musicplayer.data.PlaylistRepository.Companion.readM3u
import app.musicplayer.data.PlaylistRepository.Companion.without
import app.musicplayer.data.db.PlayEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.TimeZone

class DataRulesTest {
    private var nextId = 1L

    private fun song(path: String, title: String = "t", artist: String = "a") =
        Song(nextId++, title, artist, "al", 1, artist, 1, 1000, 1, 2000, path, 0, 0, 1, "audio/mpeg", "", "", 0)

    @Test fun `a folder playlist drops only songs known to be elsewhere`() {
        // 1 left the folder, 9 can't be found right now, 3 is new
        assertEquals(listOf(9L, 2L, 3L), folderSongs(current = listOf(1, 9, 2), inFolder = listOf(2, 3), present = setOf(1, 2, 3)))
    }

    @Test fun `removing one copy leaves the others`() {
        assertEquals(listOf(1L, 2L, 3L), without(listOf(1, 2, 1, 3), 1, 1))
        assertEquals(listOf(2L, 3L), without(listOf(1, 2, 1, 3), 1, null))
    }

    @Test fun `only missing copies are added again`() {
        assertEquals(listOf(1L, 3L), missingFrom(current = listOf(1, 2), wanted = listOf(1, 2, 1, 3)))
        assertEquals(emptyList<Long>(), missingFrom(current = listOf(1, 2, 1), wanted = listOf(1, 1, 2)))
    }

    @Test fun `playlist files are read as UTF-8 or Windows-1252`() {
        val bom = byteArrayOf(0xEF.toByte(), 0xBB.toByte(), 0xBF.toByte())
        assertEquals("é.mp3", readM3u((bom + "é.mp3".toByteArray()).inputStream()))
        assertEquals("é.mp3", readM3u("é.mp3".toByteArray(charset("windows-1252")).inputStream()))
        assertNull(readM3u(byteArrayOf(1, 0, 2).inputStream()))
        assertNull(readM3u(ByteArray(PlaylistRepository.MAX_M3U_BYTES + 1) { 'a'.code.toByte() }.inputStream()))
    }

    @Test fun `entries match by path, then path ending, then a file name only one song has`() {
        val rock = song("/storage/emulated/0/Music/Rock/01.mp3")
        val pop = song("/storage/emulated/0/Music/Pop/01.mp3")
        val solo = song("/storage/emulated/0/Music/Pop/solo.mp3")
        val found = matchEntries(
            listOf(rock.path, "..\\Pop\\01.mp3", "C:\\Users\\x\\Rock\\01.MP3", "elsewhere/solo.mp3", "01.mp3", "Jazz/01.mp3", ".."),
            listOf(rock, pop, solo),
        )
        assertEquals(listOf(rock, pop, rock, solo, null, null, null), found)
    }

    @Test fun `days and streaks follow the local calendar`() {
        val zone = TimeZone.getTimeZone("GMT-03:00")
        // 01:00 UTC on the second day is still the first day here
        assertEquals(0L, Insights.localDay(86_400_000L + 3_600_000L, zone))
        assertEquals(1L, Insights.localDay(86_400_000L + 4 * 3_600_000L, zone))
        assertEquals(2 to 3, Insights.streaks(setOf(1, 2, 3, 8, 9), today = 10))
    }

    @Test fun `a song with two artists counts for both`() {
        val duet = song("/m/a.mp3", artist = "A, B")
        val lib = Library(songs = listOf(duet), artists = listOf(Artist("A", listOf(duet), emptyList()), Artist("B", listOf(duet), emptyList())))
        val events = listOf(PlayEvent(songId = duet.id, timestamp = 1, listenedMs = 1))
        assertEquals(listOf("A" to 1, "B" to 1), Insights.topArtists(events, lib).map { it.first.name to it.second })
        assertEquals(listOf("A", "B"), Insights.recentArtists(events, lib).map { it.name })
    }

    @Test fun `accented names sort with the plain ones`() {
        val songs = listOf(song("/1", "Zebra"), song("/2", "Éclair"), song("/3", "apple"))
        assertEquals(listOf("apple", "Éclair", "Zebra"), songs.sortedSongs(SortOrder()).map { it.title })
        assertEquals(listOf("Zebra", "Éclair", "apple"), songs.sortedSongs(SortOrder(ascending = false)).map { it.title })
    }
}
