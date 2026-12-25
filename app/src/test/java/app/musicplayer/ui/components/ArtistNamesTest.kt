package app.musicplayer.ui.components

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ArtistNamesTest {
    @Test fun `case, accents, punctuation and a leading the don't matter`() {
        assertTrue(sameArtist("Beyoncé", "beyonce"))
        assertTrue(sameArtist("The Beatles", "Beatles"))
        assertTrue(sameArtist("AC/DC", "ac-dc"))
        assertTrue(sameArtist("Simon & Garfunkel", "Simon and Garfunkel"))
    }

    @Test fun `another artist is not taken`() {
        assertFalse(sameArtist("Queen Latifah", "Queen"))
        assertFalse(sameArtist("Air Supply", "Air"))
    }

    @Test fun `names of symbols are compared as written`() {
        assertTrue(sameArtist("!!!", "!!!"))
        assertFalse(sameArtist("???", "!!!"))
    }
}
