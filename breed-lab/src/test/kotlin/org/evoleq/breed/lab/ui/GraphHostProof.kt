package org.evoleq.breed.lab.ui

import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.LayoutCoordinates
import java.awt.Component
import java.awt.Container
import java.awt.Window
import java.awt.event.InputEvent
import java.awt.event.MouseEvent
import java.nio.file.Files
import java.nio.file.LinkOption.NOFOLLOW_LINKS
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE_NEW
import javax.swing.SwingUtilities
import javax.swing.Timer
import kotlin.math.roundToInt

/** Fail before mounting (and therefore before previewLayoutPath's user-state fallback). */
internal fun graphHostProofPath(directory: String?, layout: String?): Path {
    require(!directory.isNullOrBlank() && !layout.isNullOrBlank()) {
        "Proof requires BREED_GRAPH_HOST_PROOF_DIR and BREED_GRAPH_LAYOUT_PATH"
    }
    val temporary = Path.of(System.getProperty("java.io.tmpdir")).toRealPath()
    val root = Path.of(directory).toAbsolutePath().normalize()
    require(Files.isDirectory(root, NOFOLLOW_LINKS) && root.toRealPath() == root)
    require(root.parent == temporary && root.fileName.toString().startsWith("breed-ui004-host-"))
    val path = Path.of(layout).toAbsolutePath().normalize()
    require(path == root.resolve("layout.json")) { "Proof layout must be isolated-directory/layout.json" }
    Files.list(root).use { require(!it.findAny().isPresent) { "Proof directory must be empty" } }
    return path
}

/** Width override belongs only to the isolated proof; ordinary previews remain 1320dp. */
internal fun graphHostWidthDp(value: String?): Int = when (value) {
    null -> 1320
    "500" -> 500
    else -> error("BREED_GRAPH_HOST_WIDTH_DP supports only explicit 500; unset for 1320")
}

/** Operator-only entry, also reachable through MissionPreviewKt --graph-host-proof. */
internal fun runGraphHostProof() {
    val path = graphHostProofPath(System.getenv("BREED_GRAPH_HOST_PROOF_DIR"), System.getenv("BREED_GRAPH_LAYOUT_PATH"))
    val connectionMode=connectionShowcaseMode(System.getenv("BREED_CONNECTION_MODE"))
    val connectionFixture = when (System.getenv("BREED_CONNECTION_FIXTURE")) {
        null, "mission" -> null
        "irrigation" -> irrigationConnectionFixture()
        else -> error("BREED_CONNECTION_FIXTURE must be mission or irrigation")
    }
    require(connectionFixture == null || connectionMode != null) { "Irrigation requires an explicit connection mode" }
    require(connectionMode!=null || System.getenv("BREED_GRAPH_THEME") != "dark") { "Assignment checkpoint requires light theme" }
    val route = System.getenv("BREED_ASSIGNMENT_ROUTE")?.let { AssignmentRoute.valueOf(it) }
    require(connectionMode==null || route==null) { "Connection comparison cannot run an assignment route" }
    val case = assignmentCase(System.getenv("BREED_ASSIGNMENT_CASE"))
    require(case == AssignmentCase.FREE || route != null) { "Transfer case requires route A or B" }
    require(case !in listOf(AssignmentCase.CREATE,AssignmentCase.CREATE_CANCEL) || route==AssignmentRoute.A) { "Creation case requires route A" }
    val manual = System.getenv("BREED_ASSIGNMENT_MANUAL") == "1"
    require(!manual || route != null) { "Manual assignment requires route A or B" }
    val pacing = System.getenv("BREED_ASSIGNMENT_PACING_MS")?.toLong()?.also { require(it in 0..30_000) } ?: 0L
    val widthDp = graphHostWidthDp(System.getenv("BREED_GRAPH_HOST_WIDTH_DP"))
    val positions = syntheticGeometry.keys.sorted().mapIndexed { index, id ->
        id to LayoutPoint(40f + index % 4 * 240f, 40f + index / 4 * 130f)
    }.toMap()
    val fixture = encodeGraphLayout(connectionFixture?.layout ?: if (route != null || connectionMode!=null) assignmentFixture(case) else GraphLayout("ui004-synthetic-process-v1", positions,
        positions.keys.associateWith { LayoutMembership.Free }))
    Files.writeString(path, fixture, CREATE_NEW)
    val proof = GraphHostProof(path, fixture, route?.let { AssignmentScenario(it,case=case) }, manual, pacing, widthDp = widthDp, connectionMode=connectionMode, connectionFixture=connectionFixture)
    try {
        graphDesignPreview(mutableStateOf(connectionFixture?.revision ?: PreviewRevision(syntheticRows(), syntheticGeometry)), proof)
        if (connectionMode == ConnectionShowcaseMode.MANUAL) {
            proof.verifyConnectionFixture()
            println("CONNECTION MANUAL closed fixture=${proof.connectionScope} connectionWrites=0; operator must verify gestures; no automatic PASS")
        }
        if (!manual && connectionMode != ConnectionShowcaseMode.MANUAL) {
            check(proof.passed) { "Graph host proof failed or was closed before PASS" }
            if (route != null && case in listOf(AssignmentCase.FREE, AssignmentCase.MOVE, AssignmentCase.CREATE)) {
                val reopened = GraphHostProof(path, fixture, AssignmentScenario(route,case=case), pacingMs = pacing, reload = true, widthDp = widthDp)
                graphDesignPreview(mutableStateOf(PreviewRevision(syntheticRows(), syntheticGeometry)), reopened)
                check(reopened.passed) { "Assignment reload verification failed" }
            }
        }
    } finally {
        // Never remove modified material or recursively delete caller-owned directories.
        if (Files.isRegularFile(path, NOFOLLOW_LINKS) && Files.readString(path) == fixture) Files.delete(path)
        else println("HOST_PROOF cleanup=preserved path=$path (fixture changed or absent)")
        println("HOST_PROOF cleanup: remove empty directory only: ${path.parent}")
    }
}

