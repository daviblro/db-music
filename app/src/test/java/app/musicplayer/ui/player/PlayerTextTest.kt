package app.musicplayer.ui.player

import org.junit.Assert.assertEquals
import org.junit.Test

class PlayerTextTest {
    @Test fun timesAreSpokenInWords() {
        assertEquals("0 seconds", spokenTime(0))
        assertEquals("0 seconds", spokenTime(-5))
        assertEquals("1 minute 5 seconds", spokenTime(65_900))
        assertEquals("2 hours 1 second", spokenTime(7_201_000))
    }

    @Test fun swingGoesThereAndBack() =
        assertEquals(listOf(0f, 0.5f, 1f, 0.5f, 0f, 0.5f), listOf(0L, 5, 10, 15, 20, 25).map { swing(it, 10) })

    @Test fun lyricsFilesOfOlderEncodingsAreRead() {
        val text = "[00:01.00] vô não"
        assertEquals(text, decodeLyrics(text.toByteArray(Charsets.UTF_8)))
        assertEquals(text, decodeLyrics(text.toByteArray(charset("windows-1252"))))
        assertEquals(text, decodeLyrics(text.toByteArray(Charsets.UTF_16)))
        assertEquals("[00:01.00] v", decodeLyrics(text.toByteArray(Charsets.UTF_8), 12))
    }
}
