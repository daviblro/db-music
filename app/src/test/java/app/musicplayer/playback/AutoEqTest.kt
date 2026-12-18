package app.musicplayer.playback

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.PI
import kotlin.math.log10
import kotlin.math.sin
import kotlin.math.sqrt

class AutoEqTest {
    @After fun reset() { EffectsParams.correction = null; EffectsParams.bump() }

    @Test fun parsesIndexLines() {
        val idx = AutoEq.parseIndex(
            """
            # Index
            - [Sennheiser HD 650](./oratory1990/over-ear/Sennheiser%20HD%20650) by oratory1990
            - [1MORE Aero (ANC Off)](./HypetheSonics/GRAS%20RA0045%20in-ear/1MORE%20Aero%20(ANC%20Off)) by HypetheSonics on GRAS RA0045
            """.trimIndent()
        )
        assertEquals(2, idx.size)
        assertEquals(AutoEq.Headphone("Sennheiser HD 650", "oratory1990", "oratory1990/over-ear/Sennheiser%20HD%20650"), idx[0])
        assertEquals("HypetheSonics", idx[1].source)
        assertEquals("1MORE Aero (ANC Off)", idx[1].name)
    }

    @Test fun parsesAndStoresProfiles() {
        val p = AutoEq.parseProfile(
            """
            Preamp: -6.1 dB
            Filter 1: ON LSC Fc 105 Hz Gain 6.4 dB Q 0.70
            Filter 2: ON PK Fc 8800 Hz Gain 5.1 dB Q 1.42
            Filter 6: ON HSC Fc 10000 Hz Gain -2.1 dB Q 0.70
            """.trimIndent()
        )
        assertEquals(-6.1, p.preampDb, 1e-9)
        assertEquals(listOf('L', 'P', 'H'), p.filters.map { it.type })
        assertEquals(8800.0, p.filters[1].fc, 1e-9)
        assertEquals(p, AutoEq.Profile.decode(p.encode()))
    }

    /** Level change in dB of a sine at [freq] through the processor with [profile]. */
    private fun gainAt(profile: AutoEq.Profile, freq: Double): Double {
        EffectsParams.correction = profile
        EffectsParams.enabled = false; EffectsParams.bassBoost = 0; EffectsParams.surround = 0; EffectsParams.volumeBoost = 0; EffectsParams.bypass = false
        EffectsParams.bump()
        val rate = 48000
        val p = EffectsProcessor()
        p.configure(AudioProcessor.AudioFormat(rate, 1, C.ENCODING_PCM_FLOAT))
        p.flush(AudioProcessor.StreamMetadata.DEFAULT)
        val n = rate  // one second
        val amp = 0.1
        val input = ByteBuffer.allocateDirect(n * 4).order(ByteOrder.nativeOrder())
        repeat(n) { input.putFloat((amp * sin(2 * PI * freq * it / rate)).toFloat()) }
        input.flip()
        p.queueInput(input)
        val out = p.output
        val samples = FloatArray(out.remaining() / 4) { out.getFloat() }
        val tail = samples.copyOfRange(samples.size / 2, samples.size)  // skip the filter settling
        val rms = sqrt(tail.sumOf { it.toDouble() * it } / tail.size)
        return 20 * log10(rms / (amp / sqrt(2.0)))
    }

    @Test fun peakingFilterBoostsItsBand() {
        val profile = AutoEq.Profile(0.0, listOf(AutoEq.Filter('P', 1000.0, 6.0, 1.0)))
        assertEquals(6.0, gainAt(profile, 1000.0), 0.2)
        assertEquals(0.0, gainAt(profile, 50.0), 0.3)
    }

    @Test fun shelvesAndPreampApply() {
        val high = AutoEq.Profile(0.0, listOf(AutoEq.Filter('H', 4000.0, 6.0, 0.7)))
        assertEquals(6.0, gainAt(high, 16000.0), 0.5)
        assertEquals(0.0, gainAt(high, 100.0), 0.2)
        val low = AutoEq.Profile(-3.0, listOf(AutoEq.Filter('L', 200.0, -6.0, 0.7)))
        assertEquals(-9.0, gainAt(low, 30.0), 0.5)
        assertEquals(-3.0, gainAt(low, 5000.0), 0.2)
    }
}