internal data class AssignmentTrace(val requestId: String? = null, val intents: Int = 0,
    val writes: Int = 0, val receiptId: String? = null, val saved: Boolean = false)

internal data class GraphHostObservation(
    val ready: Boolean = false,
    val contextNode: String? = null,
    val detailNode: String? = null,
    val graphHasFocus: Boolean = false,
    val bounds: Map<String, Rect> = emptyMap(),
    val expectedOwnerBounds: Rect? = null,
    val contextGroup: String? = null,
    val expectedTargets: Map<String, Rect> = emptyMap(),
    val acceptedLayout: GraphLayout? = null,
    val groupCounts: Map<String, Int> = emptyMap(),
    val assignmentTrace: AssignmentTrace = AssignmentTrace(),
    val density: Float = 1f,
    val confirmation: GraphPositionAction.Assign? = null,
    val assignmentProblem: AssignmentProblem? = null,
    val confirmationText: String? = null,
    val creationName: String? = null,
    val creationIntent: String? = null,
    val feedbackText: String = "",
    val connections: ConnectionSession = ConnectionSession(),
    val connectionReloads: Int = 0,
    val connectionReloadProblem: String? = null,
    val layoutWriteAttempts: Int = 0,
    val graphClicks: Int = 0,
    val contextOpen: Boolean = false,
    val titleToken: TitleToken? = null,
    val nodeTitles: Map<String, String> = emptyMap(),
    val titleBuffer: String? = null,
    val titleError: String? = null,
    val groupTitles: Map<String, String> = emptyMap(),
    val pendingGroupTitle: PendingGroupTitle? = null,
)

/** A click requires live window measurements agreeing with the committed world-to-viewport transform. */
internal fun currentMeasuredOwnerBounds(observation: GraphHostObservation): Rect? {
    if (!observation.ready) return null
    val viewport = observation.bounds["viewport"] ?: return null
    val measured = observation.bounds["node:owner"] ?: return null
    val expected = observation.expectedOwnerBounds?.translate(viewport.topLeft) ?: return null
    val differences = listOf(measured.left - expected.left, measured.top - expected.top,
        measured.right - expected.right, measured.bottom - expected.bottom)
    return measured.takeIf { differences.all { it.isFinite() && kotlin.math.abs(it) <= 1f } }
}

