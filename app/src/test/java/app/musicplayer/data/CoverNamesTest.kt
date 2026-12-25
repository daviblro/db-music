package app.musicplayer.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CoverNamesTest {
    private fun hex(s: String) = s.toByteArray().joinToString("") { "%02x".format(it) }

    @Test fun `old hex names move to the hash of their key`() {
        assertEquals("h${sha256("artist:Björk")}_123.jpg", hashedArtName("${hex("artist:Björk")}_123.jpg"))
    }

    @Test fun `hashed names stay as they are`() {
        val name = "h${sha256("playlist:12")}_123.jpg"
        assertEquals(name, hashedArtName(name))
    }

    @Test fun `long names fit in a file name`() {
        assertTrue(hashedArtName("${hex("artist:" + "x".repeat(100))}_1700000000000.jpg")!!.length < 100)
    }

    @Test fun `other files are not artwork`() {
        assertNull(hashedArtName("h${sha256("a")}_123.jpg.tmp"))
        assertNull(hashedArtName("notes.jpg"))
        assertNull(hashedArtName("zz_123.jpg"))
    }
}
