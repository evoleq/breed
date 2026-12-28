package org.evoleq.breed.lab.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import java.awt.Component
import java.awt.Container
import java.awt.KeyboardFocusManager
import java.awt.Window
import java.awt.event.InputEvent
import java.awt.event.KeyEvent
import java.awt.event.MouseEvent
import javax.swing.SwingUtilities
import javax.swing.Timer
import kotlin.math.roundToInt

internal enum class ConnectionShowcaseMode { UNATTENDED, GUIDED }
internal fun connectionShowcaseMode(value: String?): ConnectionShowcaseMode? = when(value) {
    null -> null
    "unattended" -> ConnectionShowcaseMode.UNATTENDED
    "guided" -> ConnectionShowcaseMode.GUIDED
    else -> throw IllegalArgumentException("BREED_CONNECTION_MODE must be unattended or guided")
}

/** Delivers only local AWT input to the measured host. Never invokes a domain callback. */
private class ConnectionPointer(private val window: Window, private val proof: GraphHostProof) {
    private var target: Component? = null
    private var last = Offset.Zero
    fun send(point: Offset, type: Int) {
        check(SwingUtilities.isEventDispatchThread() && window.isDisplayable && window.isFocused)
        val p=java.awt.Point(point.x.roundToInt(),point.y.roundToInt())
        if(type==MouseEvent.MOUSE_PRESSED) target=requireNotNull(SwingUtilities.getDeepestComponentAt(window as Container,p.x,p.y))
        val component=requireNotNull(target)
        val local=SwingUtilities.convertPoint(window,p,component)
        val pressed=type!=MouseEvent.MOUSE_RELEASED
        component.dispatchEvent(MouseEvent(component,type,System.currentTimeMillis(),
            if(pressed) InputEvent.BUTTON3_DOWN_MASK else 0,local.x,local.y,
            if(type==MouseEvent.MOUSE_DRAGGED) 0 else 1,false,
            if(type==MouseEvent.MOUSE_DRAGGED) MouseEvent.NOBUTTON else MouseEvent.BUTTON3))
        last=point
        proof.connectionCursor=point
        if(type==MouseEvent.MOUSE_RELEASED) target=null
    }
    fun escape() {
        check(window.isFocused)
        val focus=KeyboardFocusManager.getCurrentKeyboardFocusManager()
        val owner=requireNotNull(focus.focusOwner)
        for(type in listOf(KeyEvent.KEY_PRESSED,KeyEvent.KEY_RELEASED))
            focus.redispatchEvent(owner,KeyEvent(owner,type,System.currentTimeMillis(),0,KeyEvent.VK_ESCAPE,KeyEvent.CHAR_UNDEFINED))
    }
    fun release() { if(target!=null && window.isFocused) send(last,MouseEvent.MOUSE_RELEASED) }
}

/** Gate 1 only: the same delivered trajectory and assertions for outline/marker, success/cancel.
 * Condition deadlines exclude the explicit viewing pauses. No workflow writes layout.
 */
