package org.evoleq.breed.lab.ui

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class ReplayGraphCameraTest {
    @Test fun narrowFitKeepsCardsAndLabelsReadableRatherThanShrinkingTheWholeProcess() {
        val camera = replayGraphCamera(GraphBounds(-16f, -16f, 1000f, 320f), 388f, 240f)
        assertTrue(camera.zoom >= .85f, "Readable framing must permit panning instead of tiny text: $camera")
        assertTrue(camera.zoom <= 1f)
    }

    @Test fun wideFitCentersTheProcessWithoutEnlargingText() {
        val camera = replayGraphCamera(GraphBounds(-16f, -16f, 668f, 320f), 968f, 400f)
        assertEquals(1f, camera.zoom)
        assertEquals(150f, camera.pan.x)
        assertEquals(40f, camera.pan.y)
    }

    @Test fun emptyOrUnmeasuredViewportStillProducesAFiniteBoundedCamera() {
        val camera = replayGraphCamera(GraphBounds(0f, 0f, 0f, 0f), 0f, 0f)
        assertTrue(camera.zoom.isFinite() && camera.zoom in .85f..1f)
        assertTrue(camera.pan.x.isFinite() && camera.pan.y.isFinite())
    }
}
