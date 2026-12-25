package app.musicplayer.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder

class ExtraFormatsTest {
    private val external = "com.android.externalstorage.documents"

    @Test fun `paths come from the ids of providers that hold them`() {
        assertEquals("/storage/emulated/0/Music/a.ape", ExtraFormats.documentPath(external, "primary:Music/a.ape"))
        assertEquals("/storage/1A2B-3C4D/a.wv", ExtraFormats.documentPath(external, "1A2B-3C4D:a.wv"))
        assertEquals("/storage/emulated/0/Documents/x/a.dsf", ExtraFormats.documentPath(external, "home:x/a.dsf"))
        assertEquals("/storage/emulated/0/Download/a.ape", ExtraFormats.documentPath("downloads", "raw:/storage/emulated/0/Download/a.ape"))
        assertNull(ExtraFormats.documentPath("downloads", "msf:42"))
    }

    @Test fun `disc and track share one number`() {
        assertEquals(3, ExtraFormats.trackOf("3/12", ""))
        assertEquals(2003, ExtraFormats.trackOf("3/12", "2/2"))
        assertEquals(1000, ExtraFormats.trackOf("", "1"))
        assertEquals(0, ExtraFormats.trackOf("A1", ""))
    }

    @Test fun `the ID3 tag of a DSF file is read`() {
        val tags = read(dsf(id3("TIT2" to "Title", "TPE1" to "Artist", "TCON" to "17", "TRCK" to "3/12", "TPOS" to "2")))
        assertEquals(listOf("Title", "Artist", "", "", "Rock", "", "3", "2"), tags)
    }

    @Test fun `a DSF file without a tag gives none`() {
        assertNull(read(dsf(null)))
        assertNull(read(dsf(ByteArray(64))))
    }

    private fun read(bytes: ByteArray): List<String>? {
        val f = File.createTempFile("tag", ".dsf")
        try {
            f.writeBytes(bytes)
            return RandomAccessFile(f, "r").use { ExtraFormats.dsfTags(it.channel) }
        } finally {
            f.delete()
        }
    }

    private fun dsf(tag: ByteArray?): ByteArray {
        val head = ByteBuffer.allocate(28).order(ByteOrder.LITTLE_ENDIAN)
        head.put("DSD ".toByteArray()).putLong(28).putLong(28L + (tag?.size ?: 0)).putLong(if (tag == null) 0 else 28)
        return head.array() + (tag ?: ByteArray(0))
    }

    private fun id3(vararg frames: Pair<String, String>): ByteArray {
        val body = ByteArrayOutputStream()
        for ((id, value) in frames) {
            body.write(id.toByteArray())
            body.write(byteArrayOf(0, 0, 0, (value.length + 1).toByte(), 0, 0, 0))
            body.write(value.toByteArray())
        }
        val n = body.size()
        return "ID3".toByteArray() + byteArrayOf(3, 0, 0, 0, 0, (n shr 7).toByte(), (n and 127).toByte()) + body.toByteArray()
    }
}
