package app.musicplayer.update

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.time.LocalDate

class ChangelogTest {
    private val sample = """
        # Changelog

        Intro text.

        ## Unreleased

        ### Added

        - Not released yet.

        ## [0.2.0-beta.2] - 2026-12-22

        ### Fixed

        - A fix.

        ### Added

        - **Settings › Audio:** a thing that
          wraps over lines.
        - Another.

        ## [0.1.0] - 2026-12-18

        No user-facing changes.

        [0.2.0-beta.2]: https://example.com/2
        [0.1.0]: https://example.com/1
    """.trimIndent()

    @Test fun readsReleases() {
        val (beta, first) = Changelog.parse(sample).also { assertEquals(2, it.size) }
        assertEquals("0.2.0", beta.number)
        assertEquals("beta 2", beta.channel)
        assertFalse(beta.stable)
        assertEquals(LocalDate.of(2026, 12, 22), beta.date)
        assertEquals(
            listOf(
                Change(ChangeKind.ADDED, "**Settings › Audio:** a thing that wraps over lines."),
                Change(ChangeKind.ADDED, "Another."),
                Change(ChangeKind.FIXED, "A fix."),
            ),
            beta.changes,
        )
        assertEquals(listOf(ChangeKind.ADDED to 2, ChangeKind.FIXED to 1), beta.counts)
        assertTrue(first.stable)
        assertTrue(first.changes.isEmpty())
        assertEquals("No user-facing changes.", first.note)
    }

    @Test fun highlightsKeepEveryCategory() {
        val changes = List(10) { Change(ChangeKind.ADDED, "a$it") } + Change(ChangeKind.CHANGED, "c") + Change(ChangeKind.FIXED, "f")
        assertEquals(listOf("a0", "a1", "a2", "a3", "c", "f"), highlights(changes).map { it.text })
    }

    @Test fun readsTheAppsOwnChangelog() {
        val file = listOf(File("../CHANGELOG.md"), File("CHANGELOG.md")).first { it.exists() }
        val releases = Changelog.parse(file.readText())
        assertTrue(releases.size >= 12)
        releases.forEach { r ->
            assertTrue(r.version, r.date != null && (r.changes.isNotEmpty() || r.note.isNotEmpty()))
            assertTrue(r.version, r.changes.isEmpty() || r.note.isEmpty())
        }
        assertEquals(releases.sortedByDescending { SemVer.parse(it.version) }, releases)
    }
}
