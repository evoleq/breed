package org.evoleq.breed.lab.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withContext
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*
import kotlin.math.*
import org.evoleq.breed.core.Phase
import org.evoleq.breed.lab.LocalMission
import java.nio.file.Path as FilePath

private data class GraphContext(val target: GraphTarget, val position: IntOffset)

private enum class DraftGroupKind(val title: String) {
    ROLES("Rollen & Human Gates"), SERVICES("Services & MCPs"), RESOURCES("Ressourcen")
}
private fun groupFor(kind: DraftKind): DraftGroupKind = when (kind) {
    DraftKind.ROLE, DraftKind.HUMAN -> DraftGroupKind.ROLES
    DraftKind.SERVICE, DraftKind.MCP -> DraftGroupKind.SERVICES
    DraftKind.RESOURCE -> DraftGroupKind.RESOURCES
}
internal data class DraftRoute(val points: List<Offset>, val label: Offset)
internal fun route(edge: DraftEdge, positions: Map<String, Offset>): DraftRoute {
    val a = positions.getValue(edge.from)
    val b = positions.getValue(edge.to)
    val horizontal = abs(b.x-a.x) >= abs(b.y-a.y)
    val forward = if (horizontal) b.x >= a.x else b.y >= a.y
    val start = if (edge.bottom) a+Offset(90f,66f) else if (horizontal) a+Offset(if(forward)180f else 0f,33f) else a+Offset(90f,if(forward)66f else 0f)
    val end = if (edge.bottom) b+Offset(90f,66f) else if (horizontal) b+Offset(if(forward)0f else 180f,33f) else b+Offset(90f,if(forward)0f else 66f)
    if (edge.id == "source1") {
        val x = max(a.x,b.x)+235f
        val from = a+Offset(180f,33f)
        val to = b+Offset(180f,33f)
        return DraftRoute(listOf(from,Offset(x,from.y),Offset(x,to.y),to),Offset(x,(from.y+to.y)/2))
    }
    if (edge.bottom) {
        val y = max(start.y,end.y)+65f
        return DraftRoute(listOf(start,Offset(start.x,y),Offset(end.x,y),end),Offset((start.x+end.x)/2,y))
    }
    val middle = (start+end)/2f
    val c1 = if (horizontal) Offset(middle.x,start.y) else Offset(start.x,middle.y)
    val c2 = if (horizontal) Offset(middle.x,end.y) else Offset(end.x,middle.y)
    val points=(0..30).map { i ->
        val t=i/30f;val u=1f-t
        start*(u*u*u)+c1*(3f*u*u*t)+c2*(3f*u*t*t)+end*(t*t*t)
    }
    return DraftRoute(points,points[15])
}
@Composable
private fun DraftText(value: String, color: Color, size: Int = 14, bold: Boolean = false, modifier: Modifier = Modifier) {
    BasicText(value,modifier,style=TextStyle(color=color,fontSize=size.sp,lineHeight=(size+4).sp,fontWeight=if(bold)FontWeight.SemiBold else FontWeight.Normal))
}
@Composable
private fun DraftAction(value: String, ink: Color, surface: Color, modifier: Modifier = Modifier, enabled: Boolean = true, action: () -> Unit) {
    DraftText(value,ink,14,true,modifier.background(surface,RoundedCornerShape(8.dp)).clickable(enabled=enabled,role=Role.Button,onClick=action).padding(horizontal=14.dp,vertical=9.dp))
}

/** One focusable popup owns both panes. Narrow windows stack them in one scrollable column. */
@Composable
private fun DraftContextPanes(expanded: Boolean, maxWidth: Dp, maxHeight: Dp,
    surface: Color, border: Color, modifier: Modifier,
    choices: @Composable () -> Unit, parent: @Composable () -> Unit) {
    BoxWithConstraints(modifier.width((if (expanded) 490.dp else 235.dp).coerceAtMost(maxWidth))
        .heightIn(max=maxHeight).background(surface,RoundedCornerShape(8.dp))
        .border(1.dp,border,RoundedCornerShape(8.dp)).padding(4.dp)) {
        if (expanded && this.maxWidth >= 470.dp) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Column(Modifier.width(227.dp).verticalScroll(rememberScrollState())) { parent() }
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState())
                    .border(1.dp,border,RoundedCornerShape(6.dp)).padding(4.dp)) { choices() }
            }
        } else {
            Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState())) {
                parent()
                if (expanded) Column(Modifier.fillMaxWidth().padding(start=12.dp,top=4.dp)
                    .border(1.dp,border,RoundedCornerShape(6.dp)).padding(4.dp)) { choices() }
            }
        }
    }
}
private fun previewLayoutPath(): FilePath {
    val override = System.getenv("BREED_GRAPH_LAYOUT_PATH")?.takeIf { it.isNotBlank() }
    if (override != null) return FilePath.of(override)
    val stateHome = System.getenv("XDG_STATE_HOME")?.takeIf { it.isNotBlank() }
        ?: System.getProperty("user.home") + "/.local/state"
    return FilePath.of(stateHome, "breed-lab", "layouts", "ui004-synthetic-process-v1.json")
}

internal fun graphDesignPreview() = graphDesignPreview(
    mutableStateOf(PreviewRevision(syntheticRows(), syntheticGeometry)),
)

