package org.evoleq.breed.lab.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import org.jetbrains.jewel.foundation.theme.JewelTheme
import org.jetbrains.jewel.ui.component.DefaultButton
import org.jetbrains.jewel.ui.component.Text

/** The only outgoing capability selects a typed read identity in the current lifetime. */
internal fun interface DemoPreviewSelection { fun select(key: PreviewKey?) }

@Composable
internal fun DemoPreviewPanel(publication: DemoPreviewPublication, selection: DemoPreviewSelection) {
    val pair = publication.pair
    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Demo Preview (read only) · independent synthetic observation")
        if (pair == null) {
            Text("Preview unavailable or inactive. No inspection is available.")
            return@Column
        }
        if (publication.stale) Text("Stale: last complete observation. Inspection disabled.")
        Text("${pair.evidence.phase} · revision ${pair.evidence.revision}")
        var zoom by remember(pair) { mutableStateOf(1f) }
        var pan by remember(pair) { mutableStateOf(Offset.Zero) }
        var viewport by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
        val density = LocalDensity.current.density
        val measurer = rememberTextMeasurer()
        val nodes = pair.projection.nodes
        val edges = pair.projection.edges
        val positions = nodes.associate { it.id to it.position }
        val routes = edges.associate { it.id to graphRoute(it, positions) }
        val scene = measuredGraphHitScene(nodes, positions, emptyMap(), edges, routes, measurer, density,
            edges.associate { it.id to pair.projection.labelTarget(it.id).id })
        val ink = JewelTheme.globalColors.text.normal
        val card = MissionCardColors(if (ink.red > .5f) Color(0xFF252526) else Color(0xFFF7F7F8),
            ink.copy(alpha = .35f), ink, ink.copy(alpha = .72f), ink.copy(alpha = .08f))
        fun pick(key: PreviewKey?) { if (!publication.stale) selection.select(key) }
        fun focus(kind: PreviewKind, id: String) = Modifier.onFocusChanged {
            if (it.isFocused) pick(PreviewKey(DEMO_PREVIEW_SCOPE, kind, id))
        }.focusable(enabled = !publication.stale)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DefaultButton(onClick = { zoom = (zoom * 1.2f).coerceAtMost(3f) }) { Text("+") }
            DefaultButton(onClick = { zoom = (zoom / 1.2f).coerceAtLeast(.2f) }) { Text("−") }
            DefaultButton(onClick = {
                val width = nodes.maxOf { it.position.x + 180f } + 30f
                val height = nodes.maxOf { it.position.y + 66f } + 30f
                zoom = minOf(viewport.width / density / width, viewport.height / density / height).coerceIn(.2f, 3f)
                pan = Offset.Zero
            }) { Text("Fit") }
        }
        Box(Modifier.fillMaxWidth().weight(1f).clipToBounds().background(card.surface)
            .onSizeChanged { viewport = it }
            .pointerInput(selection, zoom, pan, publication.stale, scene) {
                detectTapGestures { pixel ->
                    val point = (pixel / density - pan) / zoom
                    val target = graphTargetAt(scene, LayoutPoint(point.x, point.y), 7f / zoom)
                    pick(when (target) {
                        is GraphTarget.Node -> PreviewKey(DEMO_PREVIEW_SCOPE, PreviewKind.Node, target.id)
                        is GraphTarget.Edge -> PreviewKey(DEMO_PREVIEW_SCOPE, PreviewKind.Edge, target.id)
                        else -> null
                    })
                }
            }.pointerInput(pair) {
                detectTransformGestures { _, delta, scale, _ ->
                    pan += delta / density
                    zoom = (zoom * scale).coerceIn(.2f, 3f)
                }
            }) {
            Box(Modifier.fillMaxSize().graphicsLayer {
                scaleX = zoom; scaleY = zoom
                translationX = pan.x * density; translationY = pan.y * density
                transformOrigin = TransformOrigin(0f, 0f)
            }) {
                GraphEdges(edges, routes, Offset.Zero, density,
                    (publication.selection as? GraphTarget.Edge)?.id, card, Modifier.fillMaxSize())
                GraphLabels(edges, routes, Offset.Zero, card) { focus(PreviewKind.Label, it.id) }
                GraphNodes(nodes, positions, Offset.Zero, card, presentation = { node ->
                    val next = pair.evidence.next?.componentId == node.id
                    val selected = publication.selection == GraphTarget.Node(node.id)
                    GraphNodePresentation(if (next) card.accentSurface else card.surface,
                        if (selected) 2.dp else 1.dp, if (selected) Color(0xFF3C78B8) else card.border,
                        pair.evidence.participants.single { it.componentId == node.id }.participant?.let {
                            "${it.role} · ${it.id}${if (next) " · Next" else ""}"
                        } ?: node.kind.label)
                }, focusModifier = { focus(PreviewKind.Node, it.id) })
            }
        }
        if (!publication.stale) Column(Modifier.heightIn(max = 180.dp).verticalScroll(rememberScrollState())) {
            DemoPreviewDetails(pair, publication.selection)
        }
    }
}

@Composable
private fun DemoPreviewDetails(pair: DemoPreviewResult.Accepted, selected: GraphTarget?) {
    val evidence = pair.evidence
    when (selected) {
        is GraphTarget.Node -> {
            val node = pair.projection.nodes.single { it.id == selected.id }
            val read = evidence.participants.single { it.componentId == selected.id }
            Text("${node.title} · ${read.participant ?: "No participant"}")
            Text("Parent: ${pair.projection.nodes.singleOrNull { it.id == read.parentId }?.title ?: read.parentId ?: "none"}")
        }
        is GraphTarget.Edge -> {
            val edge = pair.projection.edges.single { it.id == selected.id }
            val read = evidence.edges.single { it.id == selected.id }
            Text("${edge.label} · ${pair.projection.nodes.single { it.id == edge.from }.title} → ${pair.projection.nodes.single { it.id == edge.to }.title}")
            Text(when (val event = read.event) {
                DemoEventRead.Pending -> "Pending · no event observed"
                is DemoEventRead.Confirmed -> "Confirmed · ${event.mission} · ${event.eventId} · revision ${event.revision} · ${event.participant}"
            })
        }
        else -> Text("Select a component or connection to inspect this observation.")
    }
    Text("Proposal: ${evidence.proposalId ?: "none"} · ${evidence.proposalText ?: "none"}")
    Text("Target: ${evidence.approval?.destination ?: "none"} · Next: ${evidence.next?.participant ?: "none"}")
}
