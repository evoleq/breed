package org.evoleq.breed.lab.ui

import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.positionChange

/** Pixel threshold: viewConfiguration already incorporates density. */
internal fun componentDragSlop(type: PointerType, touchSlop: Float): Float =
    if (type == PointerType.Mouse) touchSlop * (.125f / 18f) else touchSlop

/** Null means keep accumulating; otherwise return displacement beyond radial slop. */
internal fun componentDragCrossing(total: Offset, threshold: Float): Offset? {
    val distance = total.getDistance()
    return if (distance < threshold || distance == 0f) null
    else total - total / distance * threshold
}

/** Only Mouse needs a local adapter; Touch retains the supported framework detector. */
internal suspend fun AwaitPointerEventScope.awaitComponentSlop(
    down: PointerInputChange,
    onCrossing: (PointerInputChange, Offset) -> Unit,
): PointerInputChange? {
    if (down.type != PointerType.Mouse) return awaitTouchSlopOrCancellation(down.id, onCrossing)
    var pointer = down.id
    var total = Offset.Zero
    val threshold = componentDragSlop(down.type, viewConfiguration.touchSlop)
    while (true) {
        val event = awaitPointerEvent(PointerEventPass.Main)
        val change = event.changes.firstOrNull { it.id == pointer } ?: return null
        if (change.isConsumed) return null
        if (!change.pressed) {
            val replacement = event.changes.firstOrNull { it.pressed } ?: return null
            pointer = replacement.id
            continue
        }
        total += change.positionChange()
        val over = componentDragCrossing(total, threshold)
        if (over != null) {
            onCrossing(change, over)
            if (change.isConsumed) return change
            total = Offset.Zero
        } else {
            // Below slop, observe competing consumers after Main, as the Touch path does.
            awaitPointerEvent(PointerEventPass.Final)
            if (change.isConsumed) return null
        }
    }
}
