package app.musicplayer.playback

import org.junit.Assert.assertEquals
import org.junit.Test

class ResumeQueueTest {
    private val library = mapOf(1L to "a", 2L to "b", 3L to "c")

    @Test fun keepsTheSongAndPositionWhenEarlierSongsAreGone() =
        assertEquals(Triple(listOf("a", "b", "c"), 1, 5000L), resumeQueue(listOf("1", "9", "2", "3"), 2, 5000L, library::get))

    @Test fun startsTheNextSongFromTheBeginningWhenTheCurrentOneIsGone() =
        assertEquals(Triple(listOf("a", "b"), 1, 0L), resumeQueue(listOf("1", "9", "2"), 1, 5000L, library::get))

    @Test fun staysInsideTheQueueWhenTheLastSongIsGone() =
        assertEquals(Triple(listOf("a", "b"), 1, 0L), resumeQueue(listOf("1", "2", "9"), 2, 5000L, library::get))

    @Test fun emptyQueue() = assertEquals(Triple(emptyList<String>(), 0, 0L), resumeQueue(listOf(""), 0, 5000L, library::get))
}
