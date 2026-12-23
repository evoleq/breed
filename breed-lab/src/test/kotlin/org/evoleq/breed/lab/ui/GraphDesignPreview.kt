package org.evoleq.breed.lab.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.hoverable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.*
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.withContext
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
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.*
import kotlin.math.*
import org.evoleq.breed.core.Phase
import org.evoleq.breed.lab.LocalMission
import java.nio.file.Path as FilePath

private enum class DraftKind(val label: String) { ROLE("Rolle"), HUMAN("Human Gate"), MCP("MCP"), RESOURCE("Ressource"), SERVICE("Service") }
private enum class DraftGroupKind(val title: String) {
    ROLES("Rollen & Human Gates"), SERVICES("Services & MCPs"), RESOURCES("Ressourcen")
}
private fun groupFor(kind: DraftKind): DraftGroupKind = when (kind) {
    DraftKind.ROLE, DraftKind.HUMAN -> DraftGroupKind.ROLES
    DraftKind.SERVICE, DraftKind.MCP -> DraftGroupKind.SERVICES
    DraftKind.RESOURCE -> DraftGroupKind.RESOURCES
}
private data class DraftNode(val id: String, val title: String, val kind: DraftKind, val status: String, val position: Offset)
private data class DraftEdge(val id: String, val from: String, val to: String, val label: String, val pending: Boolean = true, val bottom: Boolean = false)
private val draftNodes = listOf(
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
private val draftEdges = listOf(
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
private data class DraftRoute(val points: List<Offset>, val label: Offset)
private fun route(edge: DraftEdge, positions: Map<String, Offset>): DraftRoute {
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
    val positions = graphPositions.positions.mapValues { (_, point) -> Offset(point.x, point.y) }
    val groups = activeLayoutGroups(declaredGroups, graphPositions.memberships)
    val regions = graphGroupRegions(groups, graphPositions.positions)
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
                is GraphPositionCommand.PersistNode -> "Layout wird gespeichert …"
                is GraphPositionCommand.PersistDetach -> "Gruppenzuordnung wird gespeichert …"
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
        dispatchPosition(GraphPositionAction.Install(restored.positions, restored.memberships))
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
                    is GraphPositionCommand.PersistDetach -> layoutStore.saveMembership(command.id, command.point, LayoutMembership.Free)
                }
            }
            if (command is GraphPositionCommand.PersistDetach) {
                dispatchPosition(when (result) {
                    LayoutWrite.Saved -> GraphPositionAction.DetachWritten(command.id, command.requestId)
                    is LayoutWrite.Failed -> GraphPositionAction.DetachFailed(command.id, command.requestId)
                })
            }
            layoutMessage = when (result) {
                LayoutWrite.Saved -> if (command is GraphPositionCommand.PersistDetach) "Knoten aus Gruppe gelöst" else "Layout gespeichert"
                is LayoutWrite.Failed -> "Layout nicht gespeichert: ${result.message}"
            }
        }
        println(PREVIEW_CLOSE_REQUEST)
        exitApplication()
    }

    var selected by remember { mutableStateOf("owner") }
    var edgeSelection by remember { mutableStateOf<String?>(null) }
    var detail by remember { mutableStateOf(false) }
    var menuNode by remember { mutableStateOf<String?>(null) }
    var zoom by remember { mutableStateOf(1f) }
    var pan by remember { mutableStateOf(Offset(12f,12f)) }
    var viewport by remember { mutableStateOf(IntSize.Zero) }
    var initialFitPending by remember { mutableStateOf(true) }
    val density=LocalDensity.current.density
    fun fit() {
        val minX=min(positions.values.minOf { it.x }-28f, (regions.minOfOrNull { it.x } ?: positions.values.minOf { it.x })-12f)
        val minY=min(positions.values.minOf { it.y }-28f, (regions.minOfOrNull { it.y } ?: positions.values.minOf { it.y })-12f)
        val width=max(positions.values.maxOf { it.x }+280f, (regions.maxOfOrNull { it.x+it.width } ?: positions.values.maxOf { it.x })+12f)-minX
        val height=max(positions.values.maxOf { it.y }+160f, (regions.maxOfOrNull { it.y+it.height } ?: positions.values.maxOf { it.y })+12f)-minY
        zoom=min(viewport.width/(width*density),viewport.height/(height*density)).coerceIn(.05f,1.3f)
        pan=Offset(-minX*zoom*density,-minY*zoom*density)
    }
    LaunchedEffect(layoutReady, viewport) {
        if (layoutReady && viewport.width > 0 && viewport.height > 0 && initialFitPending) {
            fit()
            initialFitPending = false
        }
    }
    Window(onCloseRequest = {
        if (!closing) {
            closing = true
            layoutMessage = "Layout wird abgeschlossen …"
            pendingDrops.close()
        }
    },
        title="Breed Graph Design · Synthetic preview",
        state=rememberWindowState(size=DpSize(1320.dp,940.dp))) {
        Column(Modifier.fillMaxSize().background(palette.background).padding(20.dp),verticalArrangement=Arrangement.spacedBy(12.dp)) {
            Row(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
                Column(verticalArrangement=Arrangement.spacedBy(4.dp)) {
                    DraftText("Mission · Prozessgraph",card.text,24,true)
                    DraftText("Synthetischer Entwurf · 12 Knoten · Rollen, MCPs, Services und Ressourcen",card.secondary,13)
                }
                DraftText("INITIAL_GATE · Revision 1",card.secondary,13)
            }
            if(detail) {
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
                        is LayoutMembership.Group -> declaredGroups.firstOrNull { it.id == membership.id }?.title ?: "Gruppe nicht verfügbar"
                        null -> "Gruppenzuordnung fehlt"
                    }
                    DraftText(edge?.let { "${it.from} → ${it.to} · ${it.label}" }
                        ?: "${draftNodes.first { it.id == selected }.title} · $groupLabel", card.secondary, 13)

                }
                Box(Modifier.fillMaxWidth().weight(1f).background(card.surface,RoundedCornerShape(12.dp))
                    .border(1.dp,card.border,RoundedCornerShape(12.dp)).clipToBounds().onSizeChanged { viewport=it }
                    .pointerInput(Unit) { detectDragGestures { change,amount -> change.consume();pan+=amount } }) {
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
                            val shape = RoundedCornerShape(14.dp)
                            Column(Modifier.offset((region.x-boardOrigin.x).dp, (region.y-boardOrigin.y).dp)
                                .size(region.width.dp, region.height.dp)
                                .background(palette.background, shape).border(1.dp, card.border, shape).padding(12.dp)) {
                                DraftText("${region.group.title} · ${region.group.nodeIds.size}", card.secondary, 14, true)
                            }
                        }
                        val routes=draftEdges.associate { it.id to route(it,positions) }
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
                            DraftText(edge.label,card.secondary,11,modifier=Modifier.offset(label.x.dp-28.dp,label.y.dp-9.dp)
                                .background(card.surface,RoundedCornerShape(4.dp)).clickable(role=Role.Button) { edgeSelection=edge.id }.padding(3.dp))
                        }
                        for(node in draftNodes) {
                            val xy=positions.getValue(node.id)-boardOrigin
                            val interaction=remember(node.id) { MutableInteractionSource() }
                            val hovered by interaction.collectIsHoveredAsState()
                            val active=node.id=="owner"
                            val fill=when {
                                active -> if(dark)Color(0xFF493018)else Color(0xFFFFE7C7)
                                node.id=="review" -> if(dark)Color(0xFF23372D)else Color(0xFFE8EFEA)
                                else -> palette.background
                            }
                            Column(Modifier.offset(xy.x.dp,xy.y.dp).size(180.dp,66.dp).background(fill,RoundedCornerShape(10.dp))
                                .border(if(selected==node.id)2.dp else 1.dp,if(selected==node.id)Color(0xFF3C78B8)else card.border,RoundedCornerShape(10.dp))
                                .hoverable(interaction).pointerInput(node.id, zoom, layoutReady, closing) {
                                    if (layoutReady && !closing) {
                                        var origin = graphPositions.positions.getValue(node.id)
                                        detectDragGestures(
                                            onDragStart = { origin = graphPositions.positions.getValue(node.id) },
                                            onDragCancel = { dispatchPosition(GraphPositionAction.Cancel(node.id, origin)) },
                                            onDragEnd = { dispatchPosition(GraphPositionAction.Drop(node.id)) },
                                        ) { change, amount ->
                                            change.consume()
                                            dispatchPosition(GraphPositionAction.Move(node.id,
                                                LayoutPoint(amount.x / density, amount.y / density)))
                                        }
                                    }
                                }.clickable(role=Role.Button) { selected=node.id;edgeSelection=null }
                                .padding(10.dp),verticalArrangement=Arrangement.spacedBy(3.dp)) {
                                Row(Modifier.fillMaxWidth(), verticalAlignment=Alignment.CenterVertically) {
                                    DraftText(node.title,card.text,14,true,Modifier.weight(1f))
                                    Box(Modifier.size(24.dp).semantics {
                                        contentDescription = "Aktionen für ${node.title}"
                                    }.clickable(role=Role.Button) {
                                        selected=node.id
                                        edgeSelection=null
                                        menuNode=node.id
                                    }, contentAlignment=Alignment.Center) {
                                        DraftText("⋮",card.text,18,true)
                                        if (menuNode == node.id) Popup(
                                            alignment=Alignment.TopEnd,
                                            offset=IntOffset(0, with(LocalDensity.current) { 28.dp.roundToPx() }),
                                            onDismissRequest={ menuNode=null },
                                            properties=PopupProperties(focusable=true),
                                        ) {
                                            Column(Modifier.width(210.dp)
                                                .background(card.surface,RoundedCornerShape(8.dp))
                                                .border(1.dp,card.border,RoundedCornerShape(8.dp))
                                                .padding(4.dp)) {
                                                DraftAction("Details öffnen",card.text,card.surface) {
                                                    selected=node.id
                                                    menuNode=null
                                                    detail=true
                                                }
                                                when {
                                                    node.id in graphPositions.pendingDetaches ->
                                                        DraftText("Wird gelöst …",card.secondary,13,modifier=Modifier.padding(12.dp))
                                                    graphPositions.memberships[node.id] == LayoutMembership.Free ->
                                                        DraftText("Ohne Gruppe",card.secondary,13,modifier=Modifier.padding(12.dp))
                                                    layoutReady && !closing ->
                                                        DraftAction("Aus Gruppe lösen",card.text,card.surface) {
                                                            menuNode=null
                                                            dispatchPosition(GraphPositionAction.Detach(
                                                                node.id, java.util.UUID.randomUUID().toString()))
                                                        }
                                                }
                                            }
                                        }
                                    }
                                }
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
                DraftText("Durchgezogen · eingereicht     Gestrichelt · ausstehend oder geplante Nutzung     Auswahl → Details",card.secondary,12)
                DraftText(layoutMessage, card.secondary, 12)
                DraftText(layoutStore.path.toString(), card.secondary, 11)
            }
        }
    }
}
