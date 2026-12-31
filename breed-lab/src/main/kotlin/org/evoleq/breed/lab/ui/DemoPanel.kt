package org.evoleq.breed.lab.ui

import org.evoleq.breed.lab.GraphConnection
import org.evoleq.breed.lab.graphRoutes
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitTouchSlopOrCancellation
import androidx.compose.foundation.gestures.drag
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextOverflow
import org.evoleq.breed.core.Command
import java.util.UUID
import org.evoleq.breed.lab.Approval
import org.evoleq.breed.lab.DemoEdge
import org.evoleq.breed.lab.DemoGraph
import org.evoleq.breed.lab.MissionFixture
import org.evoleq.breed.lab.projectDemo
import org.jetbrains.jewel.foundation.theme.JewelTheme
import org.jetbrains.jewel.ui.component.DefaultButton
import org.jetbrains.jewel.ui.component.Text

internal data class GraphNode<N>(val id: N, val label: String, val center: Float, val parentId: N? = null)

internal sealed interface GraphSelection<out N, out E> {
    data class Node<N>(val id: N) : GraphSelection<N, Nothing>
    data class Edge<E>(val id: E) : GraphSelection<Nothing, E>
}

internal fun demoNodes(graph: DemoGraph): List<GraphNode<String>> =
    graph.components.mapIndexed { index, component ->
        val label = if (component.id == graph.next) "${component.label} (next)" else component.label
        GraphNode(component.id, label, (index + .5f) / graph.components.size, component.parentId)
    }

internal fun demoEdgeStatus(edge: DemoEdge): String = when (edge.event?.command) {
    null -> "Possible transfer"
    is Command.Approve -> "Observed transfer"
    else -> "Observed proposal"
}

@Composable
internal fun DemoPanel() {
    val fixture = remember { MissionFixture() }
    var graph by remember { mutableStateOf(projectDemo(fixture.view())) }
    var feedback by remember { mutableStateOf<String?>(null) }
    DemoGraphPanel(graph, feedback) { approval ->
        feedback = publishDemoApproval(fixture, approval, UUID.randomUUID().toString()) { graph = it }
    }
}

@Composable
private fun DemoGraphPanel(graph: DemoGraph, feedback: String?, approve: (Approval) -> Unit) {
    var selected by remember { mutableStateOf<GraphSelection<String, String>?>(null) }
    Column(Modifier.fillMaxSize().padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Synthetic demo · ${graph.phase} · Revision: ${graph.revision}")
        val next = graph.components.firstOrNull { it.id == graph.next }?.label
        Text(next?.let { "Next responsibility: $it" } ?: "No next action")
        graph.approval?.let { approval ->
            val humanSelected = graph.next?.let { selected == GraphSelection.Node(it) } == true
            DefaultButton(onClick = { approve(approval) }, enabled = humanSelected) {
                Text("Approve demo plan")
            }
            if (!humanSelected) Text("Select the human gate to approve")
        }
        feedback?.let { Text(it) }
        val nodes = demoNodes(graph)
        ComponentGraph(nodes, graph.edges.map {
            GraphConnection(it.link.id, it.link.from, it.link.to, demoEdgeStatus(it), it.event == null, showEndpoints = false)
        }, selected, { selected = it }, Modifier.weight(1f))

        Column(Modifier.fillMaxWidth().heightIn(max = 125.dp).verticalScroll(rememberScrollState())) {
            val component = graph.components.firstOrNull { selected == GraphSelection.Node(it.id) }
            val edge = graph.edges.firstOrNull { selected == GraphSelection.Edge(it.link.id) }
            if (component == null && edge == null) Text("Select a component or connection")
            component?.let {
                Text("${it.label} · ${it.participant?.role ?: "Service"}")
                nodes.firstOrNull { node -> node.id == it.id }?.parentId?.let { parent ->
                    Text("Parent: ${graph.components.firstOrNull { node -> node.id == parent }?.label ?: parent}")
                }
            }
            edge?.let {
                Text("Connection: ${it.link.label}")
                it.event?.let { event ->
                    Text("Event: ${event.id}")
                    Text("Expected revision: ${event.revision}")
                    Text("${event.participant.role} · ${event.participant.id} · ${event.mission}")
                }
            }
            if (component != null || edge != null) {
                graph.plan?.let { Text(it) }
                graph.target?.let { Text("Target: $it") }
            }
        }
    }
}


/** Compose the viewport effect at its admission boundary; null preserves ordinary callers. */
internal fun componentViewportAction(admit: ((() -> Unit) -> Unit)?, effect: () -> Unit): () -> Unit = {
    if (admit == null) effect() else admit(effect)
}

