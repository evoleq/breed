package org.evoleq.breed.lab.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.focusable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.hoverable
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

internal enum class DraftKind(val label: String) { ROLE("Rolle"), HUMAN("Human Gate"), MCP("MCP"), RESOURCE("Ressource"), SERVICE("Service") }
private enum class DraftGroupKind(val title: String) {
    ROLES("Rollen & Human Gates"), SERVICES("Services & MCPs"), RESOURCES("Ressourcen")
}
private fun groupFor(kind: DraftKind): DraftGroupKind = when (kind) {
    DraftKind.ROLE, DraftKind.HUMAN -> DraftGroupKind.ROLES
    DraftKind.SERVICE, DraftKind.MCP -> DraftGroupKind.SERVICES
    DraftKind.RESOURCE -> DraftGroupKind.RESOURCES
}
internal data class DraftNode(val id: String, val title: String, val kind: DraftKind, val status: String, val position: Offset)
internal data class DraftEdge(val id: String, val from: String, val to: String, val label: String, val pending: Boolean = true, val bottom: Boolean = false)
internal val draftNodes = listOf(
    DraftNode("review", "Reviewer", DraftKind.ROLE, "Vorschlag eingereicht", Offset(35f,65f)),
    DraftNode("owner", "Mission Owner", DraftKind.HUMAN, "Deine Freigabe", Offset(345f,65f)),
    DraftNode("impl1", "Implementor 1", DraftKind.ROLE, "Wartet", Offset(655f,65f)),
    DraftNode("github", "GitHub", DraftKind.MCP, "Verfügbar", Offset(965f,65f)),
    DraftNode("manifest", "Coding Manifest", DraftKind.RESOURCE, "Verfügbar", Offset(35f,305f)),
    DraftNode("tests", "Test-Service", DraftKind.SERVICE, "Wartet", Offset(345f,305f)),
    DraftNode("impl2", "Implementor 2", DraftKind.ROLE, "Wartet", Offset(655f,305f)),
    DraftNode("ide", "IDE", DraftKind.MCP, "Verfügbar", Offset(965f,305f)),
    DraftNode("report", "Testbericht", DraftKind.RESOURCE, "Ausstehend", Offset(35f,545f)),
    DraftNode("verify", "Verifier", DraftKind.ROLE, "Wartet", Offset(345f,545f)),
    DraftNode("impl3", "Implementor 3", DraftKind.ROLE, "Wartet", Offset(655f,545f)),
    DraftNode("repo", "Repository", DraftKind.RESOURCE, "Verfügbar", Offset(965f,545f)),
)
internal val draftEdges = listOf(
    DraftEdge("proposal","review","owner","Vorschlag",false),
    DraftEdge("approval1","owner","impl1","Freigabe"),
    DraftEdge("approval2","owner","impl2","Freigabe"),
    DraftEdge("approval3","owner","impl3","Freigabe"),
    DraftEdge("tool1","impl1","github","nutzt"),
    DraftEdge("tool2","impl2","ide","nutzt"),
    DraftEdge("source1","github","repo","Zugriff"),
    DraftEdge("source2","ide","repo","Zugriff"),
    DraftEdge("rules","manifest","review","Vorgaben",false),
    DraftEdge("write","impl3","repo","schreibt"),
    DraftEdge("check","repo","verify","Prüfung",bottom=true),
    DraftEdge("run","verify","tests","Testauftrag"),
    DraftEdge("result","tests","report","Ergebnis"),
)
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
private fun DraftAction(value: String, ink: Color, surface: Color, action: () -> Unit) {
    DraftText(value,ink,14,true,Modifier.background(surface,RoundedCornerShape(8.dp)).clickable(role=Role.Button,onClick=action).padding(horizontal=14.dp,vertical=9.dp))
}
private fun previewLayoutPath(): FilePath {
    val override = System.getenv("BREED_GRAPH_LAYOUT_PATH")?.takeIf { it.isNotBlank() }
    if (override != null) return FilePath.of(override)
    val stateHome = System.getenv("XDG_STATE_HOME")?.takeIf { it.isNotBlank() }
        ?: System.getProperty("user.home") + "/.local/state"
    return FilePath.of(stateHome, "breed-lab", "layouts", "ui004-synthetic-process-v1.json")
}