/** Injectable observable synthetic facts; the default entry and layout schema remain unchanged. */
internal fun graphDesignPreview(source: State<PreviewRevision>, proof: GraphHostProof? = null, groupTitleEntry: GroupTitleHostEntry? = null) = application(exitProcessOnExit = proof == null) {
    val titleScope = proof?.connectionScope ?: "ui004-synthetic-process-v1"
    val titleOwner = rememberTitleOwner(source, titleScope)
    val publication = titleOwner.value.publication
    val titleEnabled = proof != null && System.getenv("BREED_TITLE_EDIT") == "1"
    var titleBuffer by remember { mutableStateOf("") }
    var titleError by remember { mutableStateOf<String?>(null) }
    fun syncTitleSource() {
        titleOwner.value = observeTitleSource(titleOwner.value, source, source.value, titleScope)
    }
    val preview = publication.scene
    if (preview == null) {
        Window(onCloseRequest = { exitApplication() }, title = "Breed Graph Design · Synthetic preview") {
            BasicText("Graphinhalt nicht verfügbar")
        }
        return@application
    }
    val dark=System.getenv("BREED_GRAPH_THEME")=="dark"
    val labelVariant=remember { captionVariant(System.getenv("BREED_LABEL_VARIANT")) }
    var captionPointer by remember { mutableStateOf<Offset?>(null) }
    val palette=if(dark) darkPalette else lightPalette
    val card=palette.card
    val positionFlow = remember { graphPositionFlow() }
    val connectionFlow=remember { graphConnectionFlow() }
    var connections by remember { mutableStateOf(ConnectionSession()) }
    val reloadFlow = remember { graphReloadFlow() }
    var reloadState by remember { mutableStateOf(GraphReloadState()) }
    var reloadSerial by remember { mutableStateOf(0L) }
    var connectionReloadRequest by remember { mutableStateOf<Long?>(null) }
    var pointerPressed by remember { mutableStateOf(false) }
    var pendingLayoutWrites by remember { mutableStateOf(0) }
    var connectionReloads by remember { mutableStateOf(0) }
    var connectionSerial by remember { mutableStateOf(0L) }
    var connectionToken by remember { mutableStateOf<Long?>(null) }
    var pressedTarget by remember { mutableStateOf<GraphTarget>(GraphTarget.Background) }
    var pressedEndpoint by remember { mutableStateOf<ConnectionEndpoint?>(null) }
    var pressedWorld by remember { mutableStateOf(LayoutPoint(0f,0f)) }
    var graphClicks by remember { mutableStateOf(0) }
    var layoutWriteAttempts by remember { mutableStateOf(0) }
    fun dispatchConnection(action: ConnectionAction) {
        val next = connectionFlow.evolve(connections,action).state
        proof?.recordConnectionState(next, layoutWriteAttempts)
        connections = next
    }
    val areaFlow=remember { graphAreaFlow() }
    var areaSelection by remember { mutableStateOf<AreaSelection>(AreaSelection.Inactive) }
    var areaGesture by remember { mutableStateOf(false) }
    fun dispatchArea(action: AreaAction) {
        areaSelection=areaFlow.evolve(areaSelection,action).state
    }
    val declaredGroups = remember {
        proof?.connectionFixture?.groups ?: DraftGroupKind.entries.map { group ->
            LayoutGroupSpec(group.name, group.title,
                preview.nodes.filter { groupFor(it.kind) == group }.map { it.id })
        }
    }
    var graphPositions by remember { mutableStateOf(GraphPositionState(
        preview.nodes.associate { it.id to LayoutPoint(it.position.x, it.position.y) },
        declaredMemberships(declaredGroups),
    )) }
    val layoutStore = remember { JsonGraphLayoutStore(proof?.layoutPath ?: previewLayoutPath(), proof?.connectionScope ?: "ui004-synthetic-process-v1") }
    val hostLifetime = remember { GroupTitleHostLifetime() }
    val renameAdmission = remember { GroupTitleHostAdmission() }
    val pendingDrops = remember { Channel<GraphPositionCommand>(Channel.UNLIMITED) }
    var layoutReady by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    var layoutMessage by remember { mutableStateOf("Layout wird geladen …") }
    var groupSelection by remember { mutableStateOf<String?>(null) }
    var groupTitleMessage by remember { mutableStateOf<String?>(null) }
    var assignmentTrace by remember { mutableStateOf(AssignmentTrace()) }
    fun dispatchPositionWithObservation(action: GraphPositionAction, titleSourceObserved: Boolean) {
        if (!hostLifetime.valid) return
        if (closing && action !is GraphPositionAction.AssignmentWritten && action !is GraphPositionAction.AssignmentFailed &&
            action !is GraphPositionAction.DetachWritten && action !is GraphPositionAction.DetachFailed &&
            action !is GraphPositionAction.GroupCreationWritten && action !is GraphPositionAction.GroupCreationFailed &&
            action !is GraphPositionAction.GroupTitleCompleted) return
        if(!graphEditingAllowed(reloadState)) return
        val currentFlow = if (action is GraphPositionAction.RenameGroup) {
            fun environment(): GroupTitleEnvironment {
                val liveGroups = activeLayoutGroups(declaredGroups, graphPositions.memberships, graphPositions.groupTitles)
                val visible = projectGroupRegions(liveGroups, graphPositions.positions, graphPositions.groupBounds).map { it.group.id }.toSet()
                return GroupTitleEnvironment(layoutStore.viewId, declaredGroups.map { it.id }.toSet(), visible)
            }
            if (!admitGroupTitleHostRequest(action, { graphPositions }, ::environment,
                    { hostLifetime.valid && !closing && graphEditingAllowed(reloadState) && renameAdmission.available() },
                    { if (!titleSourceObserved) syncTitleSource() })) return
            graphPositionFlow(environment())
        } else positionFlow
        val before = graphPositions
        val evolved = currentFlow.evolve(graphPositions, action)
        groupTitleMessage = renameFeedbackAfterAction(groupTitleMessage, before, evolved.state, action)
        graphPositions = evolved.state
        evolved.commands.forEach { command ->
            layoutWriteAttempts++
            proof?.recordConnectionState(connections, layoutWriteAttempts)
            layoutMessage = when (command) {
                is GraphPositionCommand.RecoverGroupTitle -> "Gruppentitel wird abgeglichen …"
                is GraphPositionCommand.PersistGroupTitle -> "Gruppentitel wird gespeichert …"
                is GraphPositionCommand.PersistNode, is GraphPositionCommand.PersistNodes -> "Layout wird gespeichert …"
                is GraphPositionCommand.PersistAssignment -> "Gruppenzuordnung wird gespeichert …"
                is GraphPositionCommand.PersistDetach -> "Gruppenzuordnung wird gespeichert …"
                is GraphPositionCommand.PersistGroupCreation -> "Gruppe wird gespeichert …"
            }
            if (command is GraphPositionCommand.PersistGroupTitle) groupTitleMessage = layoutMessage
            val queued = enqueueGraphLayout(pendingDrops, command) { pendingLayoutWrites += it }
            val requestId=when(command) {
                is GraphPositionCommand.PersistAssignment -> command.assignment.requestId
                is GraphPositionCommand.PersistGroupCreation -> command.creation.requestId
                else -> null
            }
            if(requestId!=null) assignmentTrace=assignmentTrace.copy(requestId=requestId,intents=assignmentTrace.intents+1)
            if (!queued) {
                graphPositions = positionFlow.evolve(graphPositions, when(command) {
                    is GraphPositionCommand.PersistGroupTitle -> GroupTitleWriteResult(command.intent, GroupTitleOutcome.DefiniteFailure).receipt()
                    is GraphPositionCommand.PersistAssignment -> GraphPositionAction.AssignmentFailed(command.assignment.requestId)
                    is GraphPositionCommand.PersistDetach -> GraphPositionAction.DetachFailed(command.id,command.requestId)
                    is GraphPositionCommand.PersistGroupCreation -> GraphPositionAction.GroupCreationFailed(command.creation.requestId)
                    else -> return@forEach
                }).state
                layoutMessage = "Speicherung nicht angenommen"
                if (command is GraphPositionCommand.PersistGroupTitle) groupTitleMessage = layoutMessage
            }
        }
    }
    fun dispatchPosition(action: GraphPositionAction) = dispatchPositionWithObservation(action, false)
    // Admission precedes launching IO. Only the matching terminal receipt may install/reset.
    fun finishReload(id: Long, completion: GraphReloadCompletion, fresh: GroupTitleFreshRead? = null) {
        if (!hostLifetime.valid) return
        completeTitleReload(reloadState, id, completion, titleOwner.value, titleScope, reloadFlow) { receipt, titles, layout ->
            if (!hostLifetime.valid || reloadState.pending != id) return@completeTitleReload
            // Prepare all immutable values before publishing the matching receipt.
            val positions = layout?.let {
                if (fresh != null) {
                    prepareGroupTitleHostRecovery(graphPositions, fresh, it,
                        GroupTitleEnvironment(layoutStore.viewId, declaredGroups.map { group -> group.id }.toSet(), emptySet()))
                } else installGraphPositionLayout(graphPositions, GraphPositionAction.Install(
                    it.positions, it.memberships, it.groupBounds, it.groupTitles))
            }
            val terminal = if (layout != null && positions == null) receipt.copy(problem="Reload-Abgleich fehlgeschlagen") else receipt
            val resetConnections = positions?.let { connectionFlow.evolve(connections, ConnectionAction.Reset).state }
            androidx.compose.runtime.snapshots.Snapshot.withMutableSnapshot {
                if (positions != null) {
                    groupSelection = (selectionAfterGroupInstall(groupSelection?.let { GraphTarget.Group(it) }, positions,
                        projectGroupRegions(activeLayoutGroups(declaredGroups, positions.memberships, positions.groupTitles),
                            positions.positions, positions.groupBounds).map { it.group.id }.toSet()) as? GraphTarget.Group)?.id
                    graphPositions = positions
                    connections = resetConnections!!
                    titleOwner.value = titles
                    connectionReloads++
                }
                publishReloadFeedback(terminal, graphPositions, positions != null,
                    connectionInputEnabled(proof?.connectionMode)) { storage, rename ->
                    layoutMessage = storage
                    groupTitleMessage = rename
                }
                reloadState = terminal
            }
            if (resetConnections != null) proof?.recordConnectionState(resetConnections, layoutWriteAttempts)
        }
    }
    LaunchedEffect(layoutStore) {
        val loaded = withContext(Dispatchers.IO) { layoutStore.read() }
        val saved = when (loaded) {
            is LayoutRead.Loaded -> loaded.layout
            else -> GraphLayout(layoutStore.viewId, emptyMap())
        }
        val restored = withContext(Dispatchers.Default) {
            restoreMembershipLayout(declaredGroups, preview.edges.map { LayoutLink(it.from, it.to) },
                preview.nodes.associate { it.id to LayoutPoint(it.position.x, it.position.y) }, saved)
        }
        dispatchPosition(GraphPositionAction.Install(restored.positions,restored.memberships,restored.groupBounds,restored.groupTitles))
        layoutMessage = when (loaded) {
            LayoutRead.Missing -> "Gruppiertes Ausgangslayout · Verschieben speichert lokal"
            is LayoutRead.Loaded -> "Gespeicherte Positionen geladen · übrige Knoten nach Typ gruppiert"
            is LayoutRead.Failed -> "Automatisches Ausgangslayout · Layoutdatei fehlerhaft: ${loaded.message}"
        }
        layoutReady = true
        for (command in pendingDrops) {
            if (command is GraphPositionCommand.RecoverGroupTitle) {
                try {
                    val fresh = withContext(Dispatchers.IO) {
                        layoutStore.readGroupTitleRecovery(GroupTitleWriteResult(command.intent, GroupTitleOutcome.Uncertain))
                    }
                    if (hostLifetime.valid && !closing && reloadState.pending == command.reloadId &&
                        graphPositions.pendingGroupTitle == PendingGroupTitle(command.intent, true)) {
                        val layout = (fresh.read as? LayoutRead.Loaded)?.layout
                        finishReload(command.reloadId, layout?.let { GraphReloadCompletion.Success(it) }
                            ?: GraphReloadCompletion.Failure, fresh)
                    }
                } finally { if (hostLifetime.valid) pendingLayoutWrites-- }
                continue
            }
            if (command is GraphPositionCommand.PersistGroupTitle) {
                executeGroupTitleWrite(command.intent,
                    { layoutStore.renameGroupTitle(command.intent, declaredGroups.map { it.id }.toSet()) },
                    { hostLifetime.valid },
                    { result ->
                        val before = graphPositions
                        val receipt = result.receipt()
                        dispatchPosition(receipt)
                        val admitted = admittedGroupTitleReceipt(before, graphPositions, receipt)
                        if (admitted != null) {
                            layoutMessage = when(admitted.outcome) {
                                GroupTitleOutcome.Saved -> "Gruppentitel gespeichert"
                                GroupTitleOutcome.DefiniteFailure -> "Gruppentitel nicht gespeichert"
                                GroupTitleOutcome.Uncertain -> "Speicherstatus unklar · explizit Reload verwenden"
                            }
                            groupTitleMessage = layoutMessage
                        }
                    },
                    { if (hostLifetime.valid) pendingLayoutWrites-- })
                continue
            }
            if (command is GraphPositionCommand.PersistAssignment || command is GraphPositionCommand.PersistGroupCreation) {
                assignmentTrace = assignmentTrace.copy(writes=assignmentTrace.writes+1)
            }
            val result = try { withContext(Dispatchers.IO) {
                when (command) {
                    is GraphPositionCommand.RecoverGroupTitle -> LayoutWrite.Failed("Recovery is handled by the queue owner")
                    is GraphPositionCommand.PersistGroupTitle -> LayoutWrite.Failed("Title write already handled by queue owner")
                    // Authorized isolated single-writer fixture: preserve all pinned geometry with
                    // the existing merge operation. This does not claim multi-writer conflict safety.
                    is GraphPositionCommand.PersistAssignment -> command.assignment.let { pending ->
                        layoutStore.saveMembership(pending.node,pending.point,LayoutMembership.Group(pending.target),
                            pending.context.positions,pending.context.bounds)
                    }
                    is GraphPositionCommand.PersistNode -> layoutStore.saveNode(command.id, command.point)
                    is GraphPositionCommand.PersistNodes -> layoutStore.saveNodes(command.positions,command.groupBounds)
                    is GraphPositionCommand.PersistDetach -> layoutStore.saveMembership(command.id, command.point, LayoutMembership.Free,command.positions,command.groupBounds)
                    is GraphPositionCommand.PersistGroupCreation -> layoutStore.saveCreatedGroup(command.creation)
                }
            }
            } catch(cancelled: kotlinx.coroutines.CancellationException) {
                throw cancelled
            } catch(failure: Exception) {
                LayoutWrite.Failed(failure.message ?: "Speicherung fehlgeschlagen")
            } finally {
                pendingLayoutWrites--
            }
            if (command is GraphPositionCommand.PersistAssignment) {
                assignmentTrace = assignmentTrace.copy(receiptId=command.assignment.requestId,saved=result==LayoutWrite.Saved)
                if (proof!=null) println("ASSIGNMENT RECEIPT request=${command.assignment.requestId} result=$result closing=$closing")
                dispatchPosition(if(result==LayoutWrite.Saved) GraphPositionAction.AssignmentWritten(command.assignment.requestId)
                    else GraphPositionAction.AssignmentFailed(command.assignment.requestId))
            }
            if (command is GraphPositionCommand.PersistDetach) {
                dispatchPosition(when (result) {
                    LayoutWrite.Saved -> GraphPositionAction.DetachWritten(command.id, command.requestId)
                    is LayoutWrite.Failed -> GraphPositionAction.DetachFailed(command.id, command.requestId)
                })
            }
            if(command is GraphPositionCommand.PersistGroupCreation) {
                assignmentTrace=assignmentTrace.copy(receiptId=command.creation.requestId,saved=result==LayoutWrite.Saved)
                dispatchPosition(when(result) {
                    LayoutWrite.Saved -> GraphPositionAction.GroupCreationWritten(command.creation.requestId)
                    is LayoutWrite.Failed -> GraphPositionAction.GroupCreationFailed(command.creation.requestId)
                })
                if(System.getenv("BREED_GRAPH_TRACE")=="1") println("Graph group creation result=$result title=${command.creation.title}")
            }
            layoutMessage = when (result) {
                LayoutWrite.Saved -> when(command) {
                    is GraphPositionCommand.PersistDetach -> "Knoten aus Gruppe gelöst"
                    is GraphPositionCommand.PersistGroupCreation -> "Gruppe erstellt: ${command.creation.title}"
                    else -> "Layout gespeichert"
                }
                is LayoutWrite.Failed -> "Layout nicht gespeichert: ${result.message}"
            }
        }
        println(PREVIEW_CLOSE_REQUEST)
        exitApplication()
    }

    LaunchedEffect(connectionReloadRequest) {
        val id=connectionReloadRequest ?: return@LaunchedEffect
        // Only storage and layout decoding failures are translated here. Policy failures
        // are handled by the matching transaction owner, outside this catch.
        val completion = try {
            val loaded=withContext(Dispatchers.IO) {
                readOrdinaryHostReload(proof, layoutStore)
            }
            if (loaded is LayoutRead.Loaded &&
                validReloadLayout(loaded.layout,layoutStore.viewId,preview.nodes.map { it.id }.toSet(),
                    declaredGroups.map { it.id }.toSet())) GraphReloadCompletion.Success(loaded.layout)
                else GraphReloadCompletion.Failure
        } catch(cancelled: kotlinx.coroutines.CancellationException) {
            finishReload(id,GraphReloadCompletion.Cancelled)
            throw cancelled
        } catch(failure: Exception) {
            GraphReloadCompletion.Failure
        }
        finishReload(id,completion)
    }

    var selected by remember { mutableStateOf<String?>("owner".takeIf { id -> preview.nodes.any { it.id == id } }) }
    var edgeSelection by remember { mutableStateOf<String?>(null) }
    var detail by remember { mutableStateOf(false) }
    var context by remember { mutableStateOf<GraphContext?>(null) }
    var assignmentChoices by remember { mutableStateOf(false) }
    var assignmentExpected by remember { mutableStateOf<AssignmentContext?>(null) }
    var groupEditor by remember { mutableStateOf(false) }
    var groupName by remember { mutableStateOf("") }
    var awaitingGroupId by remember { mutableStateOf<String?>(null) }
    var captionEditing by remember { mutableStateOf(false) }
    var captionText by remember { mutableStateOf("") }
    fun dismissContext() {
        captionEditing=false
        captionText=""
        context=null
        assignmentChoices=false
        assignmentExpected=null
        groupEditor=false
        dispatchArea(AreaAction.Dismiss)
    }
    var gestureEpoch by remember { mutableStateOf(0) }
    val focusRequester=remember { FocusRequester() }
    var dragTarget by remember { mutableStateOf<GraphTarget>(GraphTarget.Background) }
    var origins by remember { mutableStateOf<Map<String,LayoutPoint>>(emptyMap()) }
    var groupOrigins by remember { mutableStateOf<Map<String,GraphBounds>>(emptyMap()) }
    var nodeDrag by remember { mutableStateOf<NodeDragSnapshot?>(null) }
    val errorInk=if(dark)Color(0xFFF2A6A0)else Color(0xFFB3261E)
    var panOrigin by remember { mutableStateOf(Offset.Zero) }
    var zoom by remember { mutableStateOf(1f) }
    var pan by remember { mutableStateOf(Offset(12f,12f)) }
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    var initialFitPending by remember { mutableStateOf(true) }
    Window(onCloseRequest = {
        if (!closing) {
            reloadState.pending?.let { finishReload(it,GraphReloadCompletion.Cancelled) }
            titleOwner.value = cancelTitle(titleOwner.value)
            closeConnectionContext(::dismissContext) { dispatchConnection(ConnectionAction.Reset) }
            closing = true
            layoutMessage = "Layout wird abgeschlossen …"
            pendingDrops.close()
        }
    },
        // Window preview remains reachable when disabling controls removes child focus.
        onPreviewKeyEvent = { event ->
            val pending = reloadState.pending
            if (pending != null && event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                // Release synchronously; outstanding IO has no authority after this receipt.
                finishReload(pending,GraphReloadCompletion.Cancelled)
                true
            } else false
        },
        title="Breed Graph Design · Synthetic preview",
        state=rememberWindowState(size=DpSize((proof?.widthDp ?: 1320).dp,940.dp))) {
        DisposableEffect(proof, window) {
            val stop = proof?.start(window) {
                reloadState.pending?.let { finishReload(it,GraphReloadCompletion.Cancelled) }
                titleOwner.value = cancelTitle(titleOwner.value)
                closing=true
                pendingDrops.close()
            }
            onDispose {
                hostLifetime.valid = false
                groupTitleEntry?.submit = null
                groupTitleEntry?.requestReload = null
                // Retained menu callbacks must also lose admission after the window dies.
                closing = true
                titleOwner.value = cancelTitle(titleOwner.value)
                stop?.invoke()
            }
        }
        val positions = graphPositions.positions.mapValues { (_, point) -> Offset(point.x, point.y) }
        val groups = activeLayoutGroups(declaredGroups,graphPositions.memberships,graphPositions.groupTitles)
        val regions=projectGroupRegions(groups,graphPositions.positions,graphPositions.groupBounds)
        val boundaryProblem=nodeDrag?.let { drag -> graphPositions.positions[drag.id]?.let { nodeDropProblem(drag,it) } }
        val feedbackText=hostGraphFeedback(graphPositions,boundaryProblem,layoutMessage,groupTitleMessage)
        val nodeLabels=assignmentMenuChoices(preview.nodes.map { it.id to it.title }).associate { it.id to it.label }
        val density=LocalDensity.current.density
        val confirmationText=graphPositions.assignmentConfirmation?.let { request ->
            assignmentConfirmationText(request,declaredGroups.map { it.id to it.title }.toMap()+request.expected.titles,
                nodeLabels[request.node] ?: request.node)
        }
        proof?.observe(layoutReady && !initialFitPending, (context?.target as? GraphTarget.Node)?.id,
            selected.takeIf { detail }, positions["owner"]?.let { owner ->
                val topLeft = owner * (density * zoom) + pan
                androidx.compose.ui.geometry.Rect(topLeft,
                    androidx.compose.ui.geometry.Size(180f * density * zoom, 66f * density * zoom))
            }, contextGroup = (context?.target as? GraphTarget.Group)?.id,
            expectedTargets = positions.mapValues { (_, point) ->
                val topLeft = point * (density * zoom) + pan
                androidx.compose.ui.geometry.Rect(topLeft, androidx.compose.ui.geometry.Size(180f*density*zoom,66f*density*zoom))
            }.mapKeys { (id, _) -> "node:$id" } + regions.associate { region ->
                "group:${region.group.id}" to androidx.compose.ui.geometry.Rect(
                    Offset(region.x,region.y)*(density*zoom)+pan,
                    androidx.compose.ui.geometry.Size(region.width*density*zoom,region.height*density*zoom))
            }, acceptedLayout = GraphLayout(layoutStore.viewId, graphPositions.positions,
                graphPositions.memberships, graphPositions.groupBounds, graphPositions.groupTitles),
            groupCounts = regions.associate { it.group.id to it.group.nodeIds.size }, assignmentTrace=assignmentTrace, density=density, confirmation=graphPositions.assignmentConfirmation, assignmentProblem=graphPositions.assignmentProblem, confirmationText=confirmationText, feedbackText=feedbackText,
            connections=connections, connectionReloads=connectionReloads, connectionReloadProblem=reloadState.problem, layoutWriteAttempts=layoutWriteAttempts, graphClicks=graphClicks, contextOpen=context!=null,
            titleToken=titleOwner.value.active, nodeTitles=preview.nodes.associate { it.id to it.title },
            titleBuffer=titleBuffer.takeIf { titleOwner.value.active != null }, titleError=titleError,
            groupTitles=graphPositions.groupTitles, pendingGroupTitle=graphPositions.pendingGroupTitle,
            creationName=groupName.takeIf { groupEditor },creationIntent=if(groupEditor) (context?.target as? GraphTarget.Node)?.let { target ->
                nodeCreationIntent(nodeLabels.getValue(target.id),
                    (graphPositions.memberships[target.id] as? LayoutMembership.Group)?.id,
                    declaredGroups.associate { it.id to it.title }+graphPositions.groupTitles)
            } else null)
        fun fitBounds(bounds: GraphBounds) {
            zoom=min(viewport.width/(bounds.width*density),viewport.height/(bounds.height*density)).coerceIn(.05f,1.3f)
            pan=Offset(-bounds.x*zoom*density,-bounds.y*zoom*density)
        }
        fun fit() {
            val minX=min(positions.values.minOf { it.x }-28f, (regions.minOfOrNull { it.x } ?: positions.values.minOf { it.x })-12f)
            val minY=min(positions.values.minOf { it.y }-28f, (regions.minOfOrNull { it.y } ?: positions.values.minOf { it.y })-12f)
            val width=max(positions.values.maxOf { it.x }+280f, (regions.maxOfOrNull { it.x+it.width } ?: positions.values.maxOf { it.x })+12f)-minX
            val height=max(positions.values.maxOf { it.y }+160f, (regions.maxOfOrNull { it.y+it.height } ?: positions.values.maxOf { it.y })+12f)-minY
            fitBounds(GraphBounds(minX,minY,width,height))
        }
        fun liveVisibleGroupIds(): Set<String> = projectGroupRegions(
            activeLayoutGroups(declaredGroups, graphPositions.memberships, graphPositions.groupTitles),
            graphPositions.positions, graphPositions.groupBounds).map { it.group.id }.toSet()
        fun select(target: GraphTarget) {
            val current = visibleGroupContext(target, liveVisibleGroupIds())
            selected=(current as? GraphTarget.Node)?.id
            groupSelection=(current as? GraphTarget.Group)?.id
            edgeSelection=(current as? GraphTarget.Edge)?.id
        }
        fun Modifier.graphFocus(target: GraphTarget,label: String): Modifier =
            semantics { contentDescription=label }
                .onFocusChanged { if(it.isFocused) select(target) }.focusable()
        val textMeasurer=rememberTextMeasurer()
        val routes=preview.edges.associate { it.id to route(it,positions) }
        val paintedNodes=preview.nodes.sortedBy { it.id==nodeDrag?.id }
        val baseScene=GraphHitScene(
            paintedNodes.associate { node -> positions.getValue(node.id).let { node.id to GraphBounds(it.x,it.y,180f,66f) } },
            regions.associate { it.group.id to GraphBounds(it.x,it.y,it.width,it.height) },
            routes.mapValues { (_,r) -> r.points.map { LayoutPoint(it.x,it.y) } },
            routes.mapValues { (id,r) ->
                val size=textMeasurer.measure(preview.edges.first { it.id==id }.label,
                    TextStyle(fontSize=11.sp,lineHeight=15.sp)).size
                GraphBounds(r.label.x-28f,r.label.y-9f,size.width/density+6f,size.height/density+6f)
            },
        )
        // Accepted draft geometry participates in picking; the transient preview never does.
        val draftRoutes=connections.drafts.mapNotNull { draft ->
            val a=endpointBounds(draft.source,baseScene)
            val b=endpointBounds(draft.target,baseScene)
            if(a==null || b==null) null else "connection:${draft.id}" to draftConnectionRoute(a,b,baseScene.nodes.values.toList())
        }.toMap()
        val draftLabels=linkedMapOf<String,GraphBounds>()
        val draftCaptions=linkedMapOf<String,DraftCaptionGeometry>()
        val draftLabelOwners=linkedMapOf<String,String>()
        draftRoutes.forEach { (id,route) ->
            val draft=connections.drafts.first { "connection:${it.id}"==id }
            val text=(draft.caption as? ConnectionCaption.Text)?.value.orEmpty()
            val size=textMeasurer.measure(text,TextStyle(fontSize=(12f/zoom).sp)).size
            val geometry=draftCaptionGeometry(draft.caption,route,size.width/density,size.height/density,
                baseScene.nodes.values.toList()+baseScene.labels.values+draftLabels.values,zoom)
            draftCaptions[id]=geometry
            geometry.label?.let { draftLabels[id]=it }
            geometry.anchor?.let {
                draftLabels["$id:anchor"]=it
                draftLabelOwners["$id:anchor"]=id
            }
        }
        val scene=baseScene.copy(
            edges=baseScene.edges+draftRoutes.mapValues { (_,route) -> listOf(route.first,route.second) },
            labels=draftLabels+baseScene.labels,
            labelOwners=baseScene.labelOwners+draftLabelOwners,
        )
        SideEffect { proof?.connectionScene=scene }
        fun hit(point: Offset): GraphTarget {
            val world=(point-pan)/(density*zoom)
            return graphTargetAt(scene,LayoutPoint(world.x,world.y),7f/(density*zoom))
        }
        fun worldPoint(point: Offset): LayoutPoint = ((point-pan)/(density*zoom)).let { LayoutPoint(it.x,it.y) }
        val assignmentBusy=graphPositions.pendingAssignment!=null
        val creationBusy=graphPositions.pendingGroupCreation!=null
        fun submitAssignment(menu: GraphContext, node: String, target: String) {
            if (!assignmentMenuAdmitted(menu, context, menu.target, liveVisibleGroupIds())) return
            val expected=assignmentExpected ?: return
            if (!graphEditingAllowed(reloadState) || !layoutReady || closing || assignmentBusy || creationBusy) return
            dispatchPosition(GraphPositionAction.Assign(node,target,java.util.UUID.randomUUID().toString(),expected))
            dismissContext()
            focusRequester.requestFocus()
        }
        fun requestReload() {
            if (!hostLifetime.valid) return
            val admission = when {
                !layoutReady -> GraphReloadAdmission.NotReady
                closing -> GraphReloadAdmission.Closing
                graphPositions.pendingAssignment != null -> GraphReloadAdmission.Assignment
                graphPositions.pendingDetaches.isNotEmpty() -> GraphReloadAdmission.PendingDetach
                graphPositions.assignmentConfirmation!=null -> GraphReloadAdmission.AssignmentConfirmation
                graphPositions.pendingGroupCreation != null -> GraphReloadAdmission.GroupCreation
                pointerPressed || connections.gesture!=null || areaGesture || origins.isNotEmpty() -> GraphReloadAdmission.Gesture
                context!=null || groupEditor || titleOwner.value.active != null -> GraphReloadAdmission.Context
                pendingLayoutWrites>0 || graphPositions.pendingGroupTitle?.uncertain == false -> GraphReloadAdmission.LayoutSave
                else -> GraphReloadAdmission.Ready
            }
            val admitted=reloadFlow.evolve(reloadState,GraphReloadAction.Request(++reloadSerial,admission))
            reloadState=admitted.state
            admitted.commands.forEach { command ->
                if(command is GraphReloadCommand.Read) {
                    val uncertain = graphPositions.pendingGroupTitle?.takeIf { it.uncertain }
                    if (uncertain != null) {
                        if (!enqueueGraphLayout(pendingDrops, GraphPositionCommand.RecoverGroupTitle(command.id, uncertain.intent)) { pendingLayoutWrites += it }) {
                            finishReload(command.id, GraphReloadCompletion.Failure)
                        }
                    } else connectionReloadRequest=command.id
                    gestureEpoch++
                }
            }
        }
        SideEffect {
            renameAdmission.available = {
                titleEnabled && hostLifetime.valid && layoutReady && !closing && graphEditingAllowed(reloadState) &&
                    pendingLayoutWrites == 0 && !graphPositions.groupTitleBusy() &&
                    graphPositions.pendingAssignment == null && graphPositions.pendingGroupCreation == null &&
                    graphPositions.pendingDetaches.isEmpty() && graphPositions.assignmentConfirmation == null &&
                    !pointerPressed && connections.gesture == null && !areaGesture && origins.isEmpty() &&
                    !assignmentChoices && !groupEditor && !captionEditing && context == null &&
                    titleOwner.value.active == null && titleOwner.value.sourceFailure == null &&
                    titleOwner.value.publication.failure == null
            }
            groupTitleEntry?.submit = ::dispatchPosition
            groupTitleEntry?.requestReload = ::requestReload
        }
        fun titleAdmission(): Boolean = titleEnabled && layoutReady && !closing && graphEditingAllowed(reloadState) &&
            !graphPositions.groupTitleBusy() && !assignmentBusy && !creationBusy && graphPositions.pendingDetaches.isEmpty() &&
            graphPositions.assignmentConfirmation == null && !pointerPressed && connections.gesture == null &&
            !areaGesture && origins.isEmpty() && !assignmentChoices && !groupEditor && !captionEditing
        maintainTitleAdmission(titleOwner, titleAdmission())
        val connectionScope=layoutStore.viewId
        val connectionEnabled=connectionInputEnabled(proof?.connectionMode)
        val connectionAvailable=titleOwner.value.active == null && graphEditingAllowed(reloadState) && layoutReady && !closing && !assignmentBusy && !creationBusy &&
            graphPositions.pendingDetaches.isEmpty() && graphPositions.assignmentConfirmation==null
        val pressGesture by rememberUpdatedState<(Offset,Boolean)->Unit>({ point,secondary ->
            pointerPressed=true
            pressedWorld=worldPoint(point)
            pressedTarget=hit(point)
            pressedEndpoint=if(connectionEnabled && secondary) connectionTarget(connectionScope,
                graphHitsAt(scene,pressedWorld,7f/(density*zoom)).firstOrNull()) else null
        })
        val areaNodes=areaNodeIds(areaSelection,scene.nodes)
        val startGesture by rememberUpdatedState<(Offset,Boolean)->Boolean>(start@{ point,secondary ->
            if (graphPositions.groupTitleBusy() || titleOwner.value.active != null || !graphEditingAllowed(reloadState) || assignmentBusy || creationBusy || closing || !layoutReady) return@start false
            dismissContext()
            focusRequester.requestFocus()
            val target=if(secondary && connectionEnabled) pressedTarget else hit(point)
            connectionToken=null
            if(target is GraphTarget.Edge && target.id !in routes) return@start false
            if(secondary && connectionEnabled && pressedEndpoint!=null) {
                origins=emptyMap()
                groupOrigins=emptyMap()
                nodeDrag=null
                areaGesture=false
                val token=++connectionSerial
                dispatchConnection(ConnectionAction.Begin(token,pressedEndpoint!!,pressedWorld,scene,connectionScope,connectionAvailable))
                connectionToken=token.takeIf { connections.gesture?.id==it }
                return@start connectionToken!=null
            }
            areaGesture=secondary && target==GraphTarget.Background
            if(secondary) {
                nodeDrag=null
                groupOrigins=emptyMap()
                if(areaGesture) {
                    select(GraphTarget.Background)
                    dispatchArea(AreaAction.Begin(worldPoint(point)))
                    if(System.getenv("BREED_GRAPH_TRACE")=="1") println("Graph area started")
                }
                areaGesture
            } else {
                dragTarget=target
                if(System.getenv("BREED_GRAPH_TRACE")=="1") println("Graph drag: $dragTarget")
                select(dragTarget)
                origins=dragOrigins(dragTarget,graphPositions)
                nodeDrag=(target as? GraphTarget.Node)?.let { captureNodeDrag(it.id,graphPositions,scene.nodes.getValue(it.id)) }
                groupOrigins=(target as? GraphTarget.Group)?.let { group ->
                    graphPositions.groupBounds[group.id]?.let { mapOf(group.id to it) }
                } ?: emptyMap()
                panOrigin=pan
                true
            }
        })
        val moveGesture by rememberUpdatedState<(Offset)->Unit>(move@{ delta ->
            connectionToken?.let { token ->
                if(!connectionAvailable) dispatchConnection(ConnectionAction.Cancel(token))
                else dispatchConnection(ConnectionAction.Move(token,LayoutPoint(
                    pressedWorld.x+delta.x/(density*zoom),pressedWorld.y+delta.y/(density*zoom))))
                return@move
            }
            if (graphPositions.groupTitleBusy() || titleOwner.value.active != null || !graphEditingAllowed(reloadState) || assignmentBusy || creationBusy || closing || !layoutReady) return@move
            val selection=areaSelection
            if(areaGesture) {
                if(selection is AreaSelection.Dragging) dispatchArea(AreaAction.Extend(
                    LayoutPoint(selection.anchor.x+delta.x/(density*zoom),selection.anchor.y+delta.y/(density*zoom))))
            } else when(dragTarget) {
                GraphTarget.Background -> pan=panOrigin+delta
                is GraphTarget.Node, is GraphTarget.Group ->
                    dispatchPosition(GraphPositionAction.Translate(origins,LayoutPoint(delta.x/(density*zoom),delta.y/(density*zoom)),groupOrigins))
                is GraphTarget.Edge, GraphTarget.Area -> Unit
            }
        })
        val commitGesture by rememberUpdatedState<()->Unit>(commit@{
            connectionToken?.let { token ->
                val finalPoint=connections.gesture?.takeIf { it.id==token }?.current
                if(finalPoint!=null) dispatchConnection(ConnectionAction.Release(token,"draft-$token",finalPoint,
                    scene,connectionScope,connectionAvailable,7f/(density*zoom)))
                else dispatchConnection(ConnectionAction.Cancel(token))
                connectionToken=null
                return@commit
            }
            if (graphPositions.groupTitleBusy() || titleOwner.value.active != null || !graphEditingAllowed(reloadState) || assignmentBusy || creationBusy || closing || !layoutReady) return@commit
            if(areaGesture) {
                val end=(areaSelection as? AreaSelection.Dragging)?.current
                dispatchArea(AreaAction.Finish(scene.nodes))
                val ready=areaSelection as? AreaSelection.Ready
                if(ready!=null && end!=null) {
                    val point=Offset(end.x,end.y)*(density*zoom)+pan
                    context=GraphContext(GraphTarget.Area,IntOffset(point.x.roundToInt(),point.y.roundToInt()))
                    if(System.getenv("BREED_GRAPH_TRACE")=="1") println("Graph area ready: ${ready.nodeIds.sorted()} bounds=${ready.bounds}")
                }
                areaGesture=false
            } else if(origins.isNotEmpty()) {
                val drag=nodeDrag
                if(drag!=null) dispatchPosition(GraphPositionAction.FinishNode(drag))
                else dispatchPosition(GraphPositionAction.DropSet(origins.keys))
                if(System.getenv("BREED_GRAPH_TRACE")=="1") println("Graph drop problem=${graphPositions.dropProblem}")
            }
            origins=emptyMap()
            groupOrigins=emptyMap()
            nodeDrag=null
        })
        val cancelGesture by rememberUpdatedState<()->Unit>(cancel@{
            connectionToken?.let { token ->
                dispatchConnection(ConnectionAction.Cancel(token))
                connectionToken=null
                return@cancel
            }
            if(areaGesture) {
                dismissContext()
                areaGesture=false
            } else {
                if(origins.isNotEmpty()) dispatchPosition(GraphPositionAction.Translate(origins,LayoutPoint(0f,0f),groupOrigins))
                if(dragTarget==GraphTarget.Background) pan=panOrigin
            }
            origins=emptyMap()
            groupOrigins=emptyMap()
            nodeDrag=null
        })
        val clickGesture by rememberUpdatedState<(Offset,Boolean)->Unit>(click@{ point,secondary ->
            graphClicks++
            if (graphPositions.groupTitleBusy() || titleOwner.value.active != null || !graphEditingAllowed(reloadState) || assignmentBusy || creationBusy || closing || !layoutReady) return@click
            dismissContext()
            focusRequester.requestFocus()
            val target=hit(point)
            val draft=(target as? GraphTarget.Edge)?.let { edge ->
                connections.drafts.firstOrNull { "connection:${it.id}"==edge.id }
            }
            if(draft!=null) {
                if(secondary && connectionEnabled && connectionAvailable)
                    context=GraphContext(target,IntOffset(point.x.roundToInt(),point.y.roundToInt()))
                return@click
            }
            if(target is GraphTarget.Edge && target.id !in routes) return@click
            if(System.getenv("BREED_GRAPH_TRACE")=="1") println("Graph click secondary=$secondary target=$target")
            select(target)
            context=if(secondary) GraphContext(target,IntOffset(point.x.roundToInt(),point.y.roundToInt())) else null
        })
        LaunchedEffect(graphPositions.pendingGroupCreation,graphPositions.groupTitles,graphPositions.groupCreationProblem) {
            val id=awaitingGroupId
            if(id!=null && graphPositions.pendingGroupCreation==null) {
                if(id in graphPositions.groupTitles) {
                    select(GraphTarget.Group(id))
                    dismissContext()
                    focusRequester.requestFocus()
                }
                awaitingGroupId=null
            }
        }
        LaunchedEffect(connectionAvailable,scene.nodes.keys,scene.groups.keys) {
            if(!connectionAvailable && (context?.target as? GraphTarget.Edge)?.id?.let { it in draftRoutes }==true) dismissContext()
            connections.gesture?.let { gesture ->
                if(!connectionAvailable || endpointBounds(gesture.source,scene)==null)
                    dispatchConnection(ConnectionAction.Cancel(gesture.id))
            }
        }
        val readyForInitialFit=layoutReady
        val initialViewport=viewport
        LaunchedEffect(readyForInitialFit,initialViewport) {
            if (readyForInitialFit && initialViewport.width > 0 && initialViewport.height > 0 && initialFitPending) {
                fit()
                if(System.getenv("BREED_GRAPH_TRACE")=="1") println("Graph initial fit viewport=$initialViewport owner=${positions["owner"]} zoom=$zoom pan=$pan")
                initialFitPending = false
                // One initial request per mounted proof host, including a fresh reload.
                // Subsequent layout/viewport changes cannot take focus back from the user.
                if (proof != null && !proof.graphHasFocus) focusRequester.requestFocus()
            }
        }
        fun groupTitleEnvironment() = GroupTitleEnvironment(layoutStore.viewId,
            declaredGroups.map { it.id }.toSet(), regions.map { it.group.id }.toSet())
        titleOwner.value.active?.let { token ->
            val groupTarget = token.target as? TitleTarget.Group
            fun editorAvailable(): Boolean = if (groupTarget == null) titleAdmission() else
                groupTitleAvailable(titleOwner.value, token, graphPositions, groupTitleEnvironment(),
                    titleAdmission() && pendingLayoutWrites == 0)
            val fieldFocus = remember(token) { FocusRequester() }
            fun dismissTitle() {
                if (titleOwner.value.active != token) return
                titleOwner.value = cancelTitle(titleOwner.value)
                titleError = null
                focusRequester.requestFocus()
            }
            Dialog(onDismissRequest = ::dismissTitle, properties = DialogProperties()) {
                Column(Modifier.widthIn(max=400.dp).fillMaxWidth().background(card.surface,RoundedCornerShape(12.dp))
                    .border(1.dp,card.secondary,RoundedCornerShape(12.dp)).padding(20.dp)
                    .onPreviewKeyEvent { event ->
                        if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) { dismissTitle(); true } else false
                    }, verticalArrangement=Arrangement.spacedBy(12.dp)) {
                    DraftText(if (groupTarget == null) "Titel bearbeiten" else "Gruppentitel bearbeiten",card.text,18,true)
                    if (groupTarget != null) DraftText("Wird lokal im Layout gespeichert.",card.secondary,12)
                    DraftText("Titel",card.secondary,12)
                    BasicTextField(titleBuffer,{ text ->
                        titleFieldCallback(titleOwner, token, ::syncTitleSource, ::editorAvailable) { titleBuffer=text; titleError=null }
                    },
                        Modifier.fillMaxWidth().border(1.dp,card.secondary,RoundedCornerShape(6.dp)).padding(10.dp)
                            .then(proof?.measured("title:field") ?: Modifier).focusRequester(fieldFocus)
                            .semantics { contentDescription=if (groupTarget == null) "Knotentitel" else "Gruppentitel" },
                        textStyle=TextStyle(color=card.text,fontSize=14.sp),singleLine=true)
                    titleError?.let { DraftText(it,errorInk,13,modifier=Modifier.semantics { contentDescription=it }) }
                    Row(horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        DraftAction("Apply",card.text,card.accentSurface,proof?.measured("title:apply") ?: Modifier) {
                            if (groupTarget != null) {
                                groupTitleApplyCallback(titleOwner, token, titleBuffer, { graphPositions },
                                    ::groupTitleEnvironment, ::syncTitleSource,
                                    { titleAdmission() && pendingLayoutWrites == 0 }) { result ->
                                    when (result) {
                                        is GroupTitleDecision.Accepted -> {
                                            titleError=null
                                            dispatchPositionWithObservation(GraphPositionAction.RenameGroup(
                                                GroupTitleRequestId(java.util.UUID.randomUUID().toString()),
                                                result.change.target, result.change.title, groupTarget.context), true)
                                            focusRequester.requestFocus()
                                        }
                                        GroupTitleDecision.Unchanged -> { titleError=null; focusRequester.requestFocus() }
                                        is GroupTitleDecision.Rejected -> {
                                            titleError="1–120 Zeichen; keine Zeilenumbrüche oder Steuerzeichen."
                                            fieldFocus.requestFocus()
                                        }
                                    }
                                }
                            } else titleApplyCallback(titleOwner, token, titleBuffer, titleScope,
                                ::syncTitleSource, ::titleAdmission, { focusRequester.requestFocus() }) { result ->
                                when(result.outcome) {
                                    TitleOutcome.Accepted, TitleOutcome.Unchanged -> { titleError=null; focusRequester.requestFocus() }
                                    TitleOutcome.InvalidTitle -> { titleError="1–120 Zeichen; keine Zeilenumbrüche oder Steuerzeichen."; fieldFocus.requestFocus() }
                                    else -> { titleError="Titel kann nicht übernommen werden: ${result.outcome}" }
                                }
                            }
                        }
                        DraftAction("Cancel",card.text,card.surface,proof?.measured("title:cancel") ?: Modifier,action=::dismissTitle)
                    }
                }
                LaunchedEffect(token) { fieldFocus.requestFocus() }
            }
        }
        Column(Modifier.fillMaxSize().focusRequester(focusRequester).onFocusChanged { proof?.graphHasFocus = it.hasFocus }.onPreviewKeyEvent {
            if (graphPositions.groupTitleBusy() || titleOwner.value.active != null || !graphEditingAllowed(reloadState) || assignmentBusy || creationBusy || closing || !layoutReady) true
            else if(it.type==KeyEventType.KeyDown && it.key==Key.Escape) {
                connections.gesture?.let { dispatchConnection(ConnectionAction.Cancel(it.id)) }
                dismissContext()
                gestureEpoch++
                focusRequester.requestFocus()
                true
            } else if(it.type==KeyEventType.KeyDown && it.key==Key.Enter && selected!=null) {
                detail=true
                true
            } else if(it.type==KeyEventType.KeyDown && it.key==Key.F10 && it.isShiftPressed) {
                val target=selected?.let { GraphTarget.Node(it) }
                    ?: groupSelection?.let { GraphTarget.Group(it) }
                    ?: edgeSelection?.let { GraphTarget.Edge(it) } ?: GraphTarget.Background
                val menuTarget=visibleGroupContext(target, regions.map { it.group.id }.toSet())
                val world=when(menuTarget) {
                    is GraphTarget.Node -> positions.getValue(menuTarget.id)+Offset(90f,33f)
                    is GraphTarget.Group -> regions.firstOrNull { it.group.id==menuTarget.id }?.let { Offset(it.x+it.width/2,it.y+it.height/2) }
                    is GraphTarget.Edge -> routes.getValue(menuTarget.id).label
                    GraphTarget.Area, GraphTarget.Background -> null
                }
                val point=world?.let { it*(density*zoom)+pan } ?: Offset(viewport.width/2f,viewport.height/2f)
                context=GraphContext(menuTarget,IntOffset(point.x.roundToInt(),point.y.roundToInt()))
                true
            } else false
        }.focusable().background(palette.background).padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            BoxWithConstraints(Modifier.fillMaxWidth().then(proof?.measured("header") ?: Modifier)) {
                val heading: @Composable () -> Unit = {
                    Column(Modifier.then(proof?.measured("header:title") ?: Modifier), verticalArrangement=Arrangement.spacedBy(4.dp)) {
                        DraftText(if(proof?.connectionFixture != null) "Bewässerung · Galerie" else "Mission · Prozessgraph",card.text,24,true)
                        DraftText(if(proof?.connectionFixture != null) "Isolierter Entwurf · Wassertank und Farn · keine Mission" else "Synthetischer Entwurf · 12 Knoten · Rollen, MCPs, Services und Ressourcen",card.secondary,13)
                    }
                }
                val status: @Composable () -> Unit = {
                    DraftText(if(proof?.connectionFixture != null) proof.connectionScope else "INITIAL_GATE · Revision 1",card.secondary,13,
                        modifier=Modifier.then(proof?.measured("header:status") ?: Modifier))
                }
                if (maxWidth < 640.dp) Column(verticalArrangement=Arrangement.spacedBy(4.dp)) {
                    heading()
                    status()
                } else Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                    heading()
                    status()
                }
            }
            if(detail && selected != null) {
                DraftAction("← Zurück zum Graphen",card.text,card.surface) { detail=false }
                val node=preview.nodes.first { it.id==selected }
                Box(Modifier.widthIn(max=680.dp).then(proof?.measured("detail:$selected") ?: Modifier)) {
                    MissionStatusCard(LocalMission("UI preview",FilePath.of("synthetic"),Phase.INITIAL_GATE,1,""),
                        MissionStatusCard(node.title,node.status,card.text,card.accentSurface,node.kind.label,
                            "Komponente der synthetischen Prozessprojektion.","Details",
                            "ID ${node.id}\nTyp ${node.kind.label}\nStatus ${node.status}"),card)
                }
            } else {
                BoxWithConstraints(Modifier.fillMaxWidth()) {
                    val compactToolbar = maxWidth < 640.dp
                    val edge=edgeSelection?.let { id -> preview.edges.first { it.id==id } }
                    val membership = graphPositions.memberships[selected]
                    val groupLabel = when (membership) {
                        LayoutMembership.Free -> "Ohne Gruppe"
                        is LayoutMembership.Group -> groups.firstOrNull { it.id == membership.id }?.title ?: "Gruppe nicht verfügbar"
                        null -> "Gruppenzuordnung fehlt"
                    }
                    val selection: @Composable RowScope.() -> Unit = {
                    DraftText(edge?.let { "${it.from} → ${it.to} · ${it.label}" }
                        ?: selected?.let { "${preview.nodes.first { node -> node.id == it }.title} · $groupLabel" }
                        ?: groupSelection?.let { id -> "${groups.firstOrNull { it.id==id }?.title ?: "Gruppe nicht verfügbar"} · Gruppe" }
                        ?: "Zeichenfläche", card.secondary, 13, modifier=(if (compactToolbar) Modifier.weight(1f) else Modifier).then(proof?.measured("toolbar:status") ?: Modifier))
                    }
                    val controls: @Composable RowScope.() -> Unit = {
                        if(connectionEnabled) {
                        DraftAction("Reset",card.text,card.surface,Modifier.then(proof?.measured("connection:reset") ?: Modifier),enabled=graphEditingAllowed(reloadState) && !graphPositions.groupTitleBusy()) {
                            if(graphPositions.groupTitleBusy() || !graphEditingAllowed(reloadState)) return@DraftAction
                            titleOwner.value = resetTitles(titleOwner.value, titleScope)
                            dismissContext()
                            dispatchConnection(ConnectionAction.Reset)
                            gestureEpoch++
                        }
                        }
                        if (hostReloadVisible(connectionEnabled, titleEnabled)) {
                        DraftAction("Reload",card.text,card.surface,Modifier.then(proof?.measured("connection:reload") ?: Modifier),enabled=connectionAvailable && hostLifetime.valid && pendingLayoutWrites == 0 && graphPositions.pendingGroupTitle?.uncertain != false) {
                            requestReload()
                        }
                    }
                        DraftAction("−",card.text,card.surface,enabled=graphEditingAllowed(reloadState) && !assignmentBusy && !closing) { zoom=(zoom/1.2f).coerceAtLeast(.05f) }
                        DraftAction("+",card.text,card.surface,enabled=graphEditingAllowed(reloadState) && !assignmentBusy && !closing) { zoom=(zoom*1.2f).coerceAtMost(2f) }
                        DraftAction("Einpassen",card.text,card.surface,enabled=graphEditingAllowed(reloadState) && !assignmentBusy && !closing) { fit() }
                    }
                    if (compactToolbar) Column(verticalArrangement=Arrangement.spacedBy(6.dp)) {
                        Row(Modifier.then(proof?.measured("toolbar:controls") ?: Modifier), horizontalArrangement=Arrangement.spacedBy(8.dp), content=controls)
                        Row(Modifier.fillMaxWidth(), content=selection)
                    } else Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                        Row(Modifier.then(proof?.measured("toolbar:controls") ?: Modifier), horizontalArrangement=Arrangement.spacedBy(8.dp), content=controls)
                        Spacer(Modifier.weight(1f))
                        selection()
                    }
                }
                if(connectionEnabled) Column(Modifier.fillMaxWidth().height(88.dp)) {
                    DraftText(reloadState.problem ?: proof?.connectionGuidance.orEmpty(),
                        if(reloadState.problem!=null) errorInk else card.text,13)
                    DraftText("◇ Entwurf: ${connections.drafts.size} · Schreibversuche $layoutWriteAttempts · Menüs $graphClicks · Reload $connectionReloads",card.secondary,12)
                }
                Box(Modifier.fillMaxWidth().weight(1f).background(card.surface,RoundedCornerShape(12.dp))
                    .then(proof?.measured("viewport") ?: Modifier)
                    .border(1.dp,card.border,RoundedCornerShape(12.dp)).clipToBounds().onSizeChanged { viewport=it }
                    .pointerInput(Unit) {
                        try {
                            awaitPointerEventScope {
                                while(true) {
                                    val event=awaitPointerEvent(PointerEventPass.Initial)
                                    captionPointer=if(event.type==PointerEventType.Exit) null
                                        else event.changes.firstOrNull()?.position
                                }
                            }
                        } finally { captionPointer=null }
                    }
                    .pointerInput(gestureEpoch,reloadState.pending,layoutReady,closing,graphPositions.pendingGroupCreation!=null,assignmentBusy) {
                        if(graphEditingAllowed(reloadState) && layoutReady && !closing && graphPositions.pendingGroupCreation==null && !assignmentBusy) detectGraphGestures(
                            { point, secondary -> startGesture(point,secondary) }, { moveGesture(it) }, { commitGesture() },
                            { cancelGesture() }, { point, secondary -> clickGesture(point,secondary) },
                            { point, secondary -> pressGesture(point,secondary) },
                            { pointerPressed=false },
                        )
                    }) {
                    val boardOrigin = Offset(min(0f, positions.values.minOf { it.x } - 24f),
                        min(0f, positions.values.minOf { it.y } - 24f))
                    val boardWidth = max(1240f, positions.values.maxOf { it.x } - boardOrigin.x + 280f)
                    val boardHeight = max(760f, positions.values.maxOf { it.y } - boardOrigin.y + 160f)
                    if (!layoutReady) {
                        DraftText("Ausgangslayout wird berechnet …", card.secondary, 14,
                            modifier = Modifier.padding(20.dp))
                    } // Measure logical world geometry independently of the viewport, then transform.
                    // Top-start placement keeps pan/hit coordinates stable; the viewport owns clipping.
                    else Box(Modifier.wrapContentSize(Alignment.TopStart, unbounded=true)
                        .size(boardWidth.dp,boardHeight.dp).graphicsLayer {
                        scaleX=zoom;scaleY=zoom;translationX=pan.x+boardOrigin.x*density*zoom;translationY=pan.y+boardOrigin.y*density*zoom;transformOrigin=TransformOrigin(0f,0f)
                    }) {
                        regions.forEach { region ->
                            key(region.group.id) {
                                val shape = RoundedCornerShape(14.dp)
                                val invalid=boundaryProblem!=null && (nodeDrag?.limit as? NodeDragLimit.Group)?.id==region.group.id
                                Column(Modifier.graphFocus(GraphTarget.Group(region.group.id),region.group.title)
                                    .offset((region.x-boardOrigin.x).dp, (region.y-boardOrigin.y).dp)
                                    .size(region.width.dp, region.height.dp)
                                    .then(proof?.measured("group:${region.group.id}") ?: Modifier)
                                    .background(palette.background, shape).border(if(invalid || groupSelection==region.group.id)2.dp else 1.dp, when {
                                        invalid -> errorInk
                                        groupSelection==region.group.id -> Color(0xFF3C78B8)
                                        else -> card.border
                                    }, shape).padding(12.dp)) {
                                    DraftText("${region.group.title} · ${region.group.nodeIds.size}", card.secondary, 14, true)
                                }
                            }
                        }
                        Canvas(Modifier.matchParentSize()) {
                            for(edge in preview.edges) {
                                val points=routes.getValue(edge.id).points.map { (it-boardOrigin)*density }
                                val ink=if(edge.id==edgeSelection) Color(0xFF3C78B8) else card.secondary
                                val path=Path().apply { moveTo(points.first().x,points.first().y);points.drop(1).forEach { lineTo(it.x,it.y) } }
                                drawPath(path,ink,style=Stroke(if(edge.id==edgeSelection)3.dp.toPx() else 1.5.dp.toPx(),
                                    pathEffect=if(edge.pending)PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(),5.dp.toPx())) else null))
                                val end=points.last();val before=points[points.lastIndex-1]
                                val angle=atan2(end.y-before.y,end.x-before.x);val r=7.dp.toPx()
                                val arrow=Path().apply {
                                    moveTo(end.x,end.y)
                                    lineTo(end.x-r*cos(angle-.5f),end.y-r*sin(angle-.5f))
                                    lineTo(end.x-r*cos(angle+.5f),end.y-r*sin(angle+.5f));close()
                                }
                                drawPath(arrow,ink)
                            }
                        }
                        if(connectionEnabled) ConnectionOverlay(connections,scene,connectionScope,connectionAvailable,
                            ConnectionCue.OUTLINE,-boardOrigin*density,density,1f,card.secondary,drawingAccent=if(dark) Color(0xFFFF86DD) else Color(0xFF94006F),
                            tolerance=7f/(density*zoom), names=nodeLabels.mapKeys { "node:${it.key}" }+
                                groups.associate { "group:${it.id}" to it.title },presentationZoom=zoom,labelSurface=card.surface,resolvedRoutes=draftRoutes,captions=draftCaptions,
                            captionVariant=labelVariant,hoveredCaption=hoveredDraftCaption(scene,connections.drafts,captionPointer?.let(::worldPoint)))
                        for(edge in preview.edges) {
                            val label=routes.getValue(edge.id).label-boardOrigin
                            DraftText(edge.label,card.secondary,11,modifier=Modifier.graphFocus(GraphTarget.Edge(edge.id),"Verbindung: ${edge.label}").offset(label.x.dp-28.dp,label.y.dp-9.dp)
                                .background(card.surface,RoundedCornerShape(4.dp)).padding(3.dp))
                        }
                        for(node in paintedNodes) {
                            key(node.id) {
                                val xy=positions.getValue(node.id)-boardOrigin
                                val interaction=remember(node.id) { MutableInteractionSource() }
                                val hovered by interaction.collectIsHoveredAsState()
                                val active=node.id=="owner"
                                val fill=when {
                                    active -> if(dark)Color(0xFF493018)else Color(0xFFFFE7C7)
                                    node.id=="review" -> if(dark)Color(0xFF23372D)else Color(0xFFE8EFEA)
                                    else -> palette.background
                                }
                                val invalid=boundaryProblem!=null && nodeDrag?.id==node.id
                                Column(Modifier.graphFocus(GraphTarget.Node(node.id),"${node.title} · ${node.kind.label} · ${node.status}").offset(xy.x.dp,xy.y.dp).size(180.dp,66.dp)
                                    .then(proof?.measured("node:${node.id}") ?: Modifier).background(fill,RoundedCornerShape(10.dp))
                                    .border(if(invalid || selected==node.id || node.id in areaNodes)2.dp else 1.dp,when {
                                        invalid -> errorInk
                                        selected==node.id || node.id in areaNodes -> Color(0xFF3C78B8)
                                        else -> card.border
                                    },RoundedCornerShape(10.dp))
                                    .hoverable(interaction)
                                    .padding(10.dp),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                                    DraftText(node.title,card.text,14,true)
                                    DraftText("${node.kind.label} · ${if(active)"Deine Freigabe" else node.status}",card.secondary,11)
                                }
                                if (graphPositions.memberships[node.id] == LayoutMembership.Free) {
                                    DraftText("frei", card.text, 10, true,
                                        Modifier.offset((xy.x+146f).dp,(xy.y-8f).dp)
                                            .then(proof?.measured("free:${node.id}") ?: Modifier)
                                            .background(card.accentSurface,RoundedCornerShape(4.dp)).padding(3.dp))
                                }
                                if(hovered) DraftText(node.status,card.text,12,modifier=Modifier.offset(xy.x.dp,xy.y.dp-28.dp)
                                    .background(card.accentSurface,RoundedCornerShape(6.dp)).padding(5.dp))
                            }
                        }
                    }
                    proof?.connectionCursor?.let { cursor ->
                        Canvas(Modifier.matchParentSize()) {
                            val origin=proof.observation.bounds["viewport"]?.topLeft ?: Offset.Zero
                            val p=cursor-origin
                            drawCircle(card.surface,7.dp.toPx(),p)
                            drawCircle(card.text,4.dp.toPx(),p,style=Stroke(1.5.dp.toPx()))
                        }
                    }
                    areaBounds(areaSelection)?.let { bounds ->
                        Canvas(Modifier.matchParentSize()) {
                            val topLeft=Offset(bounds.x,bounds.y)*(density*zoom)+pan
                            val size=androidx.compose.ui.geometry.Size(bounds.width*density*zoom,bounds.height*density*zoom)
                            val ink=Color(0xFF3C78B8)
                            drawRect(ink.copy(alpha=.08f),topLeft,size)
                            drawRect(ink,topLeft,size,style=Stroke(2.dp.toPx(),pathEffect=PathEffect.dashPathEffect(floatArrayOf(6.dp.toPx(),4.dp.toPx()))))
                        }
                        val topLeft=Offset(bounds.x,bounds.y)*(density*zoom)+pan
                        val caption="${areaNodes.size} Knoten"
                        val captionSize=textMeasurer.measure(caption,
                            TextStyle(fontSize=12.sp,lineHeight=16.sp,fontWeight=FontWeight.SemiBold)).size
                        val labelX=topLeft.x.coerceIn(0f,max(0f,viewport.width-captionSize.width-8f*density))
                        val labelY=(topLeft.y-captionSize.height-8f*density)
                            .coerceIn(0f,max(0f,viewport.height-captionSize.height-8f*density))
                        DraftText(caption,card.text,12,true,Modifier
                            .offset { IntOffset(labelX.roundToInt(),labelY.roundToInt()) }
                            .background(card.accentSurface,RoundedCornerShape(4.dp)).padding(4.dp))
                    }
                    graphPositions.assignmentConfirmation?.let { request ->
                        Popup(alignment=Alignment.Center, onDismissRequest={
                            dispatchPosition(GraphPositionAction.CancelAssignment(request.requestId));focusRequester.requestFocus()
                        }, properties=PopupProperties(focusable=true)) {
                            Column(Modifier.widthIn(max=(viewport.width/density-16f).coerceAtLeast(1f).dp)
                                .heightIn(max=(viewport.height/density-16f).coerceAtLeast(1f).dp)
                                .verticalScroll(rememberScrollState()).background(card.surface,RoundedCornerShape(8.dp))
                                .border(1.dp,card.border,RoundedCornerShape(8.dp)).padding(12.dp)
                                .then(proof?.measured("confirmation:move") ?: Modifier), verticalArrangement=Arrangement.spacedBy(8.dp)) {
                                DraftText(requireNotNull(confirmationText),
                                    card.text,14,true,Modifier.then(proof?.measured("confirmation:names") ?: Modifier))
                                DraftAction("Verschieben",card.text,card.surface,proof?.measured("confirmation:accept") ?: Modifier) {
                                    dispatchPosition(GraphPositionAction.ConfirmAssignment(request.requestId));focusRequester.requestFocus()
                                }
                                DraftAction("Abbrechen",card.text,card.surface,proof?.measured("confirmation:cancel") ?: Modifier) {
                                    dispatchPosition(GraphPositionAction.CancelAssignment(request.requestId));focusRequester.requestFocus()
                                }
                            }
                        }
                    }
                    context?.takeIf { visibleGroupContext(it.target, liveVisibleGroupIds()) == it.target }?.let { menu ->
                        Popup(popupPositionProvider=object : PopupPositionProvider {
                            override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize,
                                layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset = IntOffset(
                                (anchorBounds.left+menu.position.x).coerceIn(0,max(0,windowSize.width-popupContentSize.width)),
                                (anchorBounds.top+menu.position.y).coerceIn(0,max(0,windowSize.height-popupContentSize.height)),
                            )
                        }, onDismissRequest={ dismissContext();focusRequester.requestFocus() },properties=PopupProperties(focusable=true)) {
                            @Composable fun GroupNameEditor(nodeIds: Set<String>, intent: String?, onCancel: () -> Unit) {
                                Column(Modifier.fillMaxWidth().then(proof?.measured("editor:create") ?: Modifier)) {
                                    val nameFocus=remember { FocusRequester() }
                                    val pending=graphPositions.pendingGroupCreation!=null
                                    val previousGroups=nodeIds.mapNotNull {
                                        (graphPositions.memberships[it] as? LayoutMembership.Group)?.id
                                    }.distinct().size
                                    fun create() {
                                        if(groupName.isNotBlank() && !pending && !closing) {
                                            val id="group-"+java.util.UUID.randomUUID().toString()
                                            awaitingGroupId=id
                                            dispatchPosition(GraphPositionAction.CreateGroup(id,groupName,nodeIds,
                                                java.util.UUID.randomUUID().toString()))
                                        }
                                    }
                                    DraftText("Neue Gruppe",card.secondary,12,true,Modifier.padding(10.dp))
                                    if (intent != null) DraftText(intent,card.text,12,true,
                                        Modifier.padding(10.dp).then(proof?.measured("editor:intent") ?: Modifier))
                                    DraftText("Name",card.secondary,12,modifier=Modifier.padding(horizontal=10.dp))
                                    BasicTextField(groupName,{ groupName=it },Modifier.fillMaxWidth().padding(8.dp)
                                        .then(proof?.measured("editor:name") ?: Modifier).focusRequester(nameFocus).semantics { contentDescription="Gruppenname" }
                                        .onPreviewKeyEvent {
                                            if(it.type==KeyEventType.KeyDown && it.key==Key.Enter) { create();true } else false
                                        }.border(1.dp,card.border,RoundedCornerShape(6.dp)).padding(8.dp),
                                        enabled=!pending,singleLine=true,textStyle=TextStyle(color=card.text,fontSize=14.sp))
                                    LaunchedEffect(Unit) { nameFocus.requestFocus() }
                                    DraftText("${nodeIds.size} Knoten · $previousGroups bisherige Gruppen",card.secondary,12,
                                        modifier=Modifier.padding(horizontal=10.dp,vertical=4.dp))
                                    if(previousGroups>0) DraftText("Ausgewählte Knoten wechseln in die neue Gruppe.",card.text,12,
                                        modifier=Modifier.padding(horizontal=10.dp,vertical=4.dp))
                                    val problem=graphPositions.groupCreationProblem
                                    if(problem!=null) DraftText(when(problem) {
                                        GroupCreationProblem.EMPTY_SELECTION -> "Keine Knoten ausgewählt."
                                        GroupCreationProblem.UNKNOWN_NODE -> "Auswahl nicht mehr verfügbar."
                                        GroupCreationProblem.INVALID_NAME -> "Bitte einen Namen eingeben."
                                        GroupCreationProblem.ID_CONFLICT -> "Gruppe bereits vorhanden. Bitte erneut versuchen."
                                        GroupCreationProblem.BUSY -> "Bitte laufende Speicherung abwarten."
                                        GroupCreationProblem.NO_LOCAL_SPACE -> "Kein freier Platz in der Nähe. Auswahl verschieben und erneut versuchen."
                                        GroupCreationProblem.INVALID_GEOMETRY -> "Ungültige Geometrie. Auswahl erneut laden."
                                        GroupCreationProblem.STORAGE_FAILURE -> "Gruppe nicht gespeichert. Bitte erneut versuchen."
                                    },errorInk,12,modifier=Modifier.padding(10.dp))
                                    if(pending) DraftText("Wird gespeichert …",card.secondary,13,modifier=Modifier.padding(12.dp))
                                    else {
                                        if(groupName.isNotBlank() && !closing) DraftAction("Hinzufügen",card.text,card.surface,proof?.measured("editor:accept") ?: Modifier) { create() }
                                        else DraftText("Hinzufügen",card.secondary,14,modifier=Modifier.padding(12.dp))
                                        DraftAction("Abbrechen",card.text,card.surface,proof?.measured("editor:cancel") ?: Modifier) { onCancel() }
                                    }
                                }
                            }
                            DraftContextPanes(assignmentChoices && !groupEditor,
                                (viewport.width/density-16f).coerceAtLeast(1f).dp,
                                (viewport.height/density-16f).coerceAtLeast(1f).dp,
                                card.surface,card.border,proof?.measured("popup:context") ?: Modifier,
                                choices={
                                    when(val target=menu.target) {
                                        is GraphTarget.Node -> {
                                            DraftText("Gruppe auswählen",card.secondary,12,true,Modifier.padding(8.dp))
                                            val names=(declaredGroups.map { it.id to it.title }.toMap()+graphPositions.groupTitles)
                                                .filterKeys { it in graphPositions.groupBounds && graphPositions.memberships[target.id] != LayoutMembership.Group(it) }.toList()
                                            val choices=assignmentMenuChoices(names,setOf("+ Neue Gruppe"))
                                            choices.forEach { choice ->
                                                DraftAction(choice.label,card.text,card.surface,
                                                    Modifier.fillMaxWidth().then(proof?.measured("choice:group:${choice.id}") ?: Modifier)) {
                                                    submitAssignment(menu,target.id,choice.id)
                                                }
                                            }
                                            DraftAction("+ Neue Gruppe",card.text,card.surface,
                                                Modifier.fillMaxWidth().then(proof?.measured("choice:group:new") ?: Modifier)) {
                                                groupName=nextGroupName(graphPositions.groupTitles.values)
                                                assignmentChoices=false
                                                groupEditor=true
                                            }
                                            if(choices.isEmpty()) DraftText("Keine bestehende Gruppe verfügbar",card.secondary,13,modifier=Modifier.padding(12.dp))
                                        }
                                        is GraphTarget.Group -> {
                                            DraftText("Knoten auswählen",card.secondary,12,true,Modifier.padding(8.dp))
                                            val choices=nodeLabels.toSortedMap().filterKeys {
                                                graphPositions.memberships[it] != LayoutMembership.Group(target.id)
                                            }.map { (id,label) -> AssignmentMenuChoice(id,label) }
                                            choices.forEach { choice ->
                                                DraftAction(choice.label,card.text,card.surface,
                                                    Modifier.fillMaxWidth().then(proof?.measured("choice:node:${choice.id}") ?: Modifier)) {
                                                    submitAssignment(menu,choice.id,target.id)
                                                }
                                            }
                                            if(choices.isEmpty()) DraftText("Keine anderen Knoten verfügbar",card.secondary,13,modifier=Modifier.padding(12.dp))
                                        }
                                        else -> Unit
                                    }
                                }) {
                                when(val target=menu.target) {
                                    is GraphTarget.Node -> {
                                        val node=preview.nodes.firstOrNull { it.id==target.id }
                                        if (node == null) {
                                            DraftText("Knoten nicht verfügbar",card.secondary)
                                        } else if(groupEditor) {
                                            val names=declaredGroups.associate { it.id to it.title }+graphPositions.groupTitles
                                            GroupNameEditor(setOf(target.id),nodeCreationIntent(nodeLabels.getValue(node.id),
                                                (graphPositions.memberships[target.id] as? LayoutMembership.Group)?.id,names)) {
                                                dismissContext();focusRequester.requestFocus()
                                            }
                                        } else {
                                            DraftText(node.title,card.secondary,12,true,Modifier.padding(10.dp))
                                            val menuTitleGeneration = titleOwner.value.generation
                                            if (titleEnabled) DraftAction("Titel bearbeiten…",card.text,card.surface,
                                                proof?.measured("title:open") ?: Modifier, enabled=titleAdmission()) {
                                                titleOpenCallback(titleOwner, PreviewKey(titleScope,PreviewKind.Node,target.id),
                                                    ::syncTitleSource, ::titleAdmission,
                                                    { context === menu && titleOwner.value.generation == menuTitleGeneration }) { title ->
                                                    titleBuffer = title
                                                    titleError = null
                                                    dismissContext()
                                                }
                                            }
                                            DraftAction("Details öffnen",card.text,card.surface, proof?.measured("action:details") ?: Modifier) {
                                                selected=target.id;context=null;detail=true
                                            }
                                            if (layoutReady && !closing &&
                                                graphPositions.pendingDetaches.isEmpty() && graphPositions.pendingGroupCreation==null && !assignmentBusy) {
                                                DraftAction("Einer Gruppe zuordnen ${if(assignmentChoices) "▾" else "▸"}",card.text,
                                                    if(assignmentChoices) card.accentSurface else card.surface,
                                                    Modifier.fillMaxWidth().then(proof?.measured("action:assign-group") ?: Modifier)) {
                                                    if(!assignmentChoices) assignmentExpected=graphPositions.assignmentContext()
                                                    assignmentChoices=!assignmentChoices
                                                }
                                            }
                                            when {
                                                target.id in graphPositions.pendingDetaches -> DraftText("Wird gelöst …",card.secondary,13,modifier=Modifier.padding(12.dp))
                                                graphPositions.memberships[target.id]==LayoutMembership.Free -> DraftText("Ohne Gruppe",card.secondary,13,modifier=Modifier.padding(12.dp))
                                                layoutReady && !closing && !assignmentBusy && !creationBusy -> DraftAction("Aus Gruppe lösen",card.text,card.surface,
                                                    proof?.measured("action:detach") ?: Modifier) {
                                                    context=null
                                                    dispatchPosition(GraphPositionAction.Detach(target.id,java.util.UUID.randomUUID().toString()))
                                                }
                                            }
                                        }
                                    }
                                    is GraphTarget.Group -> {
                                        val region=regions.firstOrNull { it.group.id==target.id }
                                        if (region != null) {
                                            DraftText("${region.group.title} · ${region.group.nodeIds.size}",card.secondary,12,true,Modifier.padding(10.dp))
                                            val groupGeneration = titleOwner.value.generation
                                            if (titleEnabled && target.id !in declaredGroups.map { it.id } && target.id in graphPositions.groupTitles)
                                                DraftAction("Titel bearbeiten…",card.text,card.surface,
                                                    proof?.measured("title:open-group") ?: Modifier, enabled=titleAdmission() && pendingLayoutWrites == 0) {
                                                    groupTitleOpenCallback(titleOwner, { graphPositions },
                                                        { GroupTitleEnvironment(layoutStore.viewId, declaredGroups.map { it.id }.toSet(), liveVisibleGroupIds()) },
                                                        GroupTitleTarget(layoutStore.viewId,target.id,region.group.title), groupGeneration,
                                                        ::syncTitleSource, { titleAdmission() && pendingLayoutWrites == 0 }, { context === menu && visibleGroupContext(target, liveVisibleGroupIds()) == target }) {
                                                        titleBuffer=it; titleError=null; dismissContext()
                                                    }
                                                }

                                            if(layoutReady && !closing && !assignmentBusy && graphPositions.pendingDetaches.isEmpty() && graphPositions.pendingGroupCreation==null) {
                                                DraftAction("Knoten hinzufügen ${if(assignmentChoices) "▾" else "▸"}",card.text,
                                                    if(assignmentChoices) card.accentSurface else card.surface,
                                                    Modifier.fillMaxWidth().then(proof?.measured("action:add-node") ?: Modifier)) {
                                                    if (context === menu && visibleGroupContext(target, liveVisibleGroupIds()) == target) {
                                                        if(!assignmentChoices) assignmentExpected=graphPositions.assignmentContext()
                                                        assignmentChoices=!assignmentChoices
                                                    }
                                                }
                                            }
                                            DraftAction("Gruppe einpassen",card.text,card.surface) {
                                                if (context === menu && visibleGroupContext(target, liveVisibleGroupIds()) == target) {
                                                    context=null
                                                    fitBounds(GraphBounds(region.x-16f,region.y-16f,region.width+32f,region.height+32f))
                                                }
                                            }
                                        }
                                    }
                                    is GraphTarget.Edge -> {
                                        val owner=connectionMenuOwner(target.id,connections.drafts,preview.edges)
                                        val draft=owner?.draft
                                        if(draft!=null) {
                                            DraftText("◇ Entwurf",card.secondary,12,true,Modifier.padding(10.dp))
                                            fun endpointName(endpoint: ConnectionEndpoint)=when(endpoint) {
                                                is ConnectionEndpoint.Node -> nodeLabels[endpoint.id] ?: endpoint.id
                                                is ConnectionEndpoint.Group -> groups.firstOrNull { it.id==endpoint.id }?.title ?: endpoint.id
                                            }
                                            DraftText("${endpointName(draft.source)} → ${endpointName(draft.target)}",card.text,13,
                                                modifier=Modifier.padding(10.dp))
                                            if(captionEditing) {
                                                val captionFocus=remember { FocusRequester() }
                                                BasicTextField(captionText,{ captionText=it },Modifier.fillMaxWidth()
                                                    .padding(8.dp).focusRequester(captionFocus)
                                                    .semantics { contentDescription="Verbindungslabel" }
                                                    .border(1.dp,card.border,RoundedCornerShape(6.dp)).padding(8.dp),
                                                    enabled=connectionAvailable && !graphPositions.groupTitleBusy(),singleLine=true,
                                                    textStyle=TextStyle(color=card.text,fontSize=14.sp))
                                                LaunchedEffect(draft.id) { captionFocus.requestFocus() }
                                                DraftAction("Speichern",card.text,card.surface,
                                                    enabled=connectionAvailable && !graphPositions.groupTitleBusy() && captionText.isNotBlank()) {
                                                    if(connectionAvailable && captionText.isNotBlank()) {
                                                        dispatchConnection(ConnectionAction.Caption(draft.id,
                                                            ConnectionCaption.Text(captionText.trim()),true))
                                                        dismissContext();focusRequester.requestFocus()
                                                    }
                                                }
                                                DraftAction("Abbrechen",card.text,card.surface) {
                                                    dismissContext();focusRequester.requestFocus()
                                                }
                                            } else {
                                                DraftAction("Ohne Label",card.text,card.surface,enabled=connectionAvailable && !graphPositions.groupTitleBusy()) {
                                                    dispatchConnection(ConnectionAction.Caption(draft.id,ConnectionCaption.Hidden,connectionAvailable))
                                                    dismissContext();focusRequester.requestFocus()
                                                }
                                                DraftAction(if(draft.caption is ConnectionCaption.Text) "Label bearbeiten" else "Label hinzufügen",
                                                    card.text,card.surface,enabled=connectionAvailable && !graphPositions.groupTitleBusy()) {
                                                    captionText=(draft.caption as? ConnectionCaption.Text)?.value.orEmpty()
                                                    captionEditing=true
                                                }
                                            }
                                        } else if (owner?.observed != null) {
                                            val edge=owner.observed
                                            DraftText(edge.label,card.secondary,12,true,Modifier.padding(10.dp))
                                            DraftText("${preview.nodes.first { it.id==edge.from }.title} → ${preview.nodes.first { it.id==edge.to }.title}",card.text,13,modifier=Modifier.padding(10.dp))
                                            DraftAction("Verbindung einpassen",card.text,card.surface) {
                                                val path=routes.getValue(target.id).points + listOf(positions.getValue(edge.from),positions.getValue(edge.to))
                                                val x=path.minOf { it.x }-32f;val y=path.minOf { it.y }-32f
                                                context=null
                                                fitBounds(GraphBounds(x,y,path.maxOf { it.x }+212f-x,path.maxOf { it.y }+98f-y))
                                            }
                                        }
                                    }
                                    GraphTarget.Area -> {
                                        val selection=areaSelection as? AreaSelection.Ready
                                        if(selection!=null) {
                                            if(groupEditor) {
                                                GroupNameEditor(selection.nodeIds,null) { groupEditor=false }
                                            } else {
                                                DraftText("Auswahl · ${selection.nodeIds.size} Knoten",card.secondary,12,true,Modifier.padding(10.dp))
                                                if(selection.nodeIds.isNotEmpty()) DraftAction("Gruppe hinzufügen",card.text,card.surface) {
                                                    groupName=nextGroupName(graphPositions.groupTitles.values)
                                                    groupEditor=true
                                                } else {
                                                    DraftText("Gruppe hinzufügen",card.secondary,14,modifier=Modifier.padding(12.dp))
                                                    DraftText("Mindestens einen Knoten auswählen.",card.secondary,12,modifier=Modifier.padding(10.dp))
                                                }
                                                DraftAction("Bereich einpassen",card.text,card.surface) {
                                                    val bounds=selection.bounds
                                                    dismissContext()
                                                    fitBounds(GraphBounds(bounds.x-16f,bounds.y-16f,bounds.width+32f,bounds.height+32f))
                                                }
                                                DraftAction("Auswahl verwerfen",card.text,card.surface) { dismissContext() }
                                            }
                                        }
                                    }
                                    GraphTarget.Background -> {
                                        DraftText("Zeichenfläche",card.secondary,12,true,Modifier.padding(10.dp))
                                        DraftAction("Alles einpassen",card.text,card.surface) { context=null;fit() }
                                    }
                                }
                            }
                        }
                    }
                }
                DraftText("Durchgezogen · eingereicht     Gestrichelt · ausstehend     Rechtsklick · Aktionen     Rechts ziehen · Auswahl     Links ziehen · Verschieben",card.secondary,12)
                val problem=boundaryProblem ?: graphPositions.dropProblem
                DraftText(feedbackText, if(problem==null)card.secondary else errorInk, 12,
                    modifier=Modifier.then(proof?.measured("assignment:feedback") ?: Modifier))
                DraftText(layoutStore.path.toString(), card.secondary, 11)
            }
        }
    }
}
