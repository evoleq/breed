package org.evoleq.breed.lab.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.layout.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.*
import org.evoleq.breed.lab.GraphConnection
import org.evoleq.breed.lab.graphRoutes
import org.jetbrains.jewel.foundation.theme.JewelTheme
import org.jetbrains.jewel.ui.component.DefaultButton
import org.jetbrains.jewel.ui.component.Text

/** Host admission is always outermost; local revocation uses the same boundary, no nested monitor. */
internal class ReplayGraphInteraction(val pair: ReplayFrameResult.Accepted?,
    val publication: ReplayPublication? = pair?.let { ReplayPublication.Fresh(it) },
    private val admit: (() -> Unit) -> Unit = { it() },
    val hostEnabled: Boolean = true) {
    private var active = true
    var selected by mutableStateOf<GraphTarget?>(null)
        private set
    fun apply(effect: () -> Unit) { admit { if (active && hostEnabled) effect() } }
    fun graphAction(effect: () -> Unit) { apply { if (publication is ReplayPublication.Fresh) effect() } }
    fun revoke() { admit { active = false; selected = null } }
    fun select(target: GraphTarget?) { graphAction {
        selected = target?.takeIf { pair != null && inspectReplayTarget(pair, it) is ReplayInspection.Present }
    } }
}

internal fun replayGraphFocusEnabled(interaction: ReplayGraphInteraction): Boolean =
    interaction.hostEnabled && interaction.publication is ReplayPublication.Fresh

@Composable
internal fun ReplayGraphSlot(interaction: ReplayGraphInteraction, modifier: Modifier = Modifier) {
    val pair = interaction.pair
    val enabled = replayGraphFocusEnabled(interaction)
    if (pair == null) {
        Text("Shared graph unavailable · ${interaction.publication}", modifier)
        return
    }
    if (interaction.publication is ReplayPublication.Stale) {
        Text("Shared graph stale · ${interaction.publication.failure}")
    }
    var camera by remember(interaction) { mutableStateOf(ReplayGraphCamera(1f, Offset.Zero)) }
    var manualCamera by remember(interaction) { mutableStateOf(false) }
    val zoom = camera.zoom
    val pan = camera.pan
    var viewport by remember(interaction) { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current.density
    val measurer = rememberTextMeasurer()
    val nodes = pair.projection.nodes
    // Presentation metadata only: observed evidence and element identities remain unchanged.
    val edges = remember(pair) { replayPresentationEdges(pair) }
    val positions = remember(pair) { nodes.associate { it.id to it.position } }
    val routes = remember(edges, positions, measurer, density) {
        val pitch = maxOf(32f, edges.maxOfOrNull {
            measurer.measure(it.label, TextStyle(fontSize = 11.sp, lineHeight = 15.sp)).size.height / density + 14f
        } ?: 32f)
        val hints = graphRoutes(edges.map { GraphConnection(it.id, it.from, it.to, it.label) })
        edges.zip(hints).associate { (edge, hint) -> edge.id to graphRoute(edge, positions, hint,
            positions.values.maxOfOrNull { it.y + 66f } ?: 66f, (edges.size + 1) * pitch) }
    }
    val scene = remember(pair, routes, measurer, density) {
        measuredGraphHitScene(nodes, positions, emptyMap(), edges, routes, measurer, density,
            edges.associate { it.id to pair.projection.labelTarget(it.id).id })
    }
    val origin = demoBoardOrigin(scene)
    val bounds = demoWorldBounds(scene)
    val ink = JewelTheme.globalColors.text.normal
    val card = MissionCardColors(JewelTheme.globalColors.panelBackground,
        ink.copy(alpha = .35f), ink, ink.copy(alpha = .72f), ink.copy(alpha = .08f))
    fun focus(target: GraphTarget) = Modifier.onFocusChanged {
        if (it.isFocused) interaction.select(target)
    }.focusable(enabled = enabled)
    Column(modifier) {
        Row(horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            DefaultButton(enabled = enabled, onClick = { interaction.graphAction { manualCamera = true; camera = camera.copy(zoom = replayManualZoom(camera.zoom * 1.2f)) } }) { Text("+") }
            DefaultButton(enabled = enabled, onClick = { interaction.graphAction { manualCamera = true; camera = camera.copy(zoom = replayManualZoom(camera.zoom / 1.2f)) } }) { Text("−") }
            DefaultButton(enabled = enabled, onClick = { interaction.graphAction {
                manualCamera = false
                camera = replayGraphCamera(bounds, viewport.width / density, viewport.height / density)
            } }) { Text("Fit") }
        }
        Text("Readable fit · pan to inspect the full graph")
        Box(Modifier.fillMaxWidth().weight(1f).clipToBounds().background(card.surface)
            .onSizeChanged { size -> interaction.graphAction {
                viewport = size
                if (!manualCamera) camera = replayGraphCamera(bounds, size.width / density, size.height / density)
            } }
            .pointerInput(interaction, scene, zoom, pan) {
                detectTapGestures { pixel ->
                    val point = (pixel / density - pan) / zoom + origin
                    interaction.select(replayTargetAt(scene, LayoutPoint(point.x, point.y), 7f / zoom))
                }
            }.pointerInput(interaction) {
                detectTransformGestures { centroid, delta, scale, _ -> interaction.graphAction {
                    manualCamera = true
                    val old = camera
                    val nextZoom = replayManualZoom(old.zoom * scale)
                    val anchor = centroid / density
                    camera = ReplayGraphCamera(nextZoom,
                        anchor - (anchor - old.pan) * (nextZoom / old.zoom) + delta / density)
                } }
            }) {
            Box(Modifier.layout { measurable, constraints ->
                val child = measurable.measure(demoWorldConstraints(scene, constraints, density))
                layout(constraints.constrainWidth(child.width), constraints.constrainHeight(child.height)) { child.place(0, 0) }
            }.graphicsLayer {
                scaleX = zoom; scaleY = zoom; translationX = pan.x * density; translationY = pan.y * density
                transformOrigin = TransformOrigin(0f, 0f)
            }) {
                GraphEdges(edges, routes, origin, density, (interaction.selected as? GraphTarget.Edge)?.id, card, Modifier.fillMaxSize())
                GraphLabels(edges, routes, origin, card) { focus(pair.projection.labelTarget(it.id)) }
                GraphNodes(nodes, positions, origin, card, presentation = {
                    val selected = interaction.selected == GraphTarget.Node(it.id)
                    GraphNodePresentation(card.surface, if (selected) 2.dp else 1.dp,
                        if (selected) Color(0xFF3C78B8) else card.border, it.status)
                }, focusModifier = { focus(GraphTarget.Node(it.id)) })
            }
        }
    }
}
