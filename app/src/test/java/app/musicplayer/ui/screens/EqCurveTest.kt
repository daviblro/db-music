package app.musicplayer.ui.screens

import app.musicplayer.playback.EffectsParams
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class EqCurveTest {
    private val ten = EffectsParams.FREQS_10
    private val curve = listOf(6, 5, 4, 3, 1, 0, -1, -2, -3, -4)

    @Test fun sameBandsKeepTheGains() {
        assertEquals(curve, resampleGains(curve, ten, ten))
    }

    @Test fun bandsOutsideTheCurveTakeItsEnds() {
        val out = resampleGains(curve, ten, EffectsParams.FREQS_16)
        assertEquals(6, out.first())   // 25 Hz is below 32 Hz
        assertEquals(-4, out.last())   // 18 kHz is above 16 kHz
        assertEquals(0, out[EffectsParams.FREQS_16.indexOfFirst { it == 1000f }])
    }

    @Test fun interpolatesOverLogFrequency() {
        // 200 Hz is halfway between 100 and 400 Hz on a log scale
        assertEquals(listOf(4), resampleGains(listOf(0, 8), floatArrayOf(100f, 400f), floatArrayOf(200f)))
    }

    @Test fun customCurveSurvivesMoreBandsAndBack() {
        val out = resampleGains(resampleGains(curve, ten, EffectsParams.FREQS_32), EffectsParams.FREQS_32, ten)
        curve.indices.forEach { assertTrue("band $it: ${out[it]}", kotlin.math.abs(out[it] - curve[it]) <= 1) }
    }

    @Test fun bandCountChangeKeepsACustomCurve() {
        val out = eqGainsFor(16, curve, "Custom")
        assertEquals(16, out.size)
        assertEquals(resampleGains(curve, ten, EffectsParams.FREQS_16), out)
    }

    @Test fun presetComesFromItsOwnCurve() {
        val rock = EQ_PRESETS.first { it.first == "Rock" }.second.toList()
        assertEquals(rock, eqGainsFor(10, List(32) { 0 }, "Rock"))
    }

    @Test fun nothingStoredIsFlat() {
        assertEquals(List(32) { 0 }, eqGainsFor(32, emptyList(), "Custom"))
    }
}
