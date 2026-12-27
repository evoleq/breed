package org.evoleq.breed.lab.ui

import androidx.compose.ui.geometry.Rect
import java.awt.Window
import java.awt.event.MouseEvent
import java.nio.file.Files
import javax.swing.Timer

internal enum class AssignmentRoute { A, B }
internal enum class AssignmentCase { FREE, MOVE, CANCEL, FULL, CREATE, CREATE_CANCEL }
internal fun assignmentCase(value: String?) = value?.let { AssignmentCase.valueOf(it) } ?: AssignmentCase.FREE

/** One owner-approved comparison; direction changes input only, never fixture or outcome. */
internal data class AssignmentScenario(
    val route: AssignmentRoute,
    val case: AssignmentCase = AssignmentCase.FREE,
    val node: String = "owner",
    val target: String = "SERVICES",
    val expectedPoint: LayoutPoint = LayoutPoint(644f, 52f),
) {
    val createsGroup get() = case == AssignmentCase.CREATE || case == AssignmentCase.CREATE_CANCEL
    val entryId get() = if (route == AssignmentRoute.A) "node:$node" else "group:$target"
    val actionId get() = if (route == AssignmentRoute.A) "action:assign-group" else "action:add-node"
    val choiceId get() = if (createsGroup) "choice:group:new" else if (route == AssignmentRoute.A) "choice:group:$target" else "choice:node:$node"
}

/** Fully pinned schema 4. SERVICES has a 180x66 slot at (644,52), below its header. */
internal fun assignmentFixture(case: AssignmentCase = AssignmentCase.FREE): GraphLayout {
    val roles = listOf("review", "impl1", "impl2", "verify", "impl3")
    val services = listOf("github", "tests", "ide")
    val resources = listOf("manifest", "report", "repo")
    val positions = roles.mapIndexed { i, id -> id to LayoutPoint(24f + i % 2 * 224f, 52f + i / 2 * 110f) }.toMap() +
        mapOf("owner" to LayoutPoint(24f, 450f), "github" to LayoutPoint(644f, 162f),
            "tests" to LayoutPoint(868f, 162f), "ide" to LayoutPoint(644f, 272f)) +
        resources.mapIndexed { i, id -> id to LayoutPoint(24f + i * 200f, 612f) }.toMap()
    val free = GraphLayout("ui004-synthetic-process-v1", positions,
        roles.associateWith { LayoutMembership.Group("ROLES") } +
            services.associateWith { LayoutMembership.Group("SERVICES") } +
            resources.associateWith { LayoutMembership.Group("RESOURCES") } +
            ("owner" to LayoutMembership.Free),
        mapOf("ROLES" to GraphBounds(0f, 0f, 600f, 400f),
            "SERVICES" to GraphBounds(620f, 0f, 600f, 400f),
            "RESOURCES" to GraphBounds(0f, 560f, 620f, 220f)))
    if (case in listOf(AssignmentCase.FREE,AssignmentCase.CREATE,AssignmentCase.CREATE_CANCEL)) return free
    val grouped = free.copy(positions=free.positions+("owner" to LayoutPoint(248f,272f)),
        memberships=free.memberships+("owner" to LayoutMembership.Group("ROLES")))
    return if (case != AssignmentCase.FULL) grouped else grouped.copy(
        positions=grouped.positions+mapOf("github" to LayoutPoint(644f,52f), "tests" to LayoutPoint(644f,162f)),
        groupBounds=grouped.groupBounds+("SERVICES" to GraphBounds(620f,0f,204f,400f)))
}

