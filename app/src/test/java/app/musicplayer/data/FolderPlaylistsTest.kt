package app.musicplayer.data

import app.musicplayer.data.PlaylistRepository.Companion.losingSongs
import app.musicplayer.data.PlaylistRepository.Companion.planFolders
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

class FolderPlaylistsTest {
    private val root = "/storage/emulated/0/Music"
    private var nextId = 1L

    private fun song(path: String) = Song(nextId++, "t", "a", "al", 1, "a", 1, 1000, 1, 2000, path, 0, 0, 1, "audio/mpeg", "", "", 0)
    private fun playlist(id: Long, name: String, folder: String? = null, sub: Boolean = true, songs: List<Song> = emptyList()) =
        Playlist(id, name, songs, 0, folder, sub)

    private val rock = song("$root/Rock/a.mp3")
    private val liveA = song("$root/Artist A/Live/a.mp3")
    private val liveB = song("$root/Artist B/Live/b.mp3")
    private val lib = Library(songs = listOf(rock, liveA, liveB))

    @Test fun `a folder without a playlist gets a new one with its name`() {
        val p = planFolders(listOf("$root/Rock/"), emptyList(), lib).single()
        assertEquals(PlaylistRepository.FolderPlan("$root/Rock", "Rock", null, true), p)
    }

    @Test fun `a playlist with the folder's name is updated`() {
        assertEquals(7L, planFolders(listOf("$root/Rock"), listOf(playlist(7, "rock ")), lib).single().playlistId)
    }

    @Test fun `the playlist following the folder wins, even renamed, and keeps its subfolder choice`() {
        val p = planFolders(listOf("$root/Rock"), listOf(playlist(1, "Rock"), playlist(2, "My rock", "$root/Rock", sub = false)), lib).single()
        assertEquals(2L, p.playlistId)
        assertFalse(p.subfolders)
    }

    @Test fun `folders with the same name get a playlist each`() {
        val dirs = listOf("$root/Artist A/Live", "$root/Artist B/Live")
        assertEquals(listOf("Live", "Live (Artist B)"), planFolders(dirs, emptyList(), lib).map { it.name })
        val one = planFolders(dirs, listOf(playlist(1, "Live")), lib)
        assertEquals(listOf(1L, null), one.map { it.playlistId })
        assertEquals("Live (Artist B)", one[1].name)
        // One already follows the second folder: the first must not take it over
        assertEquals(listOf(null, 1L), planFolders(dirs, listOf(playlist(1, "Live", dirs[1])), lib).map { it.playlistId })
        assertEquals("Live (Artist A)", planFolders(dirs.take(1), listOf(playlist(1, "Live", dirs[1])), lib).single().name)
    }

    @Test fun `a playlist whose folder is gone follows the folder of the same name`() {
        assertEquals(1L, planFolders(listOf("$root/Rock"), listOf(playlist(1, "Rock", "/storage/emulated/0/Old/Rock")), lib).single().playlistId)
    }

    @Test fun `only playlists with songs from elsewhere lose songs`() {
        val lists = listOf(playlist(1, "Rock", songs = listOf(rock, liveA)), playlist(2, "Live", songs = listOf(liveA)))
        val plans = planFolders(listOf("$root/Rock", "$root/Artist A/Live"), lists, lib)
        assertEquals(listOf(1L), losingSongs(plans, lists).map { it.id })
    }
}
