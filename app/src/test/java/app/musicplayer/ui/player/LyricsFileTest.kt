package app.musicplayer.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LyricsFileTest {
    private fun file(lines: String) = "version: '1.0'\nmetadata:\n  title: A song\n  duration_ms: 234000\nlines:\n$lines\nplain: |-\n  Antes do\n\n  - text: not a line\n"

    @Test fun wordsBecomeEnhancedLrc() = assertEquals(
        "[00:10.02]<00:10.02>Antes <00:10.82>do<00:12.52>\n[00:13.00] It's: \"by line\"\n[01:01.00]<01:01.00>uh-<01:01.50>huh",
        LyricsFile.toWordSyncedLrc(file("""
            - text: Antes do
              start_ms: 10022
              end_ms: 12520
              words:
              - text: 'Antes '
                start_ms: 10022
              - text: do
                start_ms: 10821
            - text: 'It''s: "by line"'
              start_ms: 13001
              words: []
            - text: uh-huh
              words:
              - text: "uh\x2D"
                start_ms: 61000
              - text: huh
                start_ms: 61500
              start_ms: 61000
        """.trimIndent())),
    )

    @Test fun nothingWithoutWordTimes() {
        assertNull(LyricsFile.toWordSyncedLrc(file("- text: a\n  start_ms: 1000\n  end_ms: 2000")))
        assertNull(LyricsFile.toWordSyncedLrc("version: '1.0'\nlines: []\nplain: a"))
        assertNull(LyricsFile.toWordSyncedLrc(""))
    }

    @Test fun unexpectedFilesAreRefused() =
        assertNull(LyricsFile.toWordSyncedLrc(file("- text: |-\n    a\n  start_ms: 1000\n  words:\n  - text: a\n    start_ms: 1000")))
}
