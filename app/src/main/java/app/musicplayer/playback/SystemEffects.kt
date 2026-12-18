package app.musicplayer.playback

import android.media.audiofx.BassBoost
import android.media.audiofx.Equalizer
import android.media.audiofx.LoudnessEnhancer
import android.media.audiofx.Virtualizer
import kotlin.math.abs
import kotlin.math.ln

/**
 * "System" engine: drives the platform audio effects attached to the player's audio session.
 * The device equalizer has fewer bands than the in-app one, so each device band takes the gain
 * of the nearest in-app band (on a log-frequency scale).
 */
class SystemEffects {
    private var session = 0
    private var eq: Equalizer? = null
    private var bass: BassBoost? = null
    private var virt: Virtualizer? = null
    private var loud: LoudnessEnhancer? = null

    fun apply(sessionId: Int, on: Boolean) {
        if (!on || sessionId == 0) { release(); return }
        if (sessionId != session) {
            release(); session = sessionId
            eq = runCatching { Equalizer(0, sessionId) }.getOrNull()
            bass = runCatching { BassBoost(0, sessionId) }.getOrNull()
            virt = runCatching { Virtualizer(0, sessionId) }.getOrNull()
            loud = runCatching { LoudnessEnhancer(sessionId) }.getOrNull()
        }
        eq?.let { e ->
            runCatching {
                val range = e.bandLevelRange
                for (b in 0 until e.numberOfBands) {
                    val hz = e.getCenterFreq(b.toShort()) / 1000f
                    val idx = EffectsParams.freqs.indices.minByOrNull { abs(ln(EffectsParams.freqs[it] / hz)) } ?: 0
                    val mb = (EffectsParams.gains.getOrElse(idx) { 0f } * 100).toInt().coerceIn(range[0].toInt(), range[1].toInt())
                    e.setBandLevel(b.toShort(), mb.toShort())
                }
                e.enabled = EffectsParams.enabled
            }
        }
        bass?.let { runCatching { it.setStrength(EffectsParams.bassBoost.toShort()); it.enabled = EffectsParams.bassBoost > 0 } }
        virt?.let { runCatching { it.setStrength(EffectsParams.surround.toShort()); it.enabled = EffectsParams.surround > 0 } }
        loud?.let { runCatching { it.setTargetGain(EffectsParams.volumeBoost * 6 / 5); it.enabled = EffectsParams.volumeBoost > 0 } }
    }

    fun release() {
        listOf(eq, bass, virt, loud).forEach { runCatching { it?.release() } }
        eq = null; bass = null; virt = null; loud = null; session = 0
    }
}