/** Read-only rendering observations; this object cannot dispatch graph actions or write layout. */
internal class GraphHostProof(val layoutPath: Path, private val fixtureBytes: String,
    val scenario: AssignmentScenario? = null, val manual: Boolean = false,
    val pacingMs: Long = 0, val reload: Boolean = false, val widthDp: Int = 1320,
    val connectionMode: ConnectionShowcaseMode? = null,
    val connectionFixture: ConnectionGalleryFixture? = null) {
    val connectionScope get() = connectionFixture?.scope ?: "ui004-synthetic-process-v1"
    var connectionScene: GraphHitScene? = null
    var connectionGuidance by mutableStateOf("")
    var connectionCue by mutableStateOf(ConnectionCue.OUTLINE)
    var connectionCursor by mutableStateOf<androidx.compose.ui.geometry.Offset?>(null)
    private val measuredBounds = mutableStateMapOf<String, Rect>()
    private val coordinates = mutableMapOf<String, LayoutCoordinates>()
    var graphHasFocus by mutableStateOf(false)
    var observation = GraphHostObservation()
        private set
    private val bounds get() = observation.bounds
    private val contextNode get() = observation.contextNode
    private val detailNode get() = observation.detailNode
    var passed = false
        private set
    private var connectionWriteBaseline: Int? = null
    private var currentWriteAttempts = 0

    /** Synchronous gesture boundary: includes release/cancel and close before another frame. */
    fun recordConnectionState(session: ConnectionSession, writeAttempts: Int) {
        currentWriteAttempts = writeAttempts
        verifyConnectionWrites()
        connectionWriteBaseline = if (session.gesture == null) null else connectionWriteBaseline ?: writeAttempts
    }

    private fun verifyConnectionWrites() {
        connectionWriteBaseline?.let { baseline ->
            check(currentWriteAttempts == baseline) { "Connection attempted a layout write" }
        }
    }

    @Composable
    fun observe(ready: Boolean, contextNode: String?, detailNode: String?, expectedOwnerBounds: Rect? = null,
        contextGroup: String? = null, expectedTargets: Map<String, Rect> = emptyMap(),
        acceptedLayout: GraphLayout? = null, groupCounts: Map<String, Int> = emptyMap(), assignmentTrace: AssignmentTrace = AssignmentTrace(), density: Float = 1f,
        confirmation: GraphPositionAction.Assign? = null, assignmentProblem: AssignmentProblem? = null, confirmationText: String? = null, creationName: String? = null, creationIntent: String? = null, feedbackText: String = "",
        connections: ConnectionSession = ConnectionSession(), connectionReloads: Int = 0,
        connectionReloadProblem: String? = null, layoutWriteAttempts: Int = 0,
        graphClicks: Int = 0, contextOpen: Boolean = false,
        titleToken: TitleToken? = null, nodeTitles: Map<String,String> = emptyMap(),
        titleBuffer: String? = null, titleError: String? = null,
        groupTitles: Map<String,String> = emptyMap(), pendingGroupTitle: PendingGroupTitle? = null) {
        // Read snapshot state during composition; SideEffect only publishes the committed value.
        val captured = GraphHostObservation(ready, contextNode, detailNode, graphHasFocus,
            measuredBounds.toMap(), expectedOwnerBounds, contextGroup, expectedTargets, acceptedLayout, groupCounts, assignmentTrace, density, confirmation, assignmentProblem, confirmationText, creationName, creationIntent, feedbackText, connections, connectionReloads, connectionReloadProblem, layoutWriteAttempts, graphClicks, contextOpen, titleToken, nodeTitles, titleBuffer, titleError, groupTitles, pendingGroupTitle)
        SideEffect {
            val previous = observation
            observation = captured
            if (connectionMode == ConnectionShowcaseMode.MANUAL &&
                (previous.connections.gesture?.id != captured.connections.gesture?.id ||
                    previous.connections.drafts != captured.connections.drafts)) {
                verifyConnectionFixture()
                val outcome = when {
                    captured.connections.drafts.size > previous.connections.drafts.size -> "accepted"
                    previous.connections.gesture != null && captured.connections.gesture == null &&
                        previous.connections.drafts == captured.connections.drafts -> "cancelled-or-rejected"
                    else -> "state"
                }
                println("CONNECTION MANUAL outcome=$outcome scope=$connectionScope state=${captured.connections} connectionWrites=0")
            }
        }
    }

    fun measured(id: String): Modifier = Modifier.composed {
        DisposableEffect(id) {
            onDispose { coordinates.remove(id); measuredBounds.remove(id) }
        }
        Modifier.onGloballyPositioned {
            coordinates[id] = it
            measuredBounds[id] = it.boundsInWindow()
        }
    }

    fun markPassed() { passed = true }
    fun verifyConnectionFixture() {
        verifyConnectionWrites()
        // Manual gallery permits ordinary layout saves. A released store lock file persists.
        if (connectionMode == ConnectionShowcaseMode.MANUAL) return
        check(Files.readString(layoutPath)==fixtureBytes) { "Connection changed disposable fixture" }
        check(Files.notExists(layoutPath.resolveSibling("layout.json.lock"))) { "Unexpected layout lock" }
    }

    fun sampleCoordinates() {
        observation = observation.copy(bounds = coordinates.filterValues { it.isAttached }
            .mapValues { (_, coordinate) -> coordinate.boundsInWindow() })
    }

    /** One bounded trajectory: ready → real secondary click → actual popup → real Details click → render. */
    fun start(window: Window, close: () -> Unit): () -> Unit {
        check(SwingUtilities.isEventDispatchThread())
        if(connectionMode == ConnectionShowcaseMode.MANUAL) {
            connectionGuidance = if(connectionFixture == null)
                "Manuell: rechte Taste ziehen; Escape bricht ab. Reset/Reload löschen Entwürfe. Keine automatische Eingabe."
            else "Bewässerung: rechte Taste Wassertank → Pflanzenbank ziehen. Dann Pflanzenbank → Wasservorrat ziehen und Escape. Reset/Reload löschen Entwürfe."
            println("CONNECTION MANUAL fixture=$connectionScope driver=none; use real host input; inspect drafts, identities and writes; close does not imply PASS")
            return {}
        }
        if(connectionDriverEnabled(connectionMode)) return startConnectionWorkflow(this,window,close)
        if (manual) {
            println("ASSIGNMENT MANUAL route=${scenario?.route} fixture=$layoutPath; no automatic input or verification")
            return {}
        }
        if (scenario != null) return startAssignmentWorkflow(this, window, close)
        val deadline = System.nanoTime() + 15_000_000_000L
        var step = "await-ready"
        var stopped = false
        lateinit var timer: Timer
        fun report(result: String) = println("HOST_PROOF $result step=$step expected=owner context=$contextNode " +
            "detail=$detailNode graphFocus=${observation.graphHasFocus} windowFocus=${window.isFocused} bounds=$bounds fixture=$layoutPath")
        timer = Timer(25) {
            try {
                check(System.nanoTime() < deadline) { "15s condition deadline exceeded" }
                // Layer transforms can change without another placement callback. Read attached
                // coordinates now, then validate against the current committed transform.
                observation = observation.copy(bounds = coordinates.filterValues { it.isAttached }
                    .mapValues { (_, coordinate) -> coordinate.boundsInWindow() })
                when (step) {
                    "await-ready" -> currentMeasuredOwnerBounds(observation)?.let { ownerBounds ->
                        if (visible(ownerBounds) && window.isFocused) {
                            report("READY")
                            pointerClick(window, ownerBounds, MouseEvent.BUTTON3)
                            step = "await-popup"
                        }
                    }
                    "await-popup" -> if (contextNode == "owner" && visible(bounds["action:details"])) {
                        report("POPUP")
                        pointerClick(window, bounds.getValue("action:details"), MouseEvent.BUTTON1)
                        step = "await-details"
                    }
                    "await-details" -> if (contextNode == null && detailNode == "owner" &&
                        visible(bounds["detail:owner"]) && observation.graphHasFocus && window.isFocused) {
                        check(Files.readString(layoutPath) == fixtureBytes) { "Unexpected layout mutation" }
                        check(Files.notExists(layoutPath.resolveSibling("layout.json.lock"))) { "Unexpected layout write attempted" }
                        passed = true
                        report("PASS")
                        stopped = true
                        timer.stop()
                        close()
                    }
                }
            } catch (failure: Exception) {
                report("FAIL reason=${failure.message}")
                stopped = true
                timer.stop()
                close()
            }
        }
        timer.start()
        return {
            timer.stop()
            if (!stopped) report("FAIL reason=host-disposed-before-pass")
        }
    }

    private fun visible(rect: Rect?) = rect != null && rect.width > 1f && rect.height > 1f &&
        listOf(rect.left, rect.top, rect.right, rect.bottom).all { it.isFinite() }
}

