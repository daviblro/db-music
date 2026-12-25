package app.musicplayer.ui

import app.musicplayer.ui.screens.deleteMessage
import app.musicplayer.ui.screens.sampleRateLabel
import org.junit.Assert.assertEquals
import org.junit.Test

class LibraryMessagesTest {
    @Test
    fun deleteReportsWhatActuallyWent() {
        assertEquals("Deleted", deleteMessage(1, 1))
        assertEquals("Deleted 3 songs", deleteMessage(3, 3))
        assertEquals("Couldn't delete the song", deleteMessage(0, 1))
        assertEquals("Couldn't delete 3 songs", deleteMessage(0, 3))
        assertEquals("Deleted 2 of 3 songs", deleteMessage(2, 3))
    }

    @Test
    fun sampleRateKeepsItsDecimal() {
        assertEquals("48 kHz", sampleRateLabel(48000))
        assertEquals("%.1f kHz".format(44.1f), sampleRateLabel(44100))
    }
}
