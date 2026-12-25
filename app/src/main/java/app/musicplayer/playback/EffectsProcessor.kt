package app.musicplayer.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/** Parameters shared between UI/settings and the audio thread. */
object EffectsParams {
    val FREQS_10 = floatArrayOf(32f, 64f, 125f, 250f, 500f, 1000f, 2000f, 4000f, 8000f, 16000f)
    val FREQS_16 = floatArrayOf(25f, 40f, 63f, 100f, 160f, 250f, 400f, 630f, 1000f, 1600f, 2500f, 4000f, 6300f, 10000f, 14000f, 18000f)
    val FREQS_32 = FloatArray(32) { (20.0 * 1000.0.pow(it / 31.0)).toFloat() }

    @Volatile var enabled = false
    /** true when the System engine is selected: platform effects run instead of this chain */
    @Volatile var bypass = false
    @Volatile var freqs: FloatArray = FREQS_10
    /** gains in dB, one per band, -12..12 */
    @Volatile var gains: FloatArray = FloatArray(10)
    /** 0..1000 */
    @Volatile var bassBoost = 0
    /** 0..1000 */
    @Volatile var surround = 0
    /** 0..1000 -> up to +12 dB */
    @Volatile var volumeBoost = 0
    /** AutoEq headphone correction, applied before the equalizer (null = none). */
    @Volatile var correction: AutoEq.Profile? = null
    @Volatile var version = 0

    fun bump() { version++ }
}

private class Biquad {
    var b0 = 1.0; var b1 = 0.0; var b2 = 0.0; var a1 = 0.0; var a2 = 0.0
    private val z1 = DoubleArray(8); private val z2 = DoubleArray(8)

    fun peaking(fs: Double, f0: Double, q: Double, db: Double) {
        val a = 10.0.pow(db / 40)
        val w = 2 * PI * f0 / fs
        val alpha = sin(w) / (2 * q)
        val a0 = 1 + alpha / a
        b0 = (1 + alpha * a) / a0; b1 = -2 * cos(w) / a0; b2 = (1 - alpha * a) / a0
        a1 = -2 * cos(w) / a0; a2 = (1 - alpha / a) / a0
    }

    fun lowShelf(fs: Double, f0: Double, db: Double, q: Double = 1 / sqrt(2.0)) {
        val a = 10.0.pow(db / 40)
        val w = 2 * PI * f0 / fs
        val alpha = sin(w) / (2 * q)
        val cw = cos(w); val sa = 2 * sqrt(a) * alpha
        val a0 = (a + 1) + (a - 1) * cw + sa
        b0 = a * ((a + 1) - (a - 1) * cw + sa) / a0
        b1 = 2 * a * ((a - 1) - (a + 1) * cw) / a0
        b2 = a * ((a + 1) - (a - 1) * cw - sa) / a0
        a1 = -2 * ((a - 1) + (a + 1) * cw) / a0
        a2 = ((a + 1) + (a - 1) * cw - sa) / a0
    }

    fun highShelf(fs: Double, f0: Double, db: Double, q: Double) {
        val a = 10.0.pow(db / 40)
        val w = 2 * PI * f0 / fs
        val alpha = sin(w) / (2 * q)
        val cw = cos(w); val sa = 2 * sqrt(a) * alpha
        val a0 = (a + 1) - (a - 1) * cw + sa
        b0 = a * ((a + 1) + (a - 1) * cw + sa) / a0
        b1 = -2 * a * ((a - 1) + (a + 1) * cw) / a0
        b2 = a * ((a + 1) + (a - 1) * cw - sa) / a0
        a1 = 2 * ((a - 1) - (a + 1) * cw) / a0
        a2 = ((a + 1) - (a - 1) * cw - sa) / a0
    }

    fun process(x: Double, ch: Int): Double {
        val y = b0 * x + z1[ch]
        z1[ch] = b1 * x - a1 * y + z2[ch]
        z2[ch] = b2 * x - a2 * y
        return y
    }

    fun keepState(old: Biquad) { old.z1.copyInto(z1); old.z2.copyInto(z2) }
}

/**
 * The "enhanced" DSP chain: AutoEq headphone correction, N-band graphic EQ, bass shelf, stereo widening and a gain stage
 * followed by a simple look-ahead-free soft limiter. Works on 16-bit PCM and float PCM.
 */