/** Local dispatch only: no Robot, OS pointer, global listener, or application handler invocation. */
internal fun pointerClick(window: Window, bounds: Rect, button: Int) {
    check(SwingUtilities.isEventDispatchThread() && window.isDisplayable && window.isFocused)
    val point = java.awt.Point(bounds.center.x.roundToInt(), bounds.center.y.roundToInt())
    val target: Component = requireNotNull(SwingUtilities.getDeepestComponentAt(window as Container, point.x, point.y))
    val local = SwingUtilities.convertPoint(window, point, target)
    val mask = if (button == MouseEvent.BUTTON3) InputEvent.BUTTON3_DOWN_MASK else InputEvent.BUTTON1_DOWN_MASK
    val time = System.currentTimeMillis()
    target.dispatchEvent(MouseEvent(target, MouseEvent.MOUSE_MOVED, time, 0, local.x, local.y, 0, false, MouseEvent.NOBUTTON))
    target.dispatchEvent(MouseEvent(target, MouseEvent.MOUSE_PRESSED, time, mask, local.x, local.y, 1, button == MouseEvent.BUTTON3, button))
    target.dispatchEvent(MouseEvent(target, MouseEvent.MOUSE_RELEASED, time, 0, local.x, local.y, 1, button == MouseEvent.BUTTON3, button))
    target.dispatchEvent(MouseEvent(target, MouseEvent.MOUSE_CLICKED, time, 0, local.x, local.y, 1, button == MouseEvent.BUTTON3, button))
}
