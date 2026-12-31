package org.evoleq.breed.lab.ui

import kotlin.test.Test
import kotlin.test.assertEquals

class ReplayManualZoomTest {
    @Test fun manualZoomCanReachHalfScale() {
        assertEquals(.5f, replayManualZoom(.5f))
    }

    @Test fun manualZoomStopsAtThePriorLowerBound() {
        assertEquals(.2f, replayManualZoom(.2f))
        assertEquals(.2f, replayManualZoom(.1f))
        assertEquals(.2f, replayManualZoom(-1f))
    }

    @Test fun manualZoomStopsAtThePriorUpperBound() {
        assertEquals(3f, replayManualZoom(3f))
        assertEquals(3f, replayManualZoom(4f))
    }

    @Test fun readableFitResetsAManuallyReducedScale() {
        val manual = ReplayGraphCamera(replayManualZoom(.5f), androidx.compose.ui.geometry.Offset(17f, 23f))
        val fit = replayGraphCamera(GraphBounds(-16f, -16f, 1000f, 320f), 388f, 240f)
        assertEquals(.5f, manual.zoom)
        assertEquals(1f, fit.zoom)
        assertEquals(androidx.compose.ui.geometry.Offset.Zero, fit.pan)
    }
}
