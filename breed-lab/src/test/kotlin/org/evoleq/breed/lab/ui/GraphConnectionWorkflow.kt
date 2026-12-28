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
import javax.swing.RootPaneContainer
import kotlin.math.roundToInt

internal enum class ConnectionShowcaseMode { UNATTENDED, GUIDED, MANUAL }
internal fun connectionShowcaseMode(value: String?): ConnectionShowcaseMode? = when(value) {
    null -> null
    "unattended" -> ConnectionShowcaseMode.UNATTENDED
    "guided" -> ConnectionShowcaseMode.GUIDED
    "manual" -> ConnectionShowcaseMode.MANUAL
    else -> throw IllegalArgumentException("BREED_CONNECTION_MODE must be unattended, guided or manual")
}

internal fun connectionInputEnabled(mode: ConnectionShowcaseMode?) = mode != null
internal fun connectionDriverEnabled(mode: ConnectionShowcaseMode?) = mode == ConnectionShowcaseMode.UNATTENDED || mode == ConnectionShowcaseMode.GUIDED

/** Compose measures physical pixels from the content origin; AWT dispatch uses logical units. */
internal fun connectionWindowPoint(pixel: Offset, contentOrigin: Offset, scaleX: Float, scaleY: Float): Offset {
    require(scaleX.isFinite() && scaleY.isFinite() && scaleX > 0f && scaleY > 0f)
    return Offset(pixel.x / scaleX, pixel.y / scaleY) + contentOrigin
}

/** Delivers only local AWT input to the measured host. Never invokes a domain callback. */
private class ConnectionPointer(private val window: Window, private val proof: GraphHostProof) {
    private var target: Component? = null
    private var last = Offset.Zero
    private fun windowPoint(point: Offset): java.awt.Point {
        val content = (window as RootPaneContainer).contentPane
        val origin = SwingUtilities.convertPoint(content, 0, 0, window)
        val scale = content.graphicsConfiguration.defaultTransform
        val converted = connectionWindowPoint(point, Offset(origin.x.toFloat(), origin.y.toFloat()),
            scale.scaleX.toFloat(), scale.scaleY.toFloat())
        return java.awt.Point(converted.x.roundToInt(), converted.y.roundToInt())
    }
    fun evidence(): String {
        val content = (window as RootPaneContainer).contentPane
        return "windowFocus=${window.isFocused} graphFocus=${proof.observation.graphHasFocus} " +
            "focusOwner=${window.focusOwner?.javaClass?.simpleName} contentOrigin=${SwingUtilities.convertPoint(content,0,0,window)} " +
            "deviceTransform=${content.graphicsConfiguration.defaultTransform} lastCompose=$last lastAWT=${windowPoint(last)}"
    }
    fun send(point: Offset, type: Int, button: Int = MouseEvent.BUTTON3) {
        check(SwingUtilities.isEventDispatchThread() && window.isDisplayable && window.isFocused) { evidence() }
        val p=windowPoint(point)
        if(type==MouseEvent.MOUSE_PRESSED) target=requireNotNull(SwingUtilities.getDeepestComponentAt(window as Container,p.x,p.y))
        val component=requireNotNull(target)
        val local=SwingUtilities.convertPoint(window,p,component)
        val pressed=type!=MouseEvent.MOUSE_RELEASED && type!=MouseEvent.MOUSE_CLICKED
        component.dispatchEvent(MouseEvent(component,type,System.currentTimeMillis(),
            if(pressed) if(button==MouseEvent.BUTTON3) InputEvent.BUTTON3_DOWN_MASK else InputEvent.BUTTON1_DOWN_MASK else 0,
            local.x,local.y, if(type==MouseEvent.MOUSE_DRAGGED) 0 else 1,false,
            if(type==MouseEvent.MOUSE_DRAGGED) MouseEvent.NOBUTTON else button))
        last=point
        proof.connectionCursor=point
        if(type==MouseEvent.MOUSE_RELEASED) target=null
    }
    fun click(bounds: Rect) {
        send(bounds.center,MouseEvent.MOUSE_PRESSED,MouseEvent.BUTTON1)
        send(bounds.center,MouseEvent.MOUSE_RELEASED,MouseEvent.BUTTON1)
    }
    fun escape() {
        check(window.isFocused) { evidence() }
        val focus=KeyboardFocusManager.getCurrentKeyboardFocusManager()
        val owner=requireNotNull(focus.focusOwner)
        check(SwingUtilities.isDescendingFrom(owner,window)) { "Escape focus outside host: ${evidence()}" }
        for(type in listOf(KeyEvent.KEY_PRESSED,KeyEvent.KEY_RELEASED))
            focus.redispatchEvent(owner,KeyEvent(owner,type,System.currentTimeMillis(),0,KeyEvent.VK_ESCAPE,KeyEvent.CHAR_UNDEFINED))
    }
    fun release() { if(target!=null && window.isFocused) send(last,MouseEvent.MOUSE_RELEASED) }
}

internal data class ConnectionResultScene(val source: String, val target: String, val caption: String,
    val cancel: Boolean = false)