@Composable
internal fun <N, E> ComponentGraph(
    nodes: List<GraphNode<N>>,
    edges: List<GraphConnection<N, E>>,
    selected: GraphSelection<N, E>?,
    select: (GraphSelection<N, E>) -> Unit,
    modifier: Modifier,
    viewportAdmission: ((() -> Unit) -> Unit)? = null,
) {
    var zoom by remember { mutableStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    val ink = JewelTheme.globalColors.text.normal

    Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        DefaultButton(onClick = componentViewportAction(viewportAdmission) { zoom = (zoom * 1.25f).coerceAtMost(3f) }) { Text("+") }
        DefaultButton(onClick = componentViewportAction(viewportAdmission) { zoom = (zoom / 1.25f).coerceAtLeast(.5f) }) { Text("−") }
        DefaultButton(onClick = componentViewportAction(viewportAdmission) { zoom = 1f; pan = Offset.Zero }) { Text("Fit") }
    }

    BoxWithConstraints(
        modifier.fillMaxWidth().clipToBounds().border(1.dp, ink)
            .pointerInput(viewportAdmission) {
                if (viewportAdmission == null) {
                    detectDragGestures { change, amount -> change.consume(); pan += amount }
                } else {
                    // detectDragGestures consumes before/after its callback. Here admission
                    // owns both consumption and camera mutation, including the slop crossing.
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false)
                        val start = awaitTouchSlopOrCancellation(down.id) { change, amount ->
                            componentViewportAction(viewportAdmission) { change.consume(); pan += amount }()
                        }
                        if (start != null) drag(start.id) { change ->
                            componentViewportAction(viewportAdmission) {
                                pan += change.positionChange()
                                change.consume()
                            }()
                        }
                    }
                }
            }
    ) {
        val density = androidx.compose.ui.platform.LocalDensity.current
        val dx = with(density) { pan.x.toDp() }
        val dy = with(density) { pan.y.toDp() }
        val spacing = maxHeight / nodes.size.coerceAtLeast(1)
        val positions = nodes.associate { node ->
            node.id to (maxHeight / 2 + (maxHeight * node.center - maxHeight / 2) * zoom + dy)
        }
        val center = maxWidth / 2 + dx
        val boxHeight = minOf(32.dp, spacing * .8f * zoom)
        val nodeLeft = center - maxWidth / 4
        val routes = graphRoutes(edges)
        Canvas(Modifier.matchParentSize()) {
            edges.forEachIndexed { index, edge ->
                val key = GraphSelection.Edge(edge.id)
                val route = routes[index]
                val lane = nodeLeft - maxWidth * .22f * route.lane
                val start = (positions.getValue(edge.from) + boxHeight * route.fromPort).toPx()
                val end = (positions.getValue(edge.to) + boxHeight * route.toPort).toPx()
                val x = lane.toPx()
                val port = nodeLeft.toPx()
                val stroke = if (key == selected) 3.dp.toPx() else 1.dp.toPx()
                val dash = if (edge.possible) PathEffect.dashPathEffect(floatArrayOf(6f, 5f)) else null
                drawLine(ink, Offset(port, start), Offset(x, start), stroke, pathEffect = dash)
                drawLine(ink, Offset(x, start), Offset(x, end), stroke, pathEffect = dash)
                drawLine(ink, Offset(x, end), Offset(port, end), stroke, pathEffect = dash)
                val arrow = minOf(5.dp.toPx(), (port - x) / 2)
                drawLine(ink, Offset(port - arrow, end - arrow), Offset(port, end), stroke)
                drawLine(ink, Offset(port - arrow, end + arrow), Offset(port, end), stroke)
            }
        }
        for (node in nodes) {
            val key = GraphSelection.Node(node.id)
            Box(
                Modifier.offset(nodeLeft, positions.getValue(node.id) - boxHeight / 2)
                    .width(maxWidth / 2).height(boxHeight)
                    .border(if (selected == key) 2.dp else 1.dp, ink)
                    .testTag("graph-node:${node.id}")
                    .semantics { this.selected = selected == key }
                    .graphFocusRail(ink)
                    .clickable(role = Role.Button) { select(key) },
                contentAlignment = Alignment.Center
            ) {
                Text(node.label, Modifier.padding(horizontal = 8.dp), maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
    Column(Modifier.fillMaxWidth().heightIn(max = 80.dp).verticalScroll(rememberScrollState())) {
        for (edge in edges) {
            val key = GraphSelection.Edge(edge.id)
            Row(
                Modifier.fillMaxWidth().border(if (selected == key) 2.dp else 1.dp, ink)
                    .testTag("graph-transfer:${edge.id}")
                    .semantics { this.selected = selected == key }
                    .graphFocusRail(ink)
                    .clickable(role = Role.Button) { select(key) }.padding(start = 8.dp, end = 4.dp)
            ) {
                Text(if (selected == key) "[${edge.label}]" else edge.label)
                if (edge.showEndpoints) Text(" · ${edge.from} → ${edge.to}")
            }
        }
    }
}

@Composable
private fun Modifier.graphFocusRail(ink: Color): Modifier {
    var focused by remember { mutableStateOf(false) }
    return onFocusChanged { focused = it.isFocused }.drawWithContent {
        drawContent()
        if (focused) {
            val margin = 4.dp.toPx()
            val railX = if (layoutDirection == LayoutDirection.Ltr) margin else size.width - margin
            val inset = 3.dp.toPx()
            drawLine(
                color = ink,
                start = Offset(railX, inset),
                end = Offset(railX, (size.height - inset).coerceAtLeast(inset)),
                strokeWidth = 2.dp.toPx(),
                pathEffect = PathEffect.dashPathEffect(floatArrayOf(4.dp.toPx(), 2.dp.toPx()))
            )
        }
    }
}