/** Verification reads accepted host state AND independently decoded durable JSON. No action dispatch. */
internal fun verifyAssignment(layout: GraphLayout, scenario: AssignmentScenario) {
    val initial = assignmentFixture(scenario.case)
    if(scenario.case == AssignmentCase.CREATE) {
        val id=(layout.memberships[scenario.node] as? LayoutMembership.Group)?.id
        check(id!=null && id !in initial.groupBounds && layout.groupTitles[id]==nextGroupName(initial.groupTitles.values))
        // Independent real-fixture oracle: 400..560 gap minus 142 frame leaves 18 dp,
        // balanced at y=409; owner keeps its 52 dp frame inset at y=461.
        check(layout==initial.copy(positions=initial.positions+(scenario.node to LayoutPoint(24f,461f)),memberships=initial.memberships+(scenario.node to LayoutMembership.Group(id)),
            groupBounds=initial.groupBounds+(id to GraphBounds(0f,409f,228f,142f)),
            groupTitles=initial.groupTitles+(id to layout.groupTitles.getValue(id)))) { "Creation changed unrelated layout: $layout" }
        return
    }
    val expected = if (scenario.case in listOf(AssignmentCase.CANCEL, AssignmentCase.FULL,AssignmentCase.CREATE_CANCEL)) initial else initial.copy(
        positions = initial.positions + (scenario.node to scenario.expectedPoint),
        memberships = initial.memberships + (scenario.node to LayoutMembership.Group(scenario.target)))
    check(layout == expected) {
        "Expected only ${scenario.node} -> ${scenario.target} at ${scenario.expectedPoint}; observed=$layout"
    }
}

internal fun currentMeasuredTarget(observation: GraphHostObservation, id: String): Rect? {
    val viewport = observation.bounds["viewport"] ?: return null
    val measured = observation.bounds[id] ?: return null
    val expected = observation.expectedTargets[id]?.translate(viewport.topLeft) ?: return null
    return measured.takeIf { observation.ready && listOf(it.left - expected.left, it.top - expected.top,
        it.right - expected.right, it.bottom - expected.bottom).all { d -> d.isFinite() && kotlin.math.abs(d) <= 1f } }
}

/** Measured text/control bounds reject the compact letter-column regression. */
internal fun assignmentHeaderVisible(observation: GraphHostObservation): Boolean {
    val header = observation.bounds["header"] ?: return false
    val title = observation.bounds["header:title"] ?: return false
    val status = observation.bounds["header:status"] ?: return false
    val controls = observation.bounds["toolbar:controls"] ?: return false
    val selection = observation.bounds["toolbar:status"] ?: return false
    val viewport = observation.bounds["viewport"] ?: return false
    val density = observation.density
    fun insideHeader(rect: Rect) = rect.left >= header.left && rect.right <= header.right &&
        rect.top >= header.top && rect.bottom <= header.bottom
    return density.isFinite() && density > 0f && insideHeader(title) && insideHeader(status) &&
        title.width >= 240f*density && title.height in 1f..(80f*density) &&
        status.width >= 150f*density && status.height in 1f..(21f*density) &&
        controls.height in 1f..(42f*density) && selection.height in 1f..(38f*density) &&
        listOf(header, controls, selection).all { it.left >= viewport.left-1f && it.right <= viewport.right+1f }
}

/** The fixture's header hit area scales with the measured frame, never with screen pixels. */
internal fun assignmentEntryClickBounds(rect: Rect, scenario: AssignmentScenario): Rect {
    if (scenario.route == AssignmentRoute.A) return rect
    val frame = assignmentFixture(scenario.case).groupBounds.getValue(scenario.target)
    val sx = rect.width/frame.width
    val sy = rect.height/frame.height
    return Rect(rect.left+12f*sx, rect.top+8f*sy, rect.left+140f*sx, rect.top+30f*sy)
}

/** Actual rendered controls must coexist inside the same popup, with separate hit areas. */
internal fun assignmentMenuVisible(observation: GraphHostObservation, scenario: AssignmentScenario): Boolean {
    val popup = observation.bounds["popup:context"] ?: return false
    val parent = observation.bounds[scenario.actionId] ?: return false
    val choice = observation.bounds[scenario.choiceId] ?: return false
    fun contained(rect: Rect) = rect.width > 1f && rect.height > 1f &&
        rect.left >= popup.left && rect.top >= popup.top && rect.right <= popup.right && rect.bottom <= popup.bottom
    return contained(parent) && contained(choice) && !parent.overlaps(choice)
}

