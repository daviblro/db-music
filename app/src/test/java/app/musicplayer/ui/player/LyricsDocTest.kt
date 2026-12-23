package app.musicplayer.ui.player

import app.musicplayer.data.db.LyricsEntity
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

    @Test fun movingALineTakesTheOnesBelowAlong() {
        val doc = LyricsDoc.parse("[00:05.00] a\n\n[00:08.00]<00:08.00>b <00:08.50>c\n[00:12.00] d")
        assertEquals("[00:07.50] a\n\n[00:10.50]<00:10.50>b <00:11.00>c\n[00:14.50] d", doc.shiftFrom(0, 7500).toLrc())
        assertEquals("[00:05.00] a\n\n[00:07.00]<00:07.00>b <00:07.50>c\n[00:11.00] d", doc.shiftFrom(2, 7000).toLrc())
        assertEquals(doc, doc.shiftFrom(1, 7000))
        val late = doc.copy(offsetMs = 200)
        assertEquals(listOf(10_000L, null, 13_000L, 17_000L), late.shiftFrom(0, late.stampFor(10_000)).let { d -> d.lines.map(d::shownAt) })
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

    private val sample = "[00:10.02]<00:10.02>Antes <00:10.82>do <00:10.92>meu <00:11.14>vô <00:11.49>morrer<00:12.52>\n[00:13.00] by line\n[00:20.00]<00:20.00>uh-<00:20.50>huh"
    private fun line(s: String) = LyricsDoc.parse(s).lines[0]
    /** The first line of [s] after [change], as written to the file. */
    private fun edited(s: String, change: (EditLine) -> EditLine) = LyricsDoc.parse(s).update(0, change).toLrc()

    @Test fun wordTimesRoundTripAndNeverShow() {
        val doc = LyricsDoc.parse(sample)
        assertEquals(sample, doc.toLrc())
        assertEquals(listOf("Antes do meu vô morrer", "by line", "uh-huh"), doc.lines.map { it.text })
        assertEquals(listOf("Antes ", "do ", "meu ", "vô ", "morrer", ""), doc.lines[0].words.map { it.text })
        assertEquals(listOf(true, false, true), Lyrics.parse(sample).lines.map { it.words.isNotEmpty() })
        assertEquals(listOf("Antes do meu vô morrer", "by line", "uh-huh"), Lyrics.parse(sample).lines.map { it.text })
    }

    @Test fun wordTimesWithSpacesAroundThem() {
        assertEquals("[00:01.00]<00:01.00>A <00:02.00>B<00:03.00>", LyricsDoc.parse("[00:01.00] <00:01.00> A <00:02.00> B <00:03.00>").toLrc())
        assertEquals("[00:01.00]<00:01.00>Oh <00:02.00>yes", LyricsDoc.parse("[00:01.00] Oh <00:02.00> yes").toLrc())
        assertEquals("[00:01.00]<00:01.00>no line time", LyricsDoc.parse("<00:01.00>no line time").toLrc())
        assertEquals("[00:01.00]", LyricsDoc.parse("[00:01.00]<00:01.00>").toLrc())
    }

    @Test fun repeatedLinesGetTheirOwnWordTimes() =
        assertEquals("[00:05.00]<00:05.00>a <00:06.00>b\n[00:15.00]<00:15.00>a <00:16.00>b", LyricsDoc.parse("[00:15.00][00:05.00]<00:05.00>a <00:06.00>b").toLrc())

    @Test fun wordTimesFollowTheLine() {
        val s = "[00:01.00]<00:01.00>a <00:02.00>b<00:03.00>"
        assertEquals("[00:04.50]<00:04.50>a <00:05.50>b<00:06.50>", edited(s) { it.at(4500) })
        assertEquals("a b", edited(s) { it.at(null) })
        val shown = Lyrics.parse("[offset:-200]\n$s").lines[0]
        assertEquals(1200L, shown.timeMs)
        assertEquals(listOf(1200L, 2200L, 3200L), shown.words.map { it.timeMs })
        assertEquals("<00:00.00>a <00:01.50>b", LyricsDoc.shiftWords("<00:00.20>a <00:02.00>b", -500))
    }

    @Test fun editingTheTextKeepsWordTimes() {
        val s = "[00:01.00]<00:01.00>one <00:02.00>two <00:03.00>thr<00:03.50>ee<00:04.00>"
        fun to(new: String) = edited(s) { it.withText(new) }.removePrefix("[00:01.00]")
        assertEquals("<00:01.00>One <00:02.00>too, <00:03.00>thr<00:03.50>ee<00:04.00>", to("One too, three"))
        assertEquals("<00:01.00>one <00:03.00>thr<00:03.50>ee<00:04.00>", to("one three"))
        assertEquals("<00:02.00>two <00:03.00>thr<00:03.50>ee<00:04.00>", to("two three"))
        assertEquals("<00:01.00>one and <00:02.00>two <00:03.00>thr<00:03.50>ee<00:04.00>", to("one and two three"))
        assertEquals("<00:01.00>so one <00:02.00>two <00:03.00>thr<00:03.50>ee<00:04.00>", to("so one two three"))
        assertEquals("<00:01.00>something else<00:04.00>", to("something else"))
        assertEquals("[00:01.00]", edited(s) { it.withText("") })
        assertEquals("[00:01.00] new", edited("[00:01.00] old") { it.withText("new") })
    }

    @Test fun editedTextIsAlwaysWhatTheWordsAddUpTo() {
        val s = "[00:01.00]<00:01.00>one <00:02.00>two <00:02.50><00:03.00>thr<00:03.50>ee four<00:04.00>"
        val pool = listOf("one", "two", "three", "four", "x", "a longer")
        for (n in 0 until 6 * 6 * 6 * 6) {
            val new = listOf(n % 6, n / 6 % 6, n / 36 % 6, n / 216).take(1 + n % 4).joinToString(" ") { pool[it] }
            val e = line(s).withText(new)
            assertEquals(new, e.words.joinToString("") { it.text })
            assertEquals(e.words.map { it.timeMs }.sorted(), e.words.map { it.timeMs })
        }
    }

    @Test fun kinds() {
        assertEquals(LyricsKind.WORD_SYNCED, LyricsKind.of(sample))
        assertEquals(LyricsKind.SYNCED, LyricsKind.of("[00:01.00] a"))
        assertEquals(LyricsKind.PLAIN, LyricsKind.of("a"))
        assertEquals(listOf(LyricsKind.NONE, LyricsKind.NONE), listOf(null, " \n").map(LyricsKind::of))
    }

    @Test fun theBestLyricsAreShown() {
        val synced = "[00:01.00] a"; val word = "[00:01.00]<00:01.00>a"
        assertEquals(synced, Lyrics.best("a", synced))
        assertEquals("tag", Lyrics.best("tag", "file"))
        assertNull(Lyrics.best("", null))
        fun shown(saved: String, savedOver: LyricsKind, inFile: String?) = Lyrics.choose(LyricsEntity(1, saved, savedOver.ordinal), inFile)
        assertEquals("word times that arrive later win", word, shown(synced, LyricsKind.SYNCED, word))
        assertEquals("a choice made over them stays", synced, shown(synced, LyricsKind.WORD_SYNCED, word))
        assertEquals("never a worse or equal kind", word, shown(word, LyricsKind.NONE, synced))
        assertEquals("a", shown("a", LyricsKind.NONE, "b"))
        assertEquals(word, shown("", LyricsKind.WORD_SYNCED, word))
        assertEquals(word, Lyrics.choose(null, word))
    }
}
