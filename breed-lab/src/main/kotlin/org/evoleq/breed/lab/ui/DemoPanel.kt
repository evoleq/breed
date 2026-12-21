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
import org.evoleq.breed.core.Transition
import org.evoleq.breed.lab.MissionFixture
import org.evoleq.breed.lab.projectDemo
import org.jetbrains.jewel.foundation.theme.JewelTheme
import org.jetbrains.jewel.ui.component.DefaultButton
import org.jetbrains.jewel.ui.component.Text

@Composable
internal fun DemoPanel() {
    val fixture = remember { MissionFixture() }
    var graph by remember { mutableStateOf(projectDemo(fixture.view())) }
    var selected by remember { mutableStateOf<Pair<Boolean, String>?>(null) }
    var zoom by remember { mutableStateOf(1f) }
    var pan by remember { mutableStateOf(Offset.Zero) }
    val ink = JewelTheme.globalColors.text.normal

    Column(Modifier.fillMaxSize().padding(8.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text("Synthetic demo · ${graph.phase} · Revision: ${graph.revision}")
        val next = graph.components.firstOrNull { it.id == graph.next }?.label
        Text(next?.let { "Next responsibility: $it" } ?: "No next action")
        graph.approval?.let { approval ->
            DefaultButton(onClick = {
                if (fixture.approve(approval) is Transition.Applied) {
                    graph = projectDemo(fixture.view())
                }
            }) { Text("Approve demo plan") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            DefaultButton(onClick = { zoom = (zoom * 1.25f).coerceAtMost(3f) }) { Text("+") }
            DefaultButton(onClick = { zoom = (zoom / 1.25f).coerceAtLeast(.5f) }) { Text("−") }
            DefaultButton(onClick = { zoom = 1f; pan = Offset.Zero }) { Text("Fit") }
        }

        BoxWithConstraints(
            Modifier.fillMaxWidth().weight(1f).clipToBounds().border(1.dp, ink)
                .pointerInput(Unit) {
                    detectDragGestures { change, amount -> change.consume(); pan += amount }
                }
        ) {
            val density = androidx.compose.ui.platform.LocalDensity.current
            val dx = with(density) { pan.x.toDp() }
            val dy = with(density) { pan.y.toDp() }
            val spacing = maxHeight / graph.components.size
            val positions = graph.components.mapIndexed { index, component ->
                component.id to (maxHeight / 2 + (spacing * (index + .5f) - maxHeight / 2) * zoom + dy)
            }.toMap()
            val center = maxWidth / 2 + dx
            val boxHeight = minOf(32.dp, spacing / 2 * zoom)
            Canvas(Modifier.matchParentSize()) {
                for (edge in graph.edges) {
                    val start = positions.getValue(edge.link.from).toPx() + boxHeight.toPx() / 2
                    val end = positions.getValue(edge.link.to).toPx() - boxHeight.toPx() / 2
                    val x = center.toPx()
                    drawLine(ink, Offset(x, start), Offset(x, end), 2.dp.toPx(),
                        pathEffect = if (edge.event == null) PathEffect.dashPathEffect(floatArrayOf(6f, 5f)) else null)
                    drawLine(ink, Offset(x - 5.dp.toPx(), end - 5.dp.toPx()), Offset(x, end))
                    drawLine(ink, Offset(x + 5.dp.toPx(), end - 5.dp.toPx()), Offset(x, end))
                }
            }
            for (component in graph.components) {
                val key = true to component.id
                Box(
                    Modifier.offset(center - maxWidth / 3, positions.getValue(component.id) - boxHeight / 2)
                        .width(maxWidth * (2f / 3f)).height(boxHeight)
                        .border(if (selected == key) 2.dp else 1.dp, ink)
                        .clickable { selected = key },
                    contentAlignment = Alignment.Center
                ) {
                    Text(if (component.id == graph.next) "${component.label} (next)" else component.label)
                }
            }
            for (edge in graph.edges) {
                val key = false to edge.link.id
                val y = (positions.getValue(edge.link.from) + positions.getValue(edge.link.to)) / 2
                val status = if (edge.event == null) "Possible" else "Observed"
                Text(
                    if (selected == key) "[$status]" else status,
                    Modifier.offset(center + 6.dp, y - 10.dp).clickable { selected = key }
                )
            }
        }

        Column(Modifier.fillMaxWidth().heightIn(max = 125.dp).verticalScroll(rememberScrollState())) {
            val component = graph.components.firstOrNull { selected == (true to it.id) }
            val edge = graph.edges.firstOrNull { selected == (false to it.link.id) }
            if (component == null && edge == null) Text("Select a component or connection")
            component?.let { Text("${it.label} · ${it.participant?.role ?: "Service"}") }
            edge?.let {
                Text(it.link.label)
                it.event?.let { event ->
                    Text("Event: ${event.id} · expected revision ${event.revision}")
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
