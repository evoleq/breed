package org.evoleq.breed.lab.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.*

internal fun graphPressAccepted(consumed: Boolean) = !consumed
internal fun graphSampleAccepted(consumed: Boolean) = !consumed
internal fun graphCrossedSlop(previous: Boolean, down: Offset, current: Offset, slop: Float) =
    previous || (current-down).getDistance()>slop
internal fun graphReleaseAccepted(releaseEvent: Boolean, capturedButtonUp: Boolean, stillPressed: Boolean) =
    releaseEvent && capturedButtonUp && !stillPressed

/** Pointer resource owner. Domain changes and persistence remain in the supplied interpreter. */
internal suspend fun PointerInputScope.detectGraphGestures(
    onStart: (Offset, Boolean) -> Boolean,
    onDrag: (Offset) -> Unit,
    onCommit: () -> Unit,
    onCancel: () -> Unit,
    onClick: (Offset, Boolean) -> Unit,
    onPress: (Offset, Boolean) -> Unit = { _, _ -> },
    onFinish: () -> Unit = {},
) = awaitEachGesture {
    var press=awaitPointerEvent()
    while(press.type!=PointerEventType.Press ||
        (!press.buttons.isPrimaryPressed && !press.buttons.isSecondaryPressed)) press=awaitPointerEvent()
    val down=press.changes.first()
    if(!graphPressAccepted(down.isConsumed)) return@awaitEachGesture
    val secondary=press.buttons.isSecondaryPressed
    val primary=press.buttons.isPrimaryPressed && !secondary
    onPress(down.position,secondary)
    var movedBeyondSlop=false
    var startAttempted=false
    var dragging=false
    var completed=false
    try {
        do {
            val event=awaitPointerEvent()
            val change=event.changes.firstOrNull { it.id==down.id } ?: break
            if(!graphSampleAccepted(change.isConsumed)) break
            val delta=change.position-down.position
            movedBeyondSlop=graphCrossedSlop(movedBeyondSlop,down.position,change.position,viewConfiguration.touchSlop)
            if(!startAttempted && movedBeyondSlop) {
                startAttempted=true
                dragging=onStart(down.position,secondary)
            }
            if(dragging) {
                change.consume()
                onDrag(delta)
            }
            val released=if(secondary) !event.buttons.isSecondaryPressed else !event.buttons.isPrimaryPressed
            if(graphReleaseAccepted(event.type==PointerEventType.Release,released,change.pressed)) {
                if(dragging) onCommit()
                else if(!movedBeyondSlop && (primary || secondary))
                    onClick(down.position,secondary)
                change.consume()
                completed=true
                break
            }
            if(released || !change.pressed) break
        } while(true)
    } finally {
        if(dragging && !completed) onCancel()
        onFinish()
    }
}