internal fun graphDesignPreview() = application {
    val dark=System.getenv("BREED_GRAPH_THEME")=="dark"
    val palette=if(dark) darkPalette else lightPalette
    val card=palette.card
    val positionFlow = remember { graphPositionFlow() }
    val areaFlow=remember { graphAreaFlow() }
    var areaSelection by remember { mutableStateOf<AreaSelection>(AreaSelection.Inactive) }
    var areaGesture by remember { mutableStateOf(false) }
    fun dispatchArea(action: AreaAction) {
        areaSelection=areaFlow.evolve(areaSelection,action).state
    }
    val declaredGroups = remember {
        DraftGroupKind.entries.map { group ->
            LayoutGroupSpec(group.name, group.title,
                draftNodes.filter { groupFor(it.kind) == group }.map { it.id })
        }
    }
    var graphPositions by remember { mutableStateOf(GraphPositionState(
        draftNodes.associate { it.id to LayoutPoint(it.position.x, it.position.y) },
        declaredMemberships(declaredGroups),
    )) }
    val layoutStore = remember { JsonGraphLayoutStore(previewLayoutPath(), "ui004-synthetic-process-v1") }
    val pendingDrops = remember { Channel<GraphPositionCommand>(Channel.UNLIMITED) }
    var layoutReady by remember { mutableStateOf(false) }
    var closing by remember { mutableStateOf(false) }
    var layoutMessage by remember { mutableStateOf("Layout wird geladen …") }
    fun dispatchPosition(action: GraphPositionAction) {
        val evolved = positionFlow.evolve(graphPositions, action)
        graphPositions = evolved.state
        evolved.commands.forEach { command ->
            layoutMessage = when (command) {
                is GraphPositionCommand.PersistNode, is GraphPositionCommand.PersistNodes -> "Layout wird gespeichert …"
                is GraphPositionCommand.PersistDetach -> "Gruppenzuordnung wird gespeichert …"
                is GraphPositionCommand.PersistGroupCreation -> "Gruppe wird gespeichert …"
            }
            pendingDrops.trySend(command)
        }
    }
    LaunchedEffect(layoutStore) {
        val loaded = withContext(Dispatchers.IO) { layoutStore.read() }
        val saved = when (loaded) {
            is LayoutRead.Loaded -> loaded.layout
            else -> GraphLayout(layoutStore.viewId, emptyMap())
        }
        val restored = withContext(Dispatchers.Default) {
            restoreMembershipLayout(declaredGroups, draftEdges.map { LayoutLink(it.from, it.to) },
                draftNodes.associate { it.id to LayoutPoint(it.position.x, it.position.y) }, saved)
        }
        dispatchPosition(GraphPositionAction.Install(restored.positions,restored.memberships,restored.groupBounds,restored.groupTitles))
        layoutMessage = when (loaded) {
            LayoutRead.Missing -> "Gruppiertes Ausgangslayout · Verschieben speichert lokal"
            is LayoutRead.Loaded -> "Gespeicherte Positionen geladen · übrige Knoten nach Typ gruppiert"
            is LayoutRead.Failed -> "Automatisches Ausgangslayout · Layoutdatei fehlerhaft: ${loaded.message}"
        }
        layoutReady = true
        for (command in pendingDrops) {
            val result = withContext(Dispatchers.IO) {
                when (command) {
                    is GraphPositionCommand.PersistNode -> layoutStore.saveNode(command.id, command.point)
                    is GraphPositionCommand.PersistNodes -> layoutStore.saveNodes(command.positions,command.groupBounds)
                    is GraphPositionCommand.PersistDetach -> layoutStore.saveMembership(command.id, command.point, LayoutMembership.Free,command.positions,command.groupBounds)
                    is GraphPositionCommand.PersistGroupCreation -> layoutStore.saveCreatedGroup(command.creation)
                }
            }
            if (command is GraphPositionCommand.PersistDetach) {
                dispatchPosition(when (result) {
                    LayoutWrite.Saved -> GraphPositionAction.DetachWritten(command.id, command.requestId)
                    is LayoutWrite.Failed -> GraphPositionAction.DetachFailed(command.id, command.requestId)
                })
            }
            if(command is GraphPositionCommand.PersistGroupCreation) {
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

    var selected by remember { mutableStateOf<String?>("owner") }
    var groupSelection by remember { mutableStateOf<String?>(null) }
    var edgeSelection by remember { mutableStateOf<String?>(null) }
    var detail by remember { mutableStateOf(false) }
    var context by remember { mutableStateOf<GraphContext?>(null) }
    var groupEditor by remember { mutableStateOf(false) }
    var groupName by remember { mutableStateOf("") }
    var awaitingGroupId by remember { mutableStateOf<String?>(null) }
    fun dismissContext() {
        context=null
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
            closing = true
            layoutMessage = "Layout wird abgeschlossen …"
            pendingDrops.close()
        }
    },
        title="Breed Graph Design · Synthetic preview",
        state=rememberWindowState(size=DpSize(1320.dp,940.dp))) {
        val positions = graphPositions.positions.mapValues { (_, point) -> Offset(point.x, point.y) }
        val groups = activeLayoutGroups(declaredGroups,graphPositions.memberships,graphPositions.groupTitles)
        val regions=projectGroupRegions(groups,graphPositions.positions,graphPositions.groupBounds)
        val boundaryProblem=nodeDrag?.let { drag -> graphPositions.positions[drag.id]?.let { nodeDropProblem(drag,it) } }
        val density=LocalDensity.current.density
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
        fun select(target: GraphTarget) {
            selected=(target as? GraphTarget.Node)?.id
            groupSelection=(target as? GraphTarget.Group)?.id
            edgeSelection=(target as? GraphTarget.Edge)?.id
        }
        fun Modifier.graphFocus(target: GraphTarget,label: String): Modifier =
            semantics { contentDescription=label }
                .onFocusChanged { if(it.isFocused) select(target) }.focusable()
        val textMeasurer=rememberTextMeasurer()
        val routes=draftEdges.associate { it.id to route(it,positions) }
        val paintedNodes=draftNodes.sortedBy { it.id==nodeDrag?.id }
        val scene=GraphHitScene(
            paintedNodes.associate { node -> positions.getValue(node.id).let { node.id to GraphBounds(it.x,it.y,180f,66f) } },
            regions.associate { it.group.id to GraphBounds(it.x,it.y,it.width,it.height) },
            routes.mapValues { (_,r) -> r.points.map { LayoutPoint(it.x,it.y) } },
            routes.mapValues { (id,r) ->
                val size=textMeasurer.measure(draftEdges.first { it.id==id }.label,
                    TextStyle(fontSize=11.sp,lineHeight=15.sp)).size
                GraphBounds(r.label.x-28f,r.label.y-9f,size.width/density+6f,size.height/density+6f)
            },
        )
        fun hit(point: Offset): GraphTarget {
            val world=(point-pan)/(density*zoom)
            return graphTargetAt(scene,LayoutPoint(world.x,world.y),7f/(density*zoom))
        }
        fun worldPoint(point: Offset): LayoutPoint = ((point-pan)/(density*zoom)).let { LayoutPoint(it.x,it.y) }
        val areaNodes=areaNodeIds(areaSelection,scene.nodes)
        val startGesture by rememberUpdatedState<(Offset,Boolean)->Boolean>({ point,secondary ->
            dismissContext()
            focusRequester.requestFocus()
            val target=hit(point)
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
        val moveGesture by rememberUpdatedState<(Offset)->Unit>({ delta ->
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
        val commitGesture by rememberUpdatedState<()->Unit>({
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
        val cancelGesture by rememberUpdatedState<()->Unit>({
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
        val clickGesture by rememberUpdatedState<(Offset,Boolean)->Unit>({ point,secondary ->
            dismissContext()
            focusRequester.requestFocus()
            val target=hit(point)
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
                }
                awaitingGroupId=null
            }
        }
        val readyForInitialFit=layoutReady
        val initialViewport=viewport
        LaunchedEffect(readyForInitialFit,initialViewport) {
            if (readyForInitialFit && initialViewport.width > 0 && initialViewport.height > 0 && initialFitPending) {
                fit()
                if(System.getenv("BREED_GRAPH_TRACE")=="1") println("Graph initial fit viewport=$initialViewport owner=${positions["owner"]} zoom=$zoom pan=$pan")
                initialFitPending = false
            }
        }
        Column(Modifier.fillMaxSize().focusRequester(focusRequester).onPreviewKeyEvent {
            if(it.type==KeyEventType.KeyDown && it.key==Key.Escape) {
                dismissContext()
                gestureEpoch++
                true
            } else if(it.type==KeyEventType.KeyDown && it.key==Key.Enter && selected!=null) {
                detail=true
                true
            } else if(it.type==KeyEventType.KeyDown && it.key==Key.F10 && it.isShiftPressed) {
                val target=selected?.let { GraphTarget.Node(it) }
                    ?: groupSelection?.let { GraphTarget.Group(it) }
                    ?: edgeSelection?.let { GraphTarget.Edge(it) } ?: GraphTarget.Background
                val world=when(target) {
                    is GraphTarget.Node -> positions.getValue(target.id)+Offset(90f,33f)
                    is GraphTarget.Group -> regions.first { it.group.id==target.id }.let { Offset(it.x+it.width/2,it.y+it.height/2) }
                    is GraphTarget.Edge -> routes.getValue(target.id).label
                    GraphTarget.Area, GraphTarget.Background -> null
                }
                val point=world?.let { it*(density*zoom)+pan } ?: Offset(viewport.width/2f,viewport.height/2f)
                context=GraphContext(target,IntOffset(point.x.roundToInt(),point.y.roundToInt()))
                true
            } else false
        }.focusable().background(palette.background).padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                Column(verticalArrangement=Arrangement.spacedBy(4.dp)) {
                    DraftText("Mission · Prozessgraph",card.text,24,true)
                    DraftText("Synthetischer Entwurf · 12 Knoten · Rollen, MCPs, Services und Ressourcen",card.secondary,13)
                }
                DraftText("INITIAL_GATE · Revision 1",card.secondary,13)
            }
            if(detail && selected != null) {
                DraftAction("← Zurück zum Graphen",card.text,card.surface) { detail=false }
                val node=draftNodes.first { it.id==selected }
                Box(Modifier.widthIn(max=680.dp)) {
                    MissionStatusCard(LocalMission("UI preview",FilePath.of("synthetic"),Phase.INITIAL_GATE,1,""),
                        MissionStatusCard(node.title,node.status,card.text,card.accentSurface,node.kind.label,
                            "Komponente der synthetischen Prozessprojektion.","Details",
                            "ID ${node.id}\nTyp ${node.kind.label}\nStatus ${node.status}"),card)
                }
            } else {
                Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                    DraftAction("−",card.text,card.surface) { zoom=(zoom/1.2f).coerceAtLeast(.05f) }
                    DraftAction("+",card.text,card.surface) { zoom=(zoom*1.2f).coerceAtMost(2f) }
                    DraftAction("Einpassen",card.text,card.surface) { fit() }
                    Spacer(Modifier.weight(1f))
                    val edge=edgeSelection?.let { id -> draftEdges.first { it.id==id } }
                    val membership = graphPositions.memberships[selected]
                    val groupLabel = when (membership) {
                        LayoutMembership.Free -> "Ohne Gruppe"
                        is LayoutMembership.Group -> groups.firstOrNull { it.id == membership.id }?.title ?: "Gruppe nicht verfügbar"
                        null -> "Gruppenzuordnung fehlt"
                    }
                    DraftText(edge?.let { "${it.from} → ${it.to} · ${it.label}" }
                        ?: selected?.let { "${draftNodes.first { node -> node.id == it }.title} · $groupLabel" }
                        ?: groupSelection?.let { id -> "${groups.first { it.id==id }.title} · Gruppe" }
                        ?: "Zeichenfläche", card.secondary, 13)

                }
                Box(Modifier.fillMaxWidth().weight(1f).background(card.surface,RoundedCornerShape(12.dp))
                    .border(1.dp,card.border,RoundedCornerShape(12.dp)).clipToBounds().onSizeChanged { viewport=it }
                    .pointerInput(gestureEpoch,layoutReady,closing,graphPositions.pendingGroupCreation!=null) {
                        if(layoutReady && !closing && graphPositions.pendingGroupCreation==null) detectGraphGestures(
                            { point, secondary -> startGesture(point,secondary) }, { moveGesture(it) }, { commitGesture() },
                            { cancelGesture() }, { point, secondary -> clickGesture(point,secondary) },
                        )
                    }) {
                    val boardOrigin = Offset(min(0f, positions.values.minOf { it.x } - 24f),
                        min(0f, positions.values.minOf { it.y } - 24f))
                    val boardWidth = max(1240f, positions.values.maxOf { it.x } - boardOrigin.x + 280f)
                    val boardHeight = max(760f, positions.values.maxOf { it.y } - boardOrigin.y + 160f)
                    if (!layoutReady) {
                        DraftText("Ausgangslayout wird berechnet …", card.secondary, 14,
                            modifier = Modifier.padding(20.dp))
                    } else Box(Modifier.size(boardWidth.dp,boardHeight.dp).graphicsLayer {
                        scaleX=zoom;scaleY=zoom;translationX=pan.x+boardOrigin.x*density*zoom;translationY=pan.y+boardOrigin.y*density*zoom;transformOrigin=TransformOrigin(0f,0f)
                    }) {
                        regions.forEach { region ->
                            key(region.group.id) {
                                val shape = RoundedCornerShape(14.dp)
                                val invalid=boundaryProblem!=null && (nodeDrag?.limit as? NodeDragLimit.Group)?.id==region.group.id
                                Column(Modifier.graphFocus(GraphTarget.Group(region.group.id),region.group.title)
                                    .offset((region.x-boardOrigin.x).dp, (region.y-boardOrigin.y).dp)
                                    .size(region.width.dp, region.height.dp)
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
                            for(edge in draftEdges) {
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
                        for(edge in draftEdges) {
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
                                Column(Modifier.graphFocus(GraphTarget.Node(node.id),"${node.title} · ${node.kind.label} · ${node.status}").offset(xy.x.dp,xy.y.dp).size(180.dp,66.dp).background(fill,RoundedCornerShape(10.dp))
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
                                            .background(card.accentSurface,RoundedCornerShape(4.dp)).padding(3.dp))
                                }
                                if(hovered) DraftText(node.status,card.text,12,modifier=Modifier.offset(xy.x.dp,xy.y.dp-28.dp)
                                    .background(card.accentSurface,RoundedCornerShape(6.dp)).padding(5.dp))
                            }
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
                    context?.let { menu ->
                        Popup(popupPositionProvider=object : PopupPositionProvider {
                            override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize,
                                layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset = IntOffset(
                                (anchorBounds.left+menu.position.x).coerceIn(0,max(0,windowSize.width-popupContentSize.width)),
                                (anchorBounds.top+menu.position.y).coerceIn(0,max(0,windowSize.height-popupContentSize.height)),
                            )
                        }, onDismissRequest={ dismissContext() },properties=PopupProperties(focusable=true)) {
                            Column(Modifier.width(235.dp).background(card.surface,RoundedCornerShape(8.dp))
                                .border(1.dp,card.border,RoundedCornerShape(8.dp)).padding(4.dp)) {
                                when(val target=menu.target) {
                                    is GraphTarget.Node -> {
                                        val node=draftNodes.first { it.id==target.id }
                                        DraftText(node.title,card.secondary,12,true,Modifier.padding(10.dp))
                                        DraftAction("Details öffnen",card.text,card.surface) {
                                            selected=target.id;context=null;detail=true
                                        }
                                        when {
                                            target.id in graphPositions.pendingDetaches -> DraftText("Wird gelöst …",card.secondary,13,modifier=Modifier.padding(12.dp))
                                            graphPositions.memberships[target.id]==LayoutMembership.Free -> DraftText("Ohne Gruppe",card.secondary,13,modifier=Modifier.padding(12.dp))
                                            layoutReady && !closing -> DraftAction("Aus Gruppe lösen",card.text,card.surface) {
                                                context=null
                                                dispatchPosition(GraphPositionAction.Detach(target.id,java.util.UUID.randomUUID().toString()))
                                            }
                                        }
                                    }
                                    is GraphTarget.Group -> {
                                        val region=regions.first { it.group.id==target.id }
                                        DraftText("${region.group.title} · ${region.group.nodeIds.size}",card.secondary,12,true,Modifier.padding(10.dp))
                                        DraftAction("Gruppe einpassen",card.text,card.surface) {
                                            context=null
                                            fitBounds(GraphBounds(region.x-16f,region.y-16f,region.width+32f,region.height+32f))
                                        }
                                    }
                                    is GraphTarget.Edge -> {
                                        val edge=draftEdges.first { it.id==target.id }
                                        DraftText(edge.label,card.secondary,12,true,Modifier.padding(10.dp))
                                        DraftText("${draftNodes.first { it.id==edge.from }.title} → ${draftNodes.first { it.id==edge.to }.title}",card.text,13,modifier=Modifier.padding(10.dp))
                                        DraftAction("Verbindung einpassen",card.text,card.surface) {
                                            val path=routes.getValue(target.id).points + listOf(positions.getValue(edge.from),positions.getValue(edge.to))
                                            val x=path.minOf { it.x }-32f;val y=path.minOf { it.y }-32f
                                            context=null
                                            fitBounds(GraphBounds(x,y,path.maxOf { it.x }+212f-x,path.maxOf { it.y }+98f-y))
                                        }
                                    }
                                    GraphTarget.Area -> {
                                        val selection=areaSelection as? AreaSelection.Ready
                                        if(selection!=null) {
                                            if(groupEditor) {
                                                val nameFocus=remember { FocusRequester() }
                                                val pending=graphPositions.pendingGroupCreation!=null
                                                val previousGroups=selection.nodeIds.mapNotNull {
                                                    (graphPositions.memberships[it] as? LayoutMembership.Group)?.id
                                                }.distinct().size
                                                fun create() {
                                                    if(groupName.isNotBlank() && !pending && !closing) {
                                                        val id="group-"+java.util.UUID.randomUUID().toString()
                                                        awaitingGroupId=id
                                                        dispatchPosition(GraphPositionAction.CreateGroup(id,groupName,selection.nodeIds,
                                                            java.util.UUID.randomUUID().toString()))
                                                    }
                                                }
                                                DraftText("Neue Gruppe",card.secondary,12,true,Modifier.padding(10.dp))
                                                DraftText("Name",card.secondary,12,modifier=Modifier.padding(horizontal=10.dp))
                                                BasicTextField(groupName,{ groupName=it },Modifier.fillMaxWidth().padding(8.dp)
                                                    .focusRequester(nameFocus).semantics { contentDescription="Gruppenname" }
                                                    .onPreviewKeyEvent {
                                                        if(it.type==KeyEventType.KeyDown && it.key==Key.Enter) { create();true } else false
                                                    }.border(1.dp,card.border,RoundedCornerShape(6.dp)).padding(8.dp),
                                                    enabled=!pending,singleLine=true,textStyle=TextStyle(color=card.text,fontSize=14.sp))
                                                LaunchedEffect(Unit) { nameFocus.requestFocus() }
                                                DraftText("${selection.nodeIds.size} Knoten · $previousGroups bisherige Gruppen",card.secondary,12,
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
                                                    GroupCreationProblem.STORAGE_FAILURE -> "Gruppe nicht gespeichert. Bitte erneut versuchen."
                                                },errorInk,12,modifier=Modifier.padding(10.dp))
                                                if(pending) DraftText("Wird gespeichert …",card.secondary,13,modifier=Modifier.padding(12.dp))
                                                else {
                                                    if(groupName.isNotBlank() && !closing) DraftAction("Hinzufügen",card.text,card.surface) { create() }
                                                    else DraftText("Hinzufügen",card.secondary,14,modifier=Modifier.padding(12.dp))
                                                    DraftAction("Abbrechen",card.text,card.surface) { groupEditor=false }
                                                }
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
                DraftText(when(problem) {
                    NodeDropProblem.OUTSIDE_GROUP -> if(boundaryProblem!=null)
                        "Außerhalb der Gruppe · Loslassen setzt den Knoten zurück."
                        else "Zum Herausbewegen zuerst aus der Gruppe lösen."
                    NodeDropProblem.GROUP_UNAVAILABLE -> "Gruppe nicht verfügbar · Knoten zuerst aus der Gruppe lösen."
                    null -> layoutMessage
                }, if(problem==null)card.secondary else errorInk, 12)
                DraftText(layoutStore.path.toString(), card.secondary, 11)
            }
        }
    }
}
