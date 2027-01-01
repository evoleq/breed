package org.evoleq.breed.lab.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Constraints
import kotlin.math.ceil

/** Admission serializes both operations in the lifetime owner; values remain composition-local. */
internal class DemoPreviewViewport(private val admission: (() -> Unit) -> Unit) {
    private var revoked = false
    fun apply(change: () -> Unit) = admission { if (!revoked) change() }
    fun revoke() = admission { revoked = true }
}

/** Graph space includes measured labels and routed edges, independently of viewport constraints. */
internal fun demoWorldBounds(scene: GraphHitScene): GraphBounds {
    val bounds = scene.nodes.values + scene.groups.values + scene.labels.values +
        scene.edges.values.flatten().map { GraphBounds(it.x, it.y, 0f, 0f) }
    val left = bounds.minOfOrNull { it.x } ?: 0f
    val top = bounds.minOfOrNull { it.y } ?: 0f
    val right = bounds.maxOfOrNull { it.x + it.width } ?: 0f
    val bottom = bounds.maxOfOrNull { it.y + it.height } ?: 0f
    // Margin also keeps route strokes and arrowheads inside the drawing surface.
    return GraphBounds(left - 16f, top - 16f, right - left + 32f, bottom - top + 32f)
}

internal fun demoWorldConstraints(scene: GraphHitScene, viewport: Constraints, density: Float): Constraints {
    val world = demoWorldBounds(scene)
    val width = maxOf(ceil(world.width * density).toInt(), if (viewport.hasBoundedWidth) viewport.maxWidth else 0)
    val height = maxOf(ceil(world.height * density).toInt(), if (viewport.hasBoundedHeight) viewport.maxHeight else 0)
    return Constraints.fixed(width, height)
}

internal fun demoBoardOrigin(scene: GraphHitScene): Offset = demoWorldBounds(scene).let { Offset(it.x, it.y) }
internal fun demoTargetText(evidence: DemoReadEvidence): String =
    "Target: ${evidence.proposalId ?: "none"} · Next: ${evidence.next?.participant ?: "none"} · Approval destination: ${evidence.approval?.destination ?: "none"}"
