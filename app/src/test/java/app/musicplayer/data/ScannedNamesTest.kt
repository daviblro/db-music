package app.musicplayer.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.charset.Charset

class ScannedNamesTest {
    @Test fun garbledUtf8IsUndone() {
        for (name in listOf("♪ Mahito - A Essência da Alma", "SWEET ★ HONEY", "Beggin’", "à Á í", "日本語", "Привет", "🎵"))
            for (wrong in listOf("windows-1252", "windows-1250")) {
                // Bytes these encodings don't define come out of the scanner as control characters
                val garbled = name.toByteArray().map { b -> String(byteArrayOf(b), Charset.forName(wrong)).takeIf { it != "\uFFFD" } ?: "${(b.toInt() and 0xFF).toChar()}" }.joinToString("")
                assertEquals(name, ScannedNames.ungarble(garbled))
                assertEquals(name, ScannedNames.choose(garbled, null))
            }
    }

    @Test fun goodNamesStay() {
        for (name in listOf("Titãs", "Barão Vermelho", "Ação", "Tiến Lên", "Łódź", "Ătît", "Beyoncé – “Halo”", "日本語", "Привет", "AC/DC", "É", "ÃO", "")) {
            assertEquals(name, ScannedNames.ungarble(name))
            assertEquals(name, ScannedNames.choose(name, null))
            assertEquals(name, ScannedNames.choose(name, name))
        }
        assertFalse(ScannedNames.suspicious("Titãs"))
        assertTrue(ScannedNames.suspicious("Tităs"))
    }

    @Test fun theTagSettlesWhatTheScannerGuessed() {
        assertEquals("Titãs", ScannedNames.choose("Tităs", "Titãs"))
        assertEquals("5ª sinfonia", ScannedNames.choose("5Ş sinfonia", "5ª sinfonia"))
        assertEquals("♪ Sun Wukong", ScannedNames.choose("â™Ş Sun Wukong", "♪ Sun Wukong"))
        assertEquals("a tag that is garbled itself", "MPBebê", ScannedNames.choose("MPBebê", "MPBebÃª"))
        // Tags that claim to be Latin-1 but aren't: the scanner is right
        assertEquals("Привет", ScannedNames.choose("Привет", "Ïðèâåò"))
        assertEquals("brandeburški", ScannedNames.choose("brandeburški", "brandebur\u009Aki"))
    }

    private fun size7(n: Int) = byteArrayOf((n shr 21 and 127).toByte(), (n shr 14 and 127).toByte(), (n shr 7 and 127).toByte(), (n and 127).toByte())
    private fun size8(n: Int) = byteArrayOf((n shr 24).toByte(), (n shr 16).toByte(), (n shr 8).toByte(), n.toByte())

    private fun read(version: Int, vararg frames: Pair<String, ByteArray>): Map<String, String> {
        val body = frames.fold(ByteArray(0)) { a, (id, data) ->
            a + id.toByteArray() + when (version) { 2 -> size8(data.size).drop(1).toByteArray(); 3 -> size8(data.size) + ByteArray(2); else -> size7(data.size) + ByteArray(2) } + data
        } + ByteArray(50)
        val f = File.createTempFile("tag", ".mp3")
        try {
            f.writeBytes("ID3".toByteArray() + byteArrayOf(version.toByte(), 0, 0) + size7(body.size) + body + ByteArray(100) { -1 })
            return ScannedNames.readId3(f)
        } finally { f.delete() }
    }

    @Test fun readsTextFramesOfEveryVersion() {
        val utf16 = byteArrayOf(1, -1, -2) + "♪ Essência\u0000".toByteArray(Charsets.UTF_16LE)
        val cover = ByteArray(70_000) { 7 }
        assertEquals(mapOf("TIT2" to "♪ Essência", "TPE1" to "Titãs"), read(3, "TIT2" to utf16, "APIC" to cover, "TPE1" to byteArrayOf(0) + "Titãs".toByteArray(Charsets.ISO_8859_1)))
        assertEquals(mapOf("TIT2" to "♪ Essência", "TALB" to "É"), read(4, "APIC" to cover, "TIT2" to utf16, "TALB" to byteArrayOf(3) + "É".toByteArray()))
        assertEquals(mapOf("TIT2" to "♪ Essência"), read(2, "PIC" to cover, "TT2" to utf16))
        assertEquals(mapOf("TCON" to "Forró"), read(4, "TCON" to byteArrayOf(3) + "Forró".toByteArray()))
        assertEquals(emptyMap<String, String>(), read(4, "TCON" to byteArrayOf(3) + "(17)".toByteArray()))
    }

    @Test fun notATag() {
        val f = File.createTempFile("tag", ".flac")
        try { f.writeBytes(ByteArray(200) { 5 }); assertEquals(emptyMap<String, String>(), ScannedNames.readId3(f)) } finally { f.delete() }
    }
}
