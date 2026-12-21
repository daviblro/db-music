package app.musicplayer.ui.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Test

class LyricsDocTest {
    private fun times(s: String) = LyricsDoc.parse(s).lines.map { it.timeMs }

    @Test fun parsesTimesOfAnyPrecision() =
        assertEquals(listOf(1000L, 2500L, 3250L, 4123L, 6_000_000L), times("[00:01]a\n[00:02.5]b\n[00:03.25] c\n[00:04.123]d\n[100:00.00]e"))

    @Test fun roundTripKeepsHeadersOffsetAndPrecision() {
        val s = "[ti:Song]\n[ar:Someone]\n[offset:-200]\n[00:01.00] a\n\n[00:02.123] b\n[00:09.00]"
        assertEquals(s, LyricsDoc.parse(s).toLrc())
    }

    @Test fun positiveOffsetShowsLaterAndIsWrittenNegated() {
        val doc = LyricsDoc.parse("[01:05.50] a").copy(offsetMs = 200)
        assertEquals(65_700L, doc.shownAt(doc.lines[0]))
        assertEquals("[offset:-200]\n[01:05.50] a", doc.toLrc())
        assertEquals("[offset:+300]\n[01:05.50] a", doc.copy(offsetMs = -300).toLrc())
        assertEquals(-300L, LyricsDoc.parse("[offset:+300]\n[01:05.50] a").offsetMs)
    }

    @Test fun clampedTimesComeBackWhenTheOffsetIsUndone() {
        val saved = LyricsDoc.parse("[00:00.50] a\n[00:05.00] b").copy(offsetMs = -1000).toLrc()
        val doc = LyricsDoc.parse(saved)
        assertEquals(1, doc.clampedLines)
        assertEquals(listOf(0L, 4000L), doc.lines.map(doc::shownAt))
        assertEquals("[00:00.50] a\n[00:05.00] b", doc.copy(offsetMs = 0).toLrc())
    }

    @Test fun stampShowsTheLineAtThatPosition() {
        val doc = LyricsDoc(offsetMs = 200, lines = listOf(EditLine(0, null, "a")))
        val stamped = doc.update(0) { it.copy(timeMs = doc.stampFor(10_000)) }
        assertEquals(10_000L, stamped.shownAt(stamped.lines[0]))
        assertEquals(0L, doc.stampFor(50))
    }

    @Test fun repeatedTimestampsBecomeSeparateLines() =
        assertEquals("[00:12.00] Chorus\n[00:30.00] Verse\n[01:05.00] Chorus", LyricsDoc.parse("[00:12.00][01:05.00] Chorus\n[00:30.00] Verse").toLrc())

    @Test fun activeLine() {
        val doc = LyricsDoc.parse("[00:05.00] a\n[00:10.00] b\n[00:10.00] c\n[00:20.00]")
        assertEquals(listOf(-1, 0, 2, -1), listOf(4_999L, 5_000L, 12_000L, 20_000L).map(doc::activeIndex))
        assertEquals(1, LyricsDoc.parse("[00:05.00] a\n[00:10.00] b").activeIndex(999_999))
        assertEquals(-1, LyricsDoc().activeIndex(0))
    }

    @Test fun halfTimedLyricsKeepTheirOrder() {
        val doc = LyricsDoc.parse("one\ntwo\nthree").update(1) { it.copy(timeMs = 3000) }
        assertEquals("one\n[00:03.00] two\nthree", doc.toLrc())
        assertEquals(1, doc.timedTextLines)
        assertEquals("three", doc.nextTextLine(1)?.text)
        assertNull(doc.nextTextLine(2))
    }

    @Test fun linesAreWrittenInTimeOrder() {
        val doc = LyricsDoc.parse("[00:01.00] a\n\n[00:02.00] b").update(0) { it.copy(timeMs = 3000) }
        assertEquals("[00:02.00] b\n[00:03.00] a\n", doc.toLrc())
    }

    @Test fun plainTextStaysAsItIs() {
        val s = "[Verse 1: Someone]\nfirst\n\nsecond"
        assertEquals(s, LyricsDoc.parse(s).toLrc())
        assertFalse(Lyrics.parse(s).synced)
        assertEquals(4, Lyrics.parse(s).lines.size)
    }

    @Test fun playerAppliesTheOffset() =
        assertEquals(listOf(LyricLine(1200, "a"), LyricLine(2200, "b")), Lyrics.parse("[offset:-200]\n[00:02.00]b\n[00:01.00]a\nuntimed").lines)
}
