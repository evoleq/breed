package org.evoleq.breed.lab.ui

import androidx.compose.ui.geometry.Offset
import org.evoleq.breed.lab.GraphEndpoint
import org.evoleq.breed.lab.GraphEdgeId

internal data class ReplayGraphCamera(val zoom: Float, val pan: Offset)

/** Shared manual zoom bounds; readable initial/Fit framing is a separate decision. */
internal fun replayManualZoom(requested: Float): Float = requested.coerceIn(.2f, 3f)

/** Readable fit: center what fits; otherwise retain readable scale and pan from the start.
 * Dimensions are dp. Bounds already include the shared renderer's measured labels/routes.
 */
internal fun replayGraphCamera(bounds: GraphBounds, width: Float, height: Float): ReplayGraphCamera {
    fun positive(value: Float) = if (value.isFinite() && value > 0f) value else 1f
    val w = positive(width)
    val h = positive(height)
    val worldWidth = positive(bounds.width)
    val worldHeight = positive(bounds.height)
    val zoom = 1f // Fit preserves the renderer's actual 14sp cards and 11sp labels.
    return ReplayGraphCamera(zoom, Offset(maxOf(0f, (w - worldWidth * zoom) / 2f),
        maxOf(0f, (h - worldHeight * zoom) / 2f)))
}

/** A compact single row keeps existing bottom corridors clear of every card. */
internal fun replayPresentationGeometry(
    endpoints: List<GraphEndpoint>, edges: List<GraphEdgeId> = emptyList(),
): Map<GraphEndpoint, Offset> {
    val connected = edges.flatMap { listOf(it.from, it.to) }.toSet()
    // Connected participants lead at narrow widths; unconnected Result/Unknown remain on the board.
    val ordered = endpoints.filter { it in connected } + endpoints.filter { it !in connected }
    return ordered.mapIndexed { index, endpoint -> endpoint to Offset(index * 188f, 0f) }.toMap()
}
