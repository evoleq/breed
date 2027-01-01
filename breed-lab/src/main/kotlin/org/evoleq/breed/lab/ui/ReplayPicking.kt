package org.evoleq.breed.lab.ui

/** Only competing Replay edges use distance; node/label priority and paint-order ties survive. */
internal fun replayTargetAt(scene: GraphHitScene, point: LayoutPoint, tolerance: Float): GraphTarget {
    val hits = graphHitsAt(scene, point, tolerance)
    val first = hits.firstOrNull()
    val chosen = if (first is GraphHit.Edge) {
        // minByOrNull retains the first equal minimum in the descending paint-order list.
        hits.filterIsInstance<GraphHit.Edge>().minByOrNull { hit ->
            scene.edges.getValue(hit.id).zipWithNext().minOf { (a, b) -> distanceToSegment(point, a, b) }
        }
    } else first
    return graphHitTarget(chosen)
}
