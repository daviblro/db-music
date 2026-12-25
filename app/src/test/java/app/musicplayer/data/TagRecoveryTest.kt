package app.musicplayer.data

import org.junit.Assert.assertEquals
import org.junit.Test

class TagRecoveryTest {
    private fun on(now: String?, broken: String? = null, hasCopy: Boolean = true) = recoveryFor(hasCopy, now, "old", "new", broken)

    @Test fun `a whole file, old or new, needs nothing`() {
        assertEquals(Recovery.DISCARD, on("old"))
        assertEquals(Recovery.DISCARD, on("new"))
        assertEquals(Recovery.DISCARD, on("new", broken = "half"))
    }

    @Test fun `a half written file is restored`() {
        assertEquals(Recovery.RESTORE, on("half"))
        assertEquals(Recovery.RESTORE, on("half", broken = "half"))
    }

    @Test fun `the copy is kept while the file can't be read`() {
        assertEquals(Recovery.KEEP, on(null))
        assertEquals(Recovery.KEEP, on(null, broken = "half"))
    }

    @Test fun `a file changed after a failed restore is left alone`() {
        assertEquals(Recovery.DISCARD, on("other", broken = "half"))
    }

    @Test fun `without the copy there is nothing to do`() {
        assertEquals(Recovery.DISCARD, on("half", hasCopy = false))
        assertEquals(Recovery.DISCARD, on(null, hasCopy = false))
    }
}
