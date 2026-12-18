package app.musicplayer.ui.settings

import org.junit.Assert.assertEquals
import org.junit.Test

class DurationScaleTest {
    @Test fun stopsMapToPositions() {
        assertEquals(0f, DurationScale.toPos(0, false), 1e-4f)
        assertEquals(1f, DurationScale.toPos(60, false), 1e-4f)
        assertEquals(2f, DurationScale.toPos(300, false), 1e-4f)
        assertEquals(3f, DurationScale.toPos(3600, false), 1e-4f)
        assertEquals(DurationScale.END, DurationScale.toPos(0, true), 1e-4f)
    }

    @Test fun roundTripsAndSnaps() {
        assertEquals(180, DurationScale.toSec(DurationScale.toPos(180, false), false))
        assertEquals(0, DurationScale.toSec(DurationScale.END, true))
        assertEquals(45, DurationScale.toSec(0.74f, false))
        assertEquals(600, DurationScale.toSec(DurationScale.toPos(610, false), false))
    }

    @Test fun labels() {
        assertEquals("off", DurationScale.label(0, 0))
        assertEquals("≥3m", DurationScale.label(180, 0))
        assertEquals("≤5m", DurationScale.label(0, 300))
        assertEquals("1m–1h", DurationScale.label(60, 3600))
        assertEquals("2m30s", DurationScale.format(150))
    }
}
