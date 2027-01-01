package org.evoleq.breed.lab.ui

import kotlin.math.*

internal data class LayoutLink(val from: String, val to: String)

private tailrec fun freeLayoutPoint(
    preferred: LayoutPoint,
    placed: Collection<LayoutPoint>,
    columns: Int,
    slot: Int = 0,
): LayoutPoint {
    val candidate = LayoutPoint(preferred.x + (slot % columns) * 216f,
        preferred.y + (slot / columns) * 104f)
    return if (placed.none { abs(it.x - candidate.x) < 210f && abs(it.y - candidate.y) < 96f }) candidate
    else freeLayoutPoint(preferred, placed, columns, slot + 1)
}

internal fun placeLayoutNodes(
    preferred: Map<String, LayoutPoint>,
    pinned: Map<String, LayoutPoint>,
): Map<String, LayoutPoint> {
    val ids = preferred.keys.sorted()
    val columns = ceil(sqrt(ids.size.toDouble())).toInt().coerceAtLeast(1)
    val anchors = pinned.filterKeys { it in preferred }
    require(anchors.values.all { it.x.isFinite() && it.y.isFinite() })
    return ids.fold(anchors) { placed, id ->
        if (id in anchors) placed
        else placed + (id to freeLayoutPoint(preferred.getValue(id), placed.values, columns))
    }
}

/** The ungrouped case uses the same placement pipeline with one region. */
internal fun automaticGraphLayout(
    nodeIds: List<String>,
    links: List<LayoutLink>,
    pinned: Map<String, LayoutPoint> = emptyMap(),
): Map<String, LayoutPoint> = groupedGraphLayout(
    listOf(LayoutGroupSpec("graph", "Graph", nodeIds.distinct())), links, pinned,
)
