package app.musicplayer.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SemVerTest {
    private fun v(s: String) = SemVer.parse(s)!!

    @Test fun ordersReleases() {
        val sorted = listOf("0.1.0", "0.1.1", "0.2.0-beta.1", "0.2.0-beta.2", "0.2.0-beta.10", "0.2.0-rc.1", "0.2.0", "1.0.0", "10.0.0")
        assertEquals(sorted, sorted.shuffled().map(::v).sorted().map { it.toString() })
    }

    @Test fun preReleaseIsBelowRelease() = assertTrue(v("1.0.0-beta.1") < v("1.0.0"))

    @Test fun rejectsOtherStrings() {
        assertNull(SemVer.parse("v1.0.0"))
        assertNull(SemVer.parse("1.0"))
    }

    @Test fun notesDropTitleAndFooter() {
        val body = "## What's new in Music 0.2.0\n\n### Added\n\n- Thing\n\n---\n\n**Music** is a player."
        assertEquals("### Added\n\n- Thing", Updater.notesText(body))
    }
}
