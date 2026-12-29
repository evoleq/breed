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
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp
import org.jetbrains.jewel.foundation.theme.JewelTheme
import org.jetbrains.jewel.ui.component.DefaultButton
import org.jetbrains.jewel.ui.component.Text

/** The only outgoing capability selects a typed read identity in the current lifetime. */
internal fun interface DemoPreviewSelection { fun select(key: PreviewKey?) }

@Composable
internal fun DemoPreviewPanel(publication: DemoPreviewPublication, selection: DemoPreviewSelection, viewportAdmission: DemoPreviewViewport) {
    val pair = publication.pair
    Column(Modifier.fillMaxSize().padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("Demo Preview (read only) · independent synthetic observation")
        if (pair == null) {
            Text("Preview unavailable or inactive. No inspection is available.")
            return@Column
        }
        if (publication.stale) Text("Stale: last complete observation. Inspection disabled.")
        Text("${pair.evidence.phase} · revision ${pair.evidence.revision}")
        val viewportAction = viewportAdmission
        DisposableEffect(viewportAction) { onDispose { viewportAction.revoke() } }
        var zoom by remember(viewportAction) { mutableStateOf(1f) }
        var pan by remember(viewportAction) { mutableStateOf(Offset.Zero) }
        var viewport by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
        val density = LocalDensity.current.density
        val measurer = rememberTextMeasurer()
        val nodes = pair.projection.nodes
        val edges = pair.projection.edges
        val positions = nodes.associate { it.id to it.position }
        val routes = edges.associate { it.id to graphRoute(it, positions) }
        val scene = measuredGraphHitScene(nodes, positions, emptyMap(), edges, routes, measurer, density,
            edges.associate { it.id to pair.projection.labelTarget(it.id).id })
        val boardOrigin = demoBoardOrigin(scene)
        val worldBounds = demoWorldBounds(scene)
        val ink = JewelTheme.globalColors.text.normal
        val card = MissionCardColors(if (ink.red > .5f) Color(0xFF252526) else Color(0xFFF7F7F8),
            ink.copy(alpha = .35f), ink, ink.copy(alpha = .72f), ink.copy(alpha = .08f))
        fun pick(key: PreviewKey?) { if (!publication.stale) selection.select(key) }
        fun focus(kind: PreviewKind, id: String) = Modifier.onFocusChanged {
            if (it.isFocused) pick(PreviewKey(DEMO_PREVIEW_SCOPE, kind, id))
        }.focusable(enabled = !publication.stale)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            DefaultButton(onClick = { viewportAction.apply { zoom = (zoom * 1.2f).coerceAtMost(3f) } }) { Text("+") }
            DefaultButton(onClick = { viewportAction.apply { zoom = (zoom / 1.2f).coerceAtLeast(.2f) } }) { Text("−") }
            DefaultButton(onClick = { viewportAction.apply {
                zoom = minOf(viewport.width / density / worldBounds.width,
                    viewport.height / density / worldBounds.height).coerceIn(.2f, 3f)
                pan = Offset.Zero
            } }) { Text("Fit") }
        }
        Box(Modifier.fillMaxWidth().weight(1f).clipToBounds().background(card.surface)
            .onSizeChanged { size -> viewportAction.apply { viewport = size } }
            .pointerInput(selection, zoom, pan, publication.stale, scene) {
                detectTapGestures { pixel ->
                    val point = (pixel / density - pan) / zoom + boardOrigin
                    val target = graphTargetAt(scene, LayoutPoint(point.x, point.y), 7f / zoom)
                    pick(when (target) {
                        is GraphTarget.Node -> PreviewKey(DEMO_PREVIEW_SCOPE, PreviewKind.Node, target.id)
                        is GraphTarget.Edge -> PreviewKey(DEMO_PREVIEW_SCOPE, PreviewKind.Edge, target.id)
                        else -> null
                    })
                }
            }.pointerInput(viewportAction) {
                // Cancellation stops the gesture loop; admission also rejects already captured callbacks.
                detectTransformGestures { _, delta, scale, _ ->
                    viewportAction.apply {
                        pan += delta / density
                        zoom = (zoom * scale).coerceIn(.2f, 3f)
                    }
                }
            }) {
            Box(Modifier.layout { measurable, constraints ->
                val world = demoWorldConstraints(scene, constraints, density)
                val placeable = measurable.measure(world)
                // Measure in graph space, report the clipped viewport, and place explicitly at top-left.
                // requiredSize would silently center an oversized child under viewport constraints.
                layout(constraints.constrainWidth(placeable.width), constraints.constrainHeight(placeable.height)) {
                    placeable.place(0, 0)
                }
            }.graphicsLayer {
                scaleX = zoom; scaleY = zoom
                translationX = pan.x * density; translationY = pan.y * density
                transformOrigin = TransformOrigin(0f, 0f)
            }) {
                GraphEdges(edges, routes, boardOrigin, density,
                    (publication.selection as? GraphTarget.Edge)?.id, card, Modifier.fillMaxSize())
                GraphLabels(edges, routes, boardOrigin, card) { focus(PreviewKind.Label, it.id) }
                GraphNodes(nodes, positions, boardOrigin, card, presentation = { node ->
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
    Text(demoTargetText(evidence))
}