@UnstableApi
class EffectsProcessor : BaseAudioProcessor() {
    private var filters: Array<Biquad> = emptyArray()
    private var correction: Array<Biquad> = emptyArray()
    private var correctionGain = 1.0
    private val bass = Biquad()
    private var builtVersion = -1
    private var limiterGain = 1.0

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.encoding != C.ENCODING_PCM_16BIT && inputAudioFormat.encoding != C.ENCODING_PCM_FLOAT) {
            throw AudioProcessor.UnhandledAudioFormatException(inputAudioFormat)
        }
        builtVersion = -1
        return inputAudioFormat
    }

    private fun rebuild() {
        val fs = inputAudioFormat.sampleRate.toDouble()
        val f = EffectsParams.freqs
        val g = EffectsParams.gains
        val q = if (f.size >= 32) 4.3 else if (f.size >= 16) 2.1 else 1.41
        // New filters go on from the old ones' state: starting from zero clicks while a band is dragged
        val old = filters
        filters = Array(f.size) { i ->
            Biquad().apply { if (old.size == f.size) keepState(old[i]); peaking(fs, f[i].toDouble().coerceAtMost(fs * 0.45), q, g.getOrElse(i) { 0f }.toDouble()) }
        }
        bass.lowShelf(fs, 120.0, EffectsParams.bassBoost / 1000.0 * 12.0)
        val profile = EffectsParams.correction
        val oldCorrection = correction
        correction = profile?.filters?.mapIndexed { i, f ->
            val fc = f.fc.coerceAtMost(fs * 0.45)
            Biquad().apply {
                if (oldCorrection.size == profile.filters.size) keepState(oldCorrection[i])
                when (f.type) { 'L' -> lowShelf(fs, fc, f.gainDb, f.q); 'H' -> highShelf(fs, fc, f.gainDb, f.q); else -> peaking(fs, fc, f.q, f.gainDb) }
            }
        }?.toTypedArray() ?: emptyArray()
        correctionGain = 10.0.pow((profile?.preampDb ?: 0.0) / 20)
        builtVersion = EffectsParams.version
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return
        val out = replaceOutputBuffer(remaining)
        val active = !EffectsParams.bypass && (EffectsParams.enabled || EffectsParams.bassBoost > 0 || EffectsParams.surround > 0 ||
            EffectsParams.volumeBoost > 0 || EffectsParams.correction != null)
        if (!active) {
            out.put(inputBuffer); out.flip(); return
        }
        if (builtVersion != EffectsParams.version) rebuild()
        val channels = inputAudioFormat.channelCount
        val isFloat = inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT
        val bytesPer = if (isFloat) 4 else 2
        val frames = remaining / (bytesPer * channels)
        val src = inputBuffer.order(ByteOrder.nativeOrder())
        val eqOn = EffectsParams.enabled
        val corr = correction
        val corrGain = correctionGain
        val bassOn = EffectsParams.bassBoost > 0
        val width = 1.0 + EffectsParams.surround / 1000.0 * 1.5
        val gain = 10.0.pow(EffectsParams.volumeBoost / 1000.0 * 12.0 / 20.0)
        val frame = DoubleArray(channels)
        repeat(frames) {
            for (c in 0 until channels) {
                frame[c] = if (isFloat) src.getFloat().toDouble() else src.getShort() / 32768.0
            }
            for (c in 0 until channels) {
                var x = frame[c]
                if (corr.isNotEmpty()) { x *= corrGain; for (f in corr) x = f.process(x, c) }
                if (eqOn) for (f in filters) x = f.process(x, c)
                if (bassOn) x = bass.process(x, c)
                frame[c] = x * gain
            }
            if (channels == 2 && width != 1.0) {
                val m = (frame[0] + frame[1]) / 2; val s = (frame[0] - frame[1]) / 2 * width
                frame[0] = m + s; frame[1] = m - s
            }
            // soft limiter
            var peak = 0.0
            for (c in 0 until channels) peak = maxOf(peak, abs(frame[c]))
            val target = if (peak * limiterGain > 0.98) 0.98 / peak else 1.0
            limiterGain = if (target < limiterGain) target else limiterGain + (1.0 - limiterGain) * 0.0005
            for (c in 0 until channels) {
                val y = (frame[c] * limiterGain).coerceIn(-1.0, 1.0)
                if (isFloat) out.putFloat(y.toFloat()) else out.putShort((y * 32767).toInt().toShort())
            }
        }
        inputBuffer.position(inputBuffer.limit())
        out.flip()
    }

    // No onFlush: the player also flushes mid-song (speed, gapless edges), where clearing the filters and the limiter is
    // heard as a click. After a seek what is left of the old audio fades within milliseconds.
}
