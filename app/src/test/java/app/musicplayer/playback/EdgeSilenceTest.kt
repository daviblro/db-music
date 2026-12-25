package app.musicplayer.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** 1000 mono frames a second, so a frame is a millisecond. */
class EdgeSilenceTest {
    private fun tone(ms: Int) = ShortArray(ms) { 8000 }
    private fun quiet(ms: Int) = ShortArray(ms) { 300 }
    private fun silence(ms: Int) = ShortArray(ms) { (it % 3).toShort() }

    /** Plays [song] in small buffers, starting at [from]; [endAt] stops early, like a change of speed does. */
    private fun play(song: ShortArray, from: Int = 0, endAt: Int = song.size, duration: Long = song.size * 1000L): Pair<ShortArray, Long> {
        val p = EdgeSilence()
        p.configure(AudioProcessor.AudioFormat(1000, 1, C.ENCODING_PCM_16BIT))
        p.enabled = true
        p.flush(AudioProcessor.StreamMetadata.DEFAULT)
        p.start(from * 1000L, duration)
        val out = mutableListOf<Short>()
        fun drain() { val b = p.output.order(ByteOrder.nativeOrder()); while (b.hasRemaining()) out += b.getShort() }
        song.toList().subList(from, endAt).chunked(70).forEach { part ->
            val b = ByteBuffer.allocateDirect(part.size * 2).order(ByteOrder.nativeOrder())
            part.forEach(b::putShort); b.flip()
            p.queueInput(b); drain()
            assertEquals(0, b.remaining())
        }
        p.queueEndOfStream(); drain()
        return out.toShortArray() to p.skippedFrames
    }

    @Test fun `silence at both ends goes, the music stays`() {
        val (out, skipped) = play(silence(700) + tone(5000) + silence(900))
        assertArrayEquals(tone(5000), out)
        assertEquals(1600L, skipped)
    }

    @Test fun `rests and quiet parts inside a song are untouched`() {
        val song = tone(2000) + silence(1500) + tone(500) + quiet(3000) + silence(400) + tone(20) + quiet(800)
        val (out, skipped) = play(song)
        assertArrayEquals(song, out)
        assertEquals(0L, skipped)
    }

    @Test fun `starting in the middle keeps the rest that is there`() {
        val song = tone(20_000) + silence(1000) + tone(20_000)
        assertArrayEquals(song.copyOfRange(20_300, song.size), play(song, from = 20_300).first)
    }

    @Test fun `stopping the stream early gives back the silence`() {
        val song = tone(3000) + silence(2000) + tone(3000)
        assertArrayEquals(song.copyOfRange(0, 4000), play(song, endAt = 4000).first)
    }

    @Test fun `long silence loses ten seconds at most, and an unknown length keeps its end`() {
        assertEquals(5000 + 5000, play(silence(15_000) + tone(5000)).first.size, 70)
        assertArrayEquals(tone(3000) + silence(500), play(tone(3000) + silence(500), duration = C.TIME_UNSET).first)
    }

    private fun assertEquals(expected: Int, actual: Int, delta: Int) = assertEquals(expected.toDouble(), actual.toDouble(), delta.toDouble())
}
