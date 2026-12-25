package app.musicplayer.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ChecksumTest {
    private val sums = "ABC123  OwnMusic-1.0.0-release.apk\r\ndef456 *other.apk\n"

    @Test fun findsTheFilesHash() {
        assertEquals("abc123", Updater.checksumFor(sums, "OwnMusic-1.0.0-release.apk"))
        assertEquals("def456", Updater.checksumFor(sums, "other.apk"))
    }

    @Test fun unlistedFileHasNone() {
        assertNull(Updater.checksumFor(sums, "missing.apk"))
        assertNull(Updater.checksumFor("", "other.apk"))
    }
}
