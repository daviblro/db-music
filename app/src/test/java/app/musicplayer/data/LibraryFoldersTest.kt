package app.musicplayer.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LibraryFoldersTest {
    private val root = "/storage/emulated/0/Music"

    @Test fun `the whitelist keeps only its folders and the blacklist still applies`() {
        fun listed(path: String, only: List<String> = listOf(root), hidden: List<String> = emptyList()) = MediaRepository.isListed(path, only, hidden)
        assertTrue(listed("$root/a.mp3"))
        assertTrue(listed("$root/Sub/Deep/a.mp3"))
        assertTrue(listed("/storage/emulated/0/music/a.mp3"))
        assertFalse(listed("/storage/emulated/0/Music 2/a.mp3"))
        assertFalse(listed("/storage/emulated/0/WhatsApp/a.opus"))
        assertTrue(listed("/storage/emulated/0/WhatsApp/a.opus", only = emptyList()))
        assertFalse(listed("$root/Sub/a.mp3", hidden = listOf("$root/Sub")))
        assertTrue(listed("$root/Sub 2/a.mp3", hidden = listOf("$root/Sub")))
        assertFalse(listed("$root/a.mp3", hidden = listOf("$root/a.mp3")))
    }
}
