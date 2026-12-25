package app.musicplayer.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsSearchTest {
    private fun titles(q: String) = findSettings(q).map { it.title }

    @Test fun findsSingleSettings() {
        assertTrue("Keep shuffle mode" in titles("shuffle"))
        assertTrue("Playback engine" in titles("Engine"))
        assertTrue("Custom decoder" in titles("decoder"))
        assertEquals(listOf("ReplayGain preamp"), titles("preamp"))
    }

    @Test fun everyWordMustMatch() {
        assertEquals(listOf("Symbols to split genres", "Multiple genres support").sorted(), titles("split genres").sorted())
    }

    @Test fun blankFindsNothing() {
        assertTrue(findSettings("  ").isEmpty())
    }

    @Test fun everyHitHasAPageName() {
        "abcdefghijklmnopqrstuvwxyz".forEach { c -> findSettings("$c").forEach { assertTrue(it.page, it.page in PAGE_TITLES) } }
    }
}
