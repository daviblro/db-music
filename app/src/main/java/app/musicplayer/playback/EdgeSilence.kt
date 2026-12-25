package app.musicplayer.playback

import androidx.media3.common.C
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.Timeline
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.audio.SonicAudioProcessor
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs

/**
 * "Gapless playback": drops the silence a song starts and ends with, and nothing else. Media3's own silence skipping
 * also shortens rests and quiet passages inside a song, which is heard as a piece of it missing.
 */
@UnstableApi
class EdgeSilence : BaseAudioProcessor() {
    var enabled = false
    /** Frames dropped since the last flush; the player adds them to its position. */
    var skippedFrames = 0L
        private set
    private var leading = false
    private var startUs = 0L
    private var durationUs = C.TIME_UNSET
    private var framesIn = 0L
    /** Silence near the end of the song, kept back until it is known whether more music follows. */
    private var held = ByteArray(0)
    private var heldSize = 0
    /** Silence is being taken in without anything coming out. */
    val trimming get() = heldSize > 0 || leading && skippedFrames > 0

    private val frameSize get() = inputAudioFormat.channelCount * 2
    private fun us(frames: Long) = frames * 1_000_000 / inputAudioFormat.sampleRate

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat =
        if (inputAudioFormat.encoding == C.ENCODING_PCM_16BIT) inputAudioFormat else throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)

    override fun isActive() = super.isActive() && enabled

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        val period = streamMetadata.periodUid?.takeIf { !streamMetadata.timeline.isEmpty }
        start(streamMetadata.positionOffsetUs, period?.let { streamMetadata.timeline.getPeriodByUid(it, Timeline.Period()).durationUs } ?: C.TIME_UNSET)
    }

    internal fun start(positionUs: Long, songUs: Long) {
        startUs = positionUs
        durationUs = songUs
        leading = positionUs < 100_000
        framesIn = 0; skippedFrames = 0; heldSize = 0
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        if (!inputBuffer.hasRemaining()) return
        inputBuffer.order(ByteOrder.nativeOrder())
        val limit = inputBuffer.limit()
        val size = frameSize
        var from = inputBuffer.position()
        val atUs = startUs + us(framesIn)
        framesIn += (limit - from) / size
        if (leading) {
            var p = from
            while (p < limit && silent(inputBuffer, p)) p += size
            skippedFrames += (p - from) / size
            from = p
            if (from < limit || us(skippedFrames) >= MAX_US) leading = false
        }
        // Everything up to the last sound goes out; silence after it waits, but only where the song could be ending
        var end = limit
        if (durationUs != C.TIME_UNSET && atUs >= durationUs - MAX_US) while (end > from && silent(inputBuffer, end - size)) end -= size
        if (end > from) {
            val out = replaceOutputBuffer(heldSize + end - from)
            out.put(held, 0, heldSize)
            inputBuffer.position(from).limit(end)
            out.put(inputBuffer).flip()
            inputBuffer.limit(limit)
            heldSize = 0
        }
        val rest = limit - end
        if (rest > 0) {
            if (held.size < heldSize + rest) held = held.copyOf(maxOf(heldSize + rest, held.size * 2))
            inputBuffer.position(end)
            inputBuffer.get(held, heldSize, rest)
            heldSize += rest
        }
        inputBuffer.position(limit)
    }

    override fun onQueueEndOfStream() {
        if (heldSize == 0) return
        // The player also drains here in the middle of a song (a new speed): then the silence is part of the music
        if (durationUs - (startUs + us(framesIn)) < END_US) skippedFrames += heldSize / frameSize
        else replaceOutputBuffer(heldSize).put(held, 0, heldSize).flip()
        heldSize = 0
    }

    override fun onReset() { enabled = false; held = ByteArray(0); heldSize = 0; skippedFrames = 0 }

    private fun silent(b: ByteBuffer, at: Int): Boolean {
        for (i in at until at + frameSize step 2) if (abs(b.getShort(i).toInt()) > THRESHOLD) return false
        return true
    }

    private companion object {
        /** -60 dB: below what is heard, above the noise a lossy encoder leaves in silence. */
        const val THRESHOLD = 33
        const val MAX_US = 10_000_000L
        const val END_US = 500_000L
    }
}

/** The app's audio chain: effects, silence between songs, then speed and pitch. */
@UnstableApi
class AudioChain : DefaultAudioSink.AudioProcessorChain {
    private val edges = EdgeSilence()
    private val sonic = SonicAudioProcessor()
    private val processors = arrayOf<AudioProcessor>(EffectsProcessor(), edges, sonic)

    override fun getAudioProcessors() = processors
    override fun applyPlaybackParameters(playbackParameters: PlaybackParameters) =
        playbackParameters.also { sonic.setSpeed(it.speed); sonic.setPitch(it.pitch) }
    override fun applySkipSilenceEnabled(skipSilenceEnabled: Boolean) = skipSilenceEnabled.also { edges.enabled = it }
    override fun getMediaDuration(playoutDuration: Long) = if (sonic.isActive) sonic.getMediaDuration(playoutDuration) else playoutDuration
    override fun getSkippedOutputFrameCount() = edges.skippedFrames

    /**
     * [sink] running this chain. The player decodes no further ahead than what it thinks is waiting to be heard, and it
     * counts trimmed silence as that: it would take seconds over it, leaving the gap. An unknown size makes it hurry.
     */
    fun wrap(sink: AudioSink): AudioSink = object : ForwardingAudioSink(sink) {
        override fun getAudioTrackBufferSizeUs() = if (edges.trimming) C.TIME_UNSET else super.getAudioTrackBufferSizeUs()
    }
}
