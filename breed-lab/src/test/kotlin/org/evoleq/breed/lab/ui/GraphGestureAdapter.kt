package org.evoleq.breed.lab.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.*

/** Pointer resource owner. Domain changes and persistence remain in the supplied interpreter. */
internal suspend fun PointerInputScope.detectGraphGestures(
    onStart: (Offset, Boolean) -> Boolean,
    onDrag: (Offset) -> Unit,
    onCommit: () -> Unit,
    onCancel: () -> Unit,
    onClick: (Offset, Boolean) -> Unit,
    onPress: (Offset, Boolean) -> Unit = { _, _ -> },
) = awaitEachGesture {
    var press=awaitPointerEvent()
    while(press.type!=PointerEventType.Press ||
        (!press.buttons.isPrimaryPressed && !press.buttons.isSecondaryPressed)) press=awaitPointerEvent()
    val down=press.changes.first()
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
            if(change.isConsumed) break
            val delta=change.position-down.position
            movedBeyondSlop=movedBeyondSlop || delta.getDistance()>viewConfiguration.touchSlop
            if(!startAttempted && movedBeyondSlop) {
                startAttempted=true
                dragging=onStart(down.position,secondary)
            }
            if(dragging) {
                change.consume()
                onDrag(delta)
            }
            val released=if(secondary) !event.buttons.isSecondaryPressed else !event.buttons.isPrimaryPressed
            if(released) {
                if(dragging) onCommit()
                else if(!movedBeyondSlop && (primary || secondary))
                    onClick(down.position,secondary)
                change.consume()
                completed=true
                break
            }
        } while(true)
    } finally {
        if(dragging && !completed) onCancel()
    }
}
