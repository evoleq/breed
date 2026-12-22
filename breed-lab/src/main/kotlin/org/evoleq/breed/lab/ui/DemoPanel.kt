package org.evoleq.breed.lab.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import org.evoleq.breed.core.Command
import org.evoleq.breed.core.Transition
import org.evoleq.breed.lab.Approval
import org.evoleq.breed.lab.DemoEdge
import org.evoleq.breed.lab.DemoGraph
import org.evoleq.breed.lab.MissionFixture
import org.evoleq.breed.lab.projectDemo
import org.jetbrains.jewel.foundation.theme.JewelTheme
import org.jetbrains.jewel.ui.component.DefaultButton
import org.jetbrains.jewel.ui.component.Text

internal data class DemoNode(val id: String, val label: String, val center: Float, val parentId: String?)

internal fun demoNodes(graph: DemoGraph): List<DemoNode> =
    graph.components.mapIndexed { index, component ->
        val label = if (component.id == graph.next) "${component.label} (next)" else component.label
        DemoNode(component.id, label, (index + .5f) / graph.components.size, component.parentId)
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
        feedback = when (val result = fixture.approve(approval)) {
            is Transition.Applied -> {
                graph = projectDemo(fixture.view())
                "Demo approval recorded"
            }
            is Transition.Duplicate -> "Demo approval already delivered"
            is Transition.Rejected -> "Demo approval rejected: ${result.reason}"
        }
    }
}

@Composable
private fun DemoGraphPanel(graph: DemoGraph, feedback: String?, approve: (Approval) -> Unit) {
    var selected by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var zoom by remember { mutableStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    val ink = JewelTheme.globalColors.text.normal

    Column(Modifier.fillMaxSize().padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Synthetic demo · ${graph.phase} · Revision: ${graph.revision}")
        val next = graph.components.firstOrNull { it.id == graph.next }?.label
        Text(next?.let { "Next responsibility: $it" } ?: "No next action")
        graph.approval?.let { approval ->
            val humanSelected = selected == (true to graph.next)
            DefaultButton(onClick = { approve(approval) }, enabled = humanSelected) {
                Text("Approve demo plan")
            }
            if (!humanSelected) Text("Select the human gate to approve")
        }
        feedback?.let { Text(it) }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            DefaultButton(onClick = { zoom = (zoom * 1.25f).coerceAtMost(3f) }) { Text("+") }
            DefaultButton(onClick = { zoom = (zoom / 1.25f).coerceAtLeast(.5f) }) { Text("−") }
            DefaultButton(onClick = { zoom = 1f; pan = Offset.Zero }) { Text("Fit") }
        }

        val nodes = demoNodes(graph)
        BoxWithConstraints(
            Modifier.fillMaxWidth().weight(1f).clipToBounds().border(1.dp, ink)
                .pointerInput(Unit) {
                    detectDragGestures { change, amount -> change.consume(); pan += amount }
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
            val boxHeight = minOf(32.dp, spacing / 2 * zoom)
            val arrowX = center - maxWidth * .30f
            Canvas(Modifier.matchParentSize()) {
                for (edge in graph.edges) {
                    val start = positions.getValue(edge.link.from).toPx() + boxHeight.toPx() / 2
                    val end = positions.getValue(edge.link.to).toPx() - boxHeight.toPx() / 2
                    val x = arrowX.toPx()
                    drawLine(ink, Offset(x, start), Offset(x, end), 2.dp.toPx(),
                        pathEffect = if (edge.event == null) PathEffect.dashPathEffect(floatArrayOf(6f, 5f)) else null)
                    drawLine(ink, Offset(x - 5.dp.toPx(), end - 5.dp.toPx()), Offset(x, end))
                    drawLine(ink, Offset(x + 5.dp.toPx(), end - 5.dp.toPx()), Offset(x, end))
                }
            }
            for (node in nodes) {
                val key = true to node.id
                Box(
                    Modifier.offset(center - maxWidth / 3, positions.getValue(node.id) - boxHeight / 2)
                        .width(maxWidth * (2f / 3f)).height(boxHeight)
                        .border(if (selected == key) 2.dp else 1.dp, ink)
                        .clickable { selected = key },
                    contentAlignment = Alignment.Center
                ) {
                    Text(node.label)
                }
            }
            for (edge in graph.edges) {
                val key = false to edge.link.id
                val y = (positions.getValue(edge.link.from) + positions.getValue(edge.link.to)) / 2
                val status = demoEdgeStatus(edge)
                Text(
                    if (selected == key) "[$status]" else status,
                    Modifier.offset(arrowX + 12.dp, y - 10.dp)
                        .widthIn(max = (maxWidth * .80f - 16.dp).coerceAtLeast(0.dp))
                        .clickable { selected = key }
                )
            }
        }

        Column(Modifier.fillMaxWidth().heightIn(max = 125.dp).verticalScroll(rememberScrollState())) {
            val component = graph.components.firstOrNull { selected == (true to it.id) }
            val edge = graph.edges.firstOrNull { selected == (false to it.link.id) }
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