/** Confirmation geometry is measured from the real popup and both live controls. */
internal fun assignmentConfirmationVisible(observed: GraphHostObservation): Boolean {
    val popup=observed.bounds["confirmation:move"] ?: return false
    val accept=observed.bounds["confirmation:accept"] ?: return false
    val cancel=observed.bounds["confirmation:cancel"] ?: return false
    val names=observed.bounds["confirmation:names"] ?: return false
    return listOf(accept,cancel,names).all { it.width>1f && it.height>1f && it.left>=popup.left &&
        it.right<=popup.right && it.top>=popup.top && it.bottom<=popup.bottom } && !accept.overlaps(cancel)
}

/** Editor observations include the actual input, source/intent and both rendered buttons. */
internal fun creationEditorVisible(observed: GraphHostObservation): Boolean {
    val popup=observed.bounds["editor:create"] ?: return false
    val controls=listOf("editor:name","editor:intent","editor:accept","editor:cancel").map {
        observed.bounds[it] ?: return false
    }
    return controls.all { it.width>1f && it.height>1f && it.left>=popup.left && it.right<=popup.right &&
        it.top>=popup.top && it.bottom<=popup.bottom } && !controls[2].overlaps(controls[3])
}

private fun verifyNoSubmission(observed: GraphHostObservation, proof: GraphHostProof, scenario: AssignmentScenario) {
    check(observed.assignmentTrace == AssignmentTrace())
    check(observed.acceptedLayout == assignmentFixture(scenario.case))
    check(Files.readString(proof.layoutPath) == encodeGraphLayout(assignmentFixture(scenario.case)))
    check(Files.notExists(proof.layoutPath.resolveSibling("layout.json.lock")))
}