internal fun startConnectionWorkflow(proof: GraphHostProof, window: Window, close: () -> Unit): () -> Unit {
    val pointer=ConnectionPointer(window,proof)
    val pause=if(proof.connectionMode==ConnectionShowcaseMode.GUIDED) 1800L else 350L
    var step="ready"
    var entered=System.nanoTime()
    var round=0
    var stopped=false
    var source=Offset.Zero
    var destination=Offset.Zero
    var baseline: GraphLayout? = null
    var prior: List<ConnectionDraft> = emptyList()
    lateinit var timer: Timer
    fun elapsed()=(System.nanoTime()-entered)/1_000_000
    fun advance(next: String) {
        println("CONNECTION step=$step cue=${proof.connectionCue} outcome=${if(round%2==0) "success" else "cancel"} drafts=${proof.observation.connections.drafts.size} writes=${proof.observation.layoutWriteAttempts}")
        step=next;entered=System.nanoTime()
    }
    fun finish() {
        stopped=true;timer.stop();pointer.release();proof.connectionCursor=null
    }
    timer=Timer(40) {
        try {
            proof.sampleCoordinates()
            val observed=proof.observation
            check(observed.layoutWriteAttempts==0) { "Layout command attempted" }
            check(observed.graphClicks==0 && !observed.contextOpen && observed.detailNode==null) { "Unexpected menu/navigation" }
            if(step !in listOf("hover","result")) check(elapsed()<15_000) { "15s readiness deadline: $step" }
            when(step) {
                "ready" -> {
                    val a=currentMeasuredTarget(observed,"node:review")
                    val b=currentMeasuredTarget(observed,"group:SERVICES")
                    val viewport=observed.bounds["viewport"]
                    if(a!=null && b!=null && viewport!=null && window.isFocused && observed.graphHasFocus) {
                        source=a.center
                        destination=Offset(b.left+24f*observed.density*(b.width/(600f*observed.density)),
                            b.top+18f*(b.height/400f))
                        check(viewport.contains(source) && viewport.contains(destination)) { "Measured drag clipped" }
                        if(baseline==null) baseline=observed.acceptedLayout
                        check(observed.acceptedLayout==baseline)
                        prior=observed.connections.drafts
                        pointer.send(source,MouseEvent.MOUSE_PRESSED)
                        advance("cross-slop")
                    }
                }
                "cross-slop" -> {
                    // Full interpolation is the real delivered cursor path, at the same cadence in both cues.
                    val t=(elapsed()/600f).coerceIn(0f,1f)
                    pointer.send(source+(destination-source)*t,MouseEvent.MOUSE_DRAGGED)
                    if(t==1f && observed.connections.gesture!=null) advance("hover")
                }
                "hover" -> {
                    val gesture=requireNotNull(observed.connections.gesture)
                    check(gesture.source==ConnectionEndpoint.Node("ui004-synthetic-process-v1","review"))
                    if(elapsed()>=pause) {
                        if(round%2==1) pointer.escape()
                        pointer.send(destination,MouseEvent.MOUSE_RELEASED)
                        advance("assert")
                    }
                }
                "assert" -> if(observed.connections.gesture==null) {
                    if(round%2==0) {
                        check(observed.connections.drafts.size==prior.size+1)
                        val draft=observed.connections.drafts.last()
                        check(draft.source==ConnectionEndpoint.Node("ui004-synthetic-process-v1","review"))
                        check(draft.target==ConnectionEndpoint.Group("ui004-synthetic-process-v1","SERVICES"))
                    } else check(observed.connections.drafts==prior) { "Cancelled drag changed drafts" }
                    check(observed.acceptedLayout==baseline) { "Connection changed position/membership" }
                    proof.verifyConnectionFixture()
                    advance("result")
                }
                "result" -> if(elapsed()>=pause) {
                    val reset=observed.bounds["connection:reset"]
                    if(reset!=null) { pointerClick(window,reset,MouseEvent.BUTTON1);advance("reset") }
                }
                "reset" -> if(observed.connections==ConnectionSession()) {
                    round++
                    if(round==4) {
                        proof.verifyConnectionFixture()
                        proof.markPassed()
                        println("CONNECTION PASS gate=1 cases=outline-success,outline-cancel,marker-success,marker-cancel writes=0; owner comparison required")
                        finish()
                        if(proof.connectionMode==ConnectionShowcaseMode.UNATTENDED) close()
                    } else {
                        proof.connectionCue=if(round<2) ConnectionCue.OUTLINE else ConnectionCue.MARKER
                        advance("ready")
                    }
                }
            }
        } catch(failure: Exception) {
            println("CONNECTION FAIL step=$step cue=${proof.connectionCue} reason=${failure.message}; no fallback")
            finish();close()
        }
    }
    timer.start()
    return {
        timer.stop()
        if(!stopped) {
            pointer.release()
            println("CONNECTION FAIL step=$step reason=disposed-before-pass")
        }
    }
}
