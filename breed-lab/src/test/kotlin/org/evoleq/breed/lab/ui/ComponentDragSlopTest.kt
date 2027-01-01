package org.evoleq.breed.lab.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.PointerType
import kotlin.test.*

class ComponentDragSlopTest {
    @Test fun shortMouseMovementCrossesWithOriginalRemainder() {
        val threshold = componentDragSlop(PointerType.Mouse, 18f)
        assertEquals(Offset(4.875f, 0f), componentDragCrossing(Offset(5f, 0f), threshold))
    }

    @Test fun belowMouseThresholdAndTouchRemainPending() {
        assertNull(componentDragCrossing(Offset(.1f, 0f), componentDragSlop(PointerType.Mouse, 18f)))
        assertNull(componentDragCrossing(Offset(5f, 0f), componentDragSlop(PointerType.Touch, 18f)))
        assertEquals(18f, componentDragSlop(PointerType.Touch, 18f))
    }

    @Test fun accumulatedMouseMovementAndDensityUsePixels() {
        val total = Offset(.08f, 0f) + Offset(.08f, 0f)
        val over = assertNotNull(componentDragCrossing(total, componentDragSlop(PointerType.Mouse, 18f)))
        assertEquals(.035f, over.x, .00001f)
        assertEquals(.25f, componentDragSlop(PointerType.Mouse, 36f))
        assertEquals(Offset(0f, 2f), componentDragCrossing(Offset(0f, 20f), 18f))
    }

    @Test fun deniedAdmissionHasNoPanOrConsumptionEvenAfterCrossing() {
        var pan = Offset.Zero
        var consumed = 0
        val amount = componentDragCrossing(Offset(25f, 0f), componentDragSlop(PointerType.Mouse, 18f))
        assertNotNull(amount)
        componentViewportAction({ _ -> }) { pan += amount; consumed++ }()
        assertEquals(Offset.Zero, pan)
        assertEquals(0, consumed)
    }
}