/** Condition-driven actual-popup workflow. Pacing delays presentation only, never satisfies a wait. */
internal fun startAssignmentWorkflow(proof: GraphHostProof, window: Window, close: () -> Unit): () -> Unit {
    val scenario = requireNotNull(proof.scenario)
    var step = if (proof.reload) "await-reload" else "await-ready"
    var deadline = System.nanoTime() + 15_000_000_000L
    var nextAction = 0L
    var stopped = false
    lateinit var timer: Timer
    fun advance(next: String) {
        step = next
        deadline = System.nanoTime() + 15_000_000_000L + proof.pacingMs * 1_000_000L
        nextAction = System.nanoTime() + proof.pacingMs * 1_000_000L
        println("ASSIGNMENT route=${scenario.route} step=$step fixture=${proof.layoutPath}")
    }
    fun verifyVisible() {
        val observed = proof.observation
        if (!proof.reload) {
            val trace=observed.assignmentTrace
            check(trace.intents==1 && trace.writes==1 && trace.saved && trace.requestId!=null && trace.requestId==trace.receiptId) {
                "Expected one correlated assignment/write/receipt; observed=$trace"
            }
        }
        check(assignmentHeaderVisible(observed)) { "Unusable measured header/toolbar: $observed" }
        check(observed.expectedTargets.keys.all { currentMeasuredTarget(observed, it) != null }) {
            "World geometry differs from current transform: $observed"
        }
        val accepted=requireNotNull(observed.acceptedLayout)
        val durable=decodeGraphLayout(Files.readString(proof.layoutPath), assignmentFixture(scenario.case).viewId)
        verifyAssignment(accepted, scenario)
        verifyAssignment(durable, scenario)
        check(accepted==durable) { "Accepted and durable creation/assignment differ" }
        val node = requireNotNull(currentMeasuredTarget(observed, "node:${scenario.node}"))
        val target=if(scenario.createsGroup) (observed.acceptedLayout?.memberships?.get(scenario.node) as? LayoutMembership.Group)?.id else scenario.target
        val group = requireNotNull(currentMeasuredTarget(observed, "group:$target"))
        check(node.left >= group.left && node.right <= group.right && node.top >= group.top && node.bottom <= group.bottom)
        check("free:${scenario.node}" !in observed.bounds)
        check(observed.groupCounts[target] == if(scenario.createsGroup) 1 else 4)
        check(observed.contextNode == null && observed.contextGroup == null)
        check(observed.graphHasFocus && window.isFocused)
    }
    timer = Timer(25) {
        try {
            proof.sampleCoordinates()
            val observed = proof.observation
            val outcomeTarget=if(scenario.createsGroup)
                (observed.acceptedLayout?.memberships?.get(scenario.node) as? LayoutMembership.Group)?.id else scenario.target
            check(System.nanoTime() < deadline) {
                "step=$step expected=${scenario.actionId}/${scenario.choiceId} observed=$observed fixture=${proof.layoutPath}"
            }
            if (System.nanoTime() >= nextAction) when (step) {
                "await-ready" -> currentMeasuredTarget(observed, scenario.entryId)?.let { rect ->
                    if (window.isFocused && assignmentHeaderVisible(observed) &&
                        observed.expectedTargets.keys.all { currentMeasuredTarget(observed, it) != null }) {
                        check(observed.acceptedLayout == assignmentFixture(scenario.case))
                        check(Files.readString(proof.layoutPath) == encodeGraphLayout(assignmentFixture(scenario.case)))
                        // Group header avoids node/edge hit targets inside the frame.
                        val click = assignmentEntryClickBounds(rect, scenario)
                        pointerClick(window, click, MouseEvent.BUTTON3)
                        advance("await-popup")
                    }
                }
                "await-popup" -> {
                    val correct = if (scenario.route == AssignmentRoute.A) observed.contextNode == scenario.node else observed.contextGroup == scenario.target
                    if (correct && "popup:context" in observed.bounds) advance("choose-action")
                }
                "choose-action" -> observed.bounds[scenario.actionId]?.let {
                    pointerClick(window, it, MouseEvent.BUTTON1)
                    advance("await-choices")
                }
                "await-choices" -> if (assignmentMenuVisible(observed, scenario)) {
                    // Collapse and reopen via the real retained parent. A stale transient measurement
                    // cannot satisfy this full trajectory; no submission occurs during either toggle.
                    if (scenario.case == AssignmentCase.FREE || scenario.createsGroup) {
                        pointerClick(window, observed.bounds.getValue(scenario.actionId), MouseEvent.BUTTON1)
                        advance("await-collapsed")
                    } else advance("choose-item")
                }
                "await-collapsed" -> if (scenario.choiceId !in observed.bounds && scenario.actionId in observed.bounds) {
                    check(observed.acceptedLayout == assignmentFixture(scenario.case))
                    check(observed.assignmentTrace.intents == 0 && observed.assignmentTrace.writes == 0)
                    check(Files.readString(proof.layoutPath) == encodeGraphLayout(assignmentFixture(scenario.case)))
                    pointerClick(window, observed.bounds.getValue(scenario.actionId), MouseEvent.BUTTON1)
                    advance("await-reopened-choices")
                }
                "await-reopened-choices" -> if (assignmentMenuVisible(observed, scenario)) advance("choose-item")
                "choose-item" -> observed.bounds[scenario.choiceId]?.let {
                    check(assignmentMenuVisible(observed, scenario))
                    pointerClick(window, it, MouseEvent.BUTTON1)
                    advance(if(scenario.createsGroup) "await-editor" else if (scenario.case in listOf(AssignmentCase.MOVE, AssignmentCase.CANCEL)) "await-confirmation"
                        else if (scenario.case == AssignmentCase.FULL) "await-no-room" else "await-outcome")
                }
                "await-editor" -> if(creationEditorVisible(observed)) {
                    verifyNoSubmission(observed,proof,scenario)
                    check(observed.creationName==nextGroupName(assignmentFixture(scenario.case).groupTitles.values))
                    check(observed.creationIntent=="Mission Owner: Ohne Gruppe → neue Gruppe")
                    advance("choose-editor")
                }
                "choose-editor" -> if(creationEditorVisible(observed)) {
                    pointerClick(window,observed.bounds.getValue(if(scenario.case==AssignmentCase.CREATE_CANCEL)
                        "editor:cancel" else "editor:accept"),MouseEvent.BUTTON1)
                    advance(if(scenario.case==AssignmentCase.CREATE_CANCEL) "await-cancelled" else "await-outcome")
                }
                "await-confirmation" -> if (observed.confirmation != null && assignmentConfirmationVisible(observed)) {
                    check(observed.confirmation.node == scenario.node && observed.confirmation.target == scenario.target)
                    check(observed.confirmationText == "Mission Owner: Rollen & Human Gates → Services & MCPs")
                    check(observed.confirmation.expected == AssignmentContext(assignmentFixture(scenario.case).positions,
                        assignmentFixture(scenario.case).memberships,assignmentFixture(scenario.case).groupBounds,assignmentFixture(scenario.case).groupTitles))
                    verifyNoSubmission(observed, proof, scenario)
                    advance("choose-confirmation")
                }
                "choose-confirmation" -> if (assignmentConfirmationVisible(observed)) {
                    pointerClick(window,observed.bounds.getValue(if(scenario.case == AssignmentCase.CANCEL)
                        "confirmation:cancel" else "confirmation:accept"),MouseEvent.BUTTON1)
                    advance(if(scenario.case == AssignmentCase.CANCEL) "await-cancelled" else "await-outcome")
                }
                "await-cancelled", "await-no-room" -> if (observed.confirmation == null && observed.graphHasFocus &&
                    observed.contextNode == null && observed.contextGroup == null &&
                    (step != "await-no-room" || (observed.assignmentProblem == AssignmentProblem.NO_ROOM && observed.feedbackText == "Kein freier Platz in dieser Gruppe. Layout bleibt unverändert." && "assignment:feedback" in observed.bounds))) {
                    verifyNoSubmission(observed,proof,scenario)
                    check(window.isFocused)
                    check(observed.expectedTargets.keys.all { currentMeasuredTarget(observed,it) != null })
                    if (step == "await-no-room") {
                        val feedback=observed.bounds.getValue("assignment:feedback")
                        val header=observed.bounds.getValue("header")
                        check(feedback.width>100f*observed.density && feedback.height in 1f..(60f*observed.density) &&
                            feedback.left>=header.left && feedback.right<=header.right && feedback.bottom<=window.height)
                    }
                    verifyAssignment(requireNotNull(observed.acceptedLayout),scenario)
                    check(assignmentHeaderVisible(observed))
                    advance("finish-unchanged")
                }
                "finish-unchanged" -> {
                    verifyNoSubmission(observed,proof,scenario)
                    proof.markPassed()
                    println("ASSIGNMENT PASS route=${scenario.route} case=${scenario.case} unchanged=true no-submission=true feedback=${observed.feedbackText}")
                    stopped=true;timer.stop();close()
                }
                "await-outcome", "await-reload", "verify-reload" -> if (observed.ready &&
                    (if(scenario.createsGroup) (observed.acceptedLayout?.memberships?.get(scenario.node) as? LayoutMembership.Group)?.id?.let { it !in assignmentFixture(scenario.case).groupBounds } == true
                        else observed.acceptedLayout?.memberships?.get(scenario.node) == LayoutMembership.Group(scenario.target)) &&
                    currentMeasuredTarget(observed, "node:${scenario.node}") != null &&
                    currentMeasuredTarget(observed,"group:$outcomeTarget") != null &&
                    observed.expectedTargets.keys.all { currentMeasuredTarget(observed,it) != null } && observed.graphHasFocus && window.isFocused &&
                    "free:${scenario.node}" !in observed.bounds && observed.contextNode == null && observed.contextGroup == null) {
                    if (step == "await-reload") advance("verify-reload")
                    else {
                        verifyVisible()
                        proof.markPassed()
                        println("ASSIGNMENT PASS route=${scenario.route} reload=${proof.reload} fixture=${proof.layoutPath}")
                        stopped = true
                        timer.stop()
                        close()
                    }
                }
            }
        } catch (failure: Exception) {
            if (step in listOf("await-ready", "await-popup", "choose-action", "await-choices",
                    "await-collapsed", "await-reopened-choices", "choose-item", "await-editor", "choose-editor")) {
                println("ASSIGNMENT pre-submit unchanged=${Files.readString(proof.layoutPath) == encodeGraphLayout(assignmentFixture(scenario.case))} " +
                    "no-write-lock=${Files.notExists(proof.layoutPath.resolveSibling("layout.json.lock"))}")
            }
            println("ASSIGNMENT FAIL route=${scenario.route} step=$step reason=${failure.message} observed=${proof.observation}")
            stopped = true
            timer.stop()
            close()
        }
    }
    timer.start()
    return { timer.stop(); if (!stopped) println("ASSIGNMENT STOP step=$step durable=${Files.readString(proof.layoutPath)}") }
}