internal val connectionResultScenes=listOf(
    ConnectionResultScene("node:review","group:SERVICES","Knoten → Gruppe: Reviewer → Services & MCPs"),
    ConnectionResultScene("node:review","node:owner","Knoten → Knoten: Reviewer → Mission Owner; beobachteter Vorschlag bleibt sichtbar"),
    ConnectionResultScene("group:SERVICES","node:owner","Gruppe → Knoten: Services & MCPs → Mission Owner"),
    ConnectionResultScene("group:ROLES","group:SERVICES","Gruppe → Gruppe: Rollen → Services & MCPs"),
    ConnectionResultScene("group:RESOURCES","group:SERVICES","Escape: Vorschau abbrechen; vier Entwürfe bleiben",true),
    ConnectionResultScene("node:review","group:SERVICES","Nach Reset: neuer Entwurf; danach echtes Reload der Testdatei")
)
internal fun connectionMeasuredPoint(id: String, bounds: Rect): Offset =
    if(id.startsWith("group:")) Offset(bounds.left+bounds.width*.8f,bounds.top+bounds.height*.045f)
    else bounds.center

/** Gate 2 uses the existing scoped input and shared assertions in both opt-in modes. */
internal fun startConnectionWorkflow(proof: GraphHostProof, window: Window, close: () -> Unit): () -> Unit {
    val pointer=ConnectionPointer(window,proof)
    val pause=if(proof.connectionMode==ConnectionShowcaseMode.GUIDED) 3500L else 500L
    var step="intro"
    var stableGeometry: List<Rect>? = null
    var stableSince=System.nanoTime()
    var entered=System.nanoTime()
    var round=0
    var stopped=false
    var source=Offset.Zero
    var destination=Offset.Zero
    var baseline: GraphLayout? = null
    var prior: List<ConnectionDraft> = emptyList()
    val scope=proof.connectionScope
    val scenes=proof.connectionFixture?.scenes ?: connectionResultScenes
    fun endpoint(id: String): ConnectionEndpoint = if(id.startsWith("node:"))
        ConnectionEndpoint.Node(scope,id.substringAfter(':')) else ConnectionEndpoint.Group(scope,id.substringAfter(':'))
    lateinit var timer: Timer
    fun elapsed()=(System.nanoTime()-entered)/1_000_000
    fun advance(next: String) {
        println("CONNECTION gate=2 step=$step scene=$round drafts=${proof.observation.connections.drafts.size} writes=${proof.observation.layoutWriteAttempts}")
        step=next;entered=System.nanoTime()
    }
    fun finish() { stopped=true;timer.stop();pointer.release();proof.connectionCursor=null }
    fun guidance(text: String) { proof.connectionGuidance=text }
    fun measuredPoint(id: String, observed: GraphHostObservation): Offset? {
        val rect=currentMeasuredTarget(observed,id) ?: return null
        val scene=proof.connectionScene ?: return null
        val expected=endpoint(id)
        val world=endpointBounds(expected,scene) ?: return null
        val scale=rect.width/world.width
        // Try only exposed header space for groups; never fall through a label or another element.
        val candidates=if(id.startsWith("group:")) listOf(connectionMeasuredPoint(id,rect),
            Offset(rect.left+rect.width*.65f,rect.top+rect.height*.045f),
            Offset(rect.left+rect.width*.9f,rect.top+rect.height*.045f)) else listOf(rect.center)
        return candidates.firstOrNull { p ->
            val point=LayoutPoint(world.x+(p.x-rect.left)/scale,world.y+(p.y-rect.top)/scale)
            connectionTarget(scope,graphHitsAt(scene,point,7f/scale).firstOrNull())==expected
        }
    }
    guidance("Kontur A bestätigt. Vier gerichtete ◇ Entwürfe, getrennt vom beobachteten Ablauf. Nur diese Sitzung; keine Schreibvorgänge.")
    timer=Timer(40) {
        try {
            proof.sampleCoordinates()
            val observed=proof.observation
            val scenario=scenes[round]
            check(observed.layoutWriteAttempts==0) { "Layout command attempted" }
            check(observed.graphClicks==0 && !observed.contextOpen && observed.detailNode==null) { "Unexpected menu/navigation" }
            check(observed.connectionReloadProblem==null) { "Real Reload failed: ${observed.connectionReloadProblem}" }
            if(baseline!=null) check(observed.acceptedLayout==baseline) { "Geometry/membership changed" }
            if(step !in listOf("intro","hover","result","announce-reset","announce-reload"))
                check(elapsed()<15_000) { "15s readiness deadline: $step" }
            when(step) {
                "intro" -> if(elapsed()>=pause) {
                    guidance(scenario.caption)
                    stableGeometry=null
                    advance("ready")
                }
                "ready" -> {
                    val a=currentMeasuredTarget(observed,scenario.source)
                    val b=currentMeasuredTarget(observed,scenario.target)
                    val viewport=observed.bounds["viewport"]
                    val geometry=if(a!=null && b!=null && viewport!=null) listOf(a,b,viewport) else null
                    if(geometry!=stableGeometry || !window.isFocused || !observed.graphHasFocus) {
                        stableGeometry=geometry;stableSince=System.nanoTime()
                    }
                    val from=measuredPoint(scenario.source,observed)
                    val to=measuredPoint(scenario.target,observed)
                    if(from!=null && to!=null && viewport!=null && window.isFocused && observed.graphHasFocus &&
                        (System.nanoTime()-stableSince)/1_000_000>=600) {
                        source=from;destination=to
                        check(viewport.contains(source) && viewport.contains(destination)) { "Measured drag clipped" }
                        if(baseline==null) baseline=observed.acceptedLayout
                        check(observed.acceptedLayout==baseline)
                        prior=observed.connections.drafts
                        pointer.send(source,MouseEvent.MOUSE_PRESSED)
                        advance("cross-slop")
                    }
                }
                "cross-slop" -> {
                    val t=(elapsed()/600f).coerceIn(0f,1f)
                    pointer.send(source+(destination-source)*t,MouseEvent.MOUSE_DRAGGED)
                    if(t==1f && observed.connections.gesture!=null) advance("hover")
                }
                "hover" -> {
                    val gesture=requireNotNull(observed.connections.gesture)
                    check(gesture.source==endpoint(scenario.source)) { "Wrong source: $gesture; ${pointer.evidence()}" }
                    val scene=requireNotNull(proof.connectionScene)
                    check(eligibleConnection(gesture.source,connectionTarget(scope,
                        graphHitsAt(scene,gesture.current,7f/(currentMeasuredTarget(observed,scenario.target)!!.width /
                            endpointBounds(endpoint(scenario.target),scene)!!.width)).firstOrNull()),
                        scene,scope,observed.connections.drafts,true)==endpoint(scenario.target)) { "Wrong hover endpoint: $gesture" }
                    if(elapsed()>=pause) {
                        if(scenario.cancel) pointer.escape()
                        pointer.send(destination,MouseEvent.MOUSE_RELEASED)
                        advance("assert")
                    }
                }
                "assert" -> if(observed.connections.gesture==null) {
                    if(!scenario.cancel) {
                        check(observed.connections.drafts.size==prior.size+1) { "Missing/extra directed draft" }
                        val draft=observed.connections.drafts.last()
                        check(draft.source==endpoint(scenario.source) && draft.target==endpoint(scenario.target)) { "Wrong endpoints: $draft" }
                        check(observed.connections.drafts.dropLast(1)==prior)
                        check(observed.connections.drafts.map { it.id }.distinct().size==observed.connections.drafts.size)
                    } else check(observed.connections.drafts==prior) { "Escape changed drafts" }
                    proof.verifyConnectionFixture()
                    guidance(if(scenario.cancel) "Escape bestätigt: vier Entwürfe unverändert." else "Erfolg: ${scenario.caption} · ◇ Entwurf")
                    advance("result")
                }
                "result" -> if(elapsed()>=pause) {
                    when(round) {
                        4 -> { guidance("Jetzt Reset: alle vier Sitzungsentwürfe löschen; beobachteter Ablauf bleibt.");advance("announce-reset") }
                        5 -> { guidance("Jetzt Reload: vorhandene isolierte Testdatei wirklich lesen; Entwurf löschen, Geometrie und Zuordnung prüfen.");advance("announce-reload") }
                        else -> { round++;advance("intro") }
                    }
                }
                "announce-reset", "announce-reload" -> if(elapsed()>=pause) {
                    check(elapsed()<pause+15_000) { "Control readiness deadline" }
                    val reload=step=="announce-reload"
                    val control=observed.bounds[if(reload) "connection:reload" else "connection:reset"]
                    if(control!=null) { pointer.click(control);advance(if(reload) "reload" else "reset") }
                }
                "reset" -> if(observed.connections==ConnectionSession()) { round++;advance("intro") }
                "reload" -> if(observed.connectionReloads==1 && observed.connections==ConnectionSession()) {
                    proof.verifyConnectionFixture()
                    proof.markPassed()
                    guidance("Gate 2: Ist ◇ Entwurf mit Pfeil klar vom beobachteten Ablauf unterscheidbar – auch beim gleichen gerichteten Knotenpaar?")
                    println("CONNECTION PASS fixture=${proof.connectionScope} gate=2 four-kinds observed-parallel Escape Reset real-Reload identities geometry membership writes=0 menus=0; owner comparison required")
                    finish()
                    if(proof.connectionMode==ConnectionShowcaseMode.UNATTENDED) close()
                }
            }
        } catch(failure: Exception) {
            println("CONNECTION FAIL gate=2 step=$step scene=$round reason=${failure.message}; actual=${proof.observation.connections} source=$source destination=$destination; ${pointer.evidence()}; no fallback")
            finish();close()
        }
    }
    timer.start()
    return {
        timer.stop()
        if(!stopped) { pointer.release();println("CONNECTION FAIL step=$step reason=disposed-before-pass") }
    }
}
