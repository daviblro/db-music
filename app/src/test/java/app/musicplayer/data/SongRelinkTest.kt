package app.musicplayer.data

import app.musicplayer.data.SongRelink.PARKED
import app.musicplayer.data.db.SongRefEntity
import org.junit.Assert.assertEquals
import org.junit.Test

class SongRelinkTest {
    private val root = "/storage/emulated/0/Music"

    private fun song(id: Long, path: String, duration: Long = 100_000, size: Long = 1000) =
        Song(id, "t", "a", "al", 1, "a", 1, duration, 1, 2000, path, 0, 0, size, "audio/mpeg", "", "", 0)

    private fun ref(id: Long, path: String, duration: Long = 100_000, size: Long = 1000) = SongRefEntity(id, path, size, duration)

    private fun plan(refs: List<SongRefEntity>, songs: List<Song>, referenced: Set<Long> = refs.mapTo(HashSet()) { it.songId }) =
        SongRelink.plan(referenced, refs, songs)

    @Test fun `a song seen for the first time is remembered`() {
        val p = plan(emptyList(), listOf(song(1, "$root/a.mp3")), setOf(1L, 2L))
        assertEquals(emptyMap<Long, Long>(), p.moves)
        assertEquals(listOf(ref(1, "$root/a.mp3")), p.refs)
    }

    @Test fun `a moved file with a new id keeps its data`() {
        val p = plan(listOf(ref(1, "$root/A/x.mp3")), listOf(song(7, "$root/B/x.mp3")))
        assertEquals(mapOf(1L to 7L), p.moves)
        assertEquals(listOf(ref(7, "$root/B/x.mp3")), p.refs)
    }

    @Test fun `a renamed file that keeps its id is followed`() {
        val p = plan(listOf(ref(1, "$root/old.mp3")), listOf(song(1, "$root/new.mp3", duration = 100_600, size = 1200)))
        assertEquals(emptyMap<Long, Long>(), p.moves)
        assertEquals(listOf(ref(1, "$root/new.mp3", duration = 100_600, size = 1200)), p.refs)
    }

    @Test fun `two files that swapped ids swap their data`() {
        val refs = listOf(ref(1, "$root/a.mp3"), ref(2, "$root/b.mp3"))
        val p = plan(refs, listOf(song(1, "$root/b.mp3"), song(2, "$root/a.mp3")))
        assertEquals(mapOf(1L to 2L, 2L to 1L), p.moves)
        assertEquals(setOf(ref(2, "$root/a.mp3"), ref(1, "$root/b.mp3")), p.refs.toSet())
    }

    @Test fun `an id taken by another file is set aside until its song is back`() {
        val old = ref(1, "$root/a.mp3")
        val away = plan(listOf(old), listOf(song(1, "$root/other.mp3", duration = 300_000, size = 9)))
        assertEquals(mapOf(1L to PARKED), away.moves)
        assertEquals(listOf(old.copy(songId = PARKED)), away.refs)

        val back = plan(away.refs, listOf(song(1, "$root/other.mp3", duration = 300_000, size = 9), song(5, "$root/a.mp3")))
        assertEquals(mapOf(PARKED to 5L), back.moves)
        assertEquals(listOf(ref(5, "$root/a.mp3")), back.refs)
    }

    @Test fun `another song of the same length does not take over an id`() {
        val old = ref(1, "$root/A/a.mp3", duration = 200_000)
        val p = plan(listOf(old), listOf(song(1, "$root/B/b.mp3", duration = 200_600, size = 9)))
        assertEquals(mapOf(1L to PARKED), p.moves)
        assertEquals(listOf(old.copy(songId = PARKED)), p.refs)
    }

    @Test fun `songs that can't be found keep their data for later`() {
        val refs = listOf(ref(1, "/storage/1234-5678/a.mp3"))
        val p = plan(refs, listOf(song(2, "$root/b.mp3", duration = 5_000, size = 5)))
        assertEquals(emptyMap<Long, Long>(), p.moves)
        assertEquals(refs, p.refs)
    }

    @Test fun `two files that look the same are no match`() {
        val refs = listOf(ref(1, "$root/gone/x.mp3"))
        val p = plan(refs, listOf(song(7, "$root/A/x.mp3"), song(8, "$root/B/x.mp3")))
        assertEquals(emptyMap<Long, Long>(), p.moves)
        assertEquals(refs, p.refs)
    }

    @Test fun `ids from an earlier release are taken over`() {
        val p = SongRelink.plan(setOf(-5L), emptyList(), listOf(song(-9, "$root/a.ape")), legacy = mapOf(-5L to -9L))
        assertEquals(mapOf(-5L to -9L), p.moves)
        assertEquals(listOf(ref(-9, "$root/a.ape")), p.refs)
    }

    @Test fun `saved id lists are rewritten, other entries left alone`() {
        assertEquals("7,2,content://x,1", SongRelink.remapIds("1,2,content://x,3", mapOf(1L to 7L, 3L to 1L)))
        assertEquals("", SongRelink.remapIds("", mapOf(1L to 7L)))
    }
}
