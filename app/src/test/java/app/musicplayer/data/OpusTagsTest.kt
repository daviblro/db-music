package app.musicplayer.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

class OpusTagsTest {
    private fun int(n: Int) = ByteBuffer.allocate(4).order(ByteOrder.LITTLE_ENDIAN).putInt(n).array()

    private fun comments(vararg c: String) = ByteArrayOutputStream().apply {
        write("OpusTags".toByteArray())
        for (s in listOf("encoder")) { write(int(s.length)); write(s.toByteArray()) }
        write(int(c.size))
        for (s in c) { val b = s.toByteArray(); write(int(b.size)); write(b) }
    }.toByteArray()

    /** An Ogg stream with the packets split over pages of at most [perPage] segments. */
    private fun ogg(vararg packets: ByteArray, perPage: Int = 255) = ByteArrayInputStream(ByteArrayOutputStream().apply {
        for (p in packets) {
            val parts = (0..p.size / 255).map { p.copyOfRange(it * 255, minOf(p.size, (it + 1) * 255)) }
            for (page in parts.chunked(perPage)) {
                write("OggS".toByteArray()); write(ByteArray(22)); write(page.size)
                page.forEach { write(it.size) }; page.forEach { write(it) }
            }
        }
    }.toByteArray())

    private val head = "OpusHead".toByteArray() + ByteArray(11)

    @Test fun readsLyricsOverSeveralPages() {
        val lyrics = "[00:01.00]<00:01.00>vô <00:02.00>é\n".repeat(5000)
        for (perPage in listOf(1, 7, 255))
            assertEquals(lyrics, OpusTags.read(ogg(head, comments("title=A", "lyrics=$lyrics", "x"), ByteArray(300), perPage = perPage), "LYRICS"))
    }

    @Test fun sizesThatFillTheirLastSegment() {
        val fill = 255 * 4 - comments("LYRICS=").size
        assertEquals("a".repeat(fill), OpusTags.read(ogg(head, comments("LYRICS=" + "a".repeat(fill)), head), "LYRICS"))
    }

    @Test fun nothingToRead() {
        assertNull(OpusTags.read(ogg(head, comments("title=A", "lyrics= ")), "LYRICS"))
        assertNull(OpusTags.read(ogg(head), "LYRICS"))
        assertNull(OpusTags.read(ByteArrayInputStream("ID3 not an ogg file at all, just some text".toByteArray()), "LYRICS"))
        assertNull(OpusTags.read(ogg(head, comments("lyrics=abc").copyOf(30)), "LYRICS"))
    }
}
