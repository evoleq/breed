package org.evoleq.breed.lab.ui

import kotlin.math.*

internal data class LayoutGroupSpec(val id: String, val title: String, val nodeIds: List<String>)
internal data class LayoutRegion(val group: LayoutGroupSpec, val x: Float, val y: Float, val width: Float, val height: Float)
private data class LocalGroupLayout(val positions: Map<String, LayoutPoint>, val width: Float, val height: Float)
private data class PackedGroups(
    val positions: Map<String, LayoutPoint> = emptyMap(),
    val nextX: Float = 0f,
    val rowY: Float = 0f,
    val rowHeight: Float = 0f,
)

private tailrec fun assignGroupColumns(
    remaining: Set<String>,
    incoming: Map<String, Set<String>>,
    assigned: Map<String, Int> = emptyMap(),
    column: Int = 0,
): Map<String, Int> {
    if (remaining.isEmpty()) return assigned
    val ready = remaining.filter { id -> incoming.getValue(id).none { it in remaining } }.sorted()
    val next = ready.ifEmpty { listOf(remaining.min()) }
    return assignGroupColumns(remaining - next.toSet(), incoming,
        assigned + next.associateWith { column }, column + 1)
}

private fun arrangeGroup(group: LayoutGroupSpec, links: List<LayoutLink>): LocalGroupLayout {
    val ids = group.nodeIds.sorted()
    val localLinks = links.filter { it.from in ids && it.to in ids && it.from != it.to }.distinct()
    val positions = if (localLinks.isEmpty()) {
        val columns = min(2, ids.size)
        ids.mapIndexed { index, id ->
            id to LayoutPoint((index % columns) * 224f, (index / columns) * 110f)
        }.toMap()
    } else {
        val incoming = ids.associateWith { id -> localLinks.filter { it.to == id }.map { it.from }.toSet() }
        val ranks = assignGroupColumns(ids.toSet(), incoming)
        val columns = ranks.entries.groupBy({ it.value }, { it.key })
        val maximumRows = columns.values.maxOf { it.size }
        columns.flatMap { (column, members) ->
            members.sorted().mapIndexed { row, id ->
                id to LayoutPoint(column * 224f, (maximumRows - members.size) * 55f + row * 110f)
            }
        }.toMap()
    }
    return LocalGroupLayout(positions, positions.values.maxOf { it.x } + 228f,
        positions.values.maxOf { it.y } + 142f)
}

private fun packGroup(state: PackedGroups, group: LocalGroupLayout): PackedGroups {
    val newRow = state.nextX > 0 && state.nextX + group.width > 1240f
    val x = if (newRow) 0f else state.nextX
    val y = if (newRow) state.rowY + state.rowHeight + 56f else state.rowY
    val translated = group.positions.mapValues { (_, point) -> LayoutPoint(point.x + x + 24f, point.y + y + 52f) }
    return PackedGroups(state.positions + translated, x + group.width + 56f, y,
        max(if (newRow) 0f else state.rowHeight, group.height))
}

/** Validate ownership → arrange within groups → pack regions → apply saved positions. */
internal fun groupedGraphLayout(
    groups: List<LayoutGroupSpec>,
    links: List<LayoutLink>,
    pinned: Map<String, LayoutPoint> = emptyMap(),
    unbound: Map<String, LayoutPoint> = emptyMap(),
): Map<String, LayoutPoint> {
    require(groups.map { it.id }.distinct().size == groups.size) { "Group IDs must be unique" }
    val ids = groups.flatMap { it.nodeIds } + unbound.keys
    require(ids.distinct().size == ids.size && ids.none(String::isBlank)) { "Each node has one declared group" }
    if (ids.all { it in pinned }) return placeLayoutNodes(ids.associateWith { pinned.getValue(it) }, pinned)
    require(unbound.values.all { it.x.isFinite() && it.y.isFinite() })
    val preferred = groups.filter { it.nodeIds.isNotEmpty() }.map { arrangeGroup(it, links) }
        .fold(PackedGroups(), ::packGroup).positions + unbound
    return placeLayoutNodes(preferred, pinned)
}

/** A node's type retains membership when the user changes its position. */
internal fun graphGroupRegions(
    groups: List<LayoutGroupSpec>,
    positions: Map<String, LayoutPoint>,
): List<LayoutRegion> = groups.filter { it.nodeIds.isNotEmpty() }.map { group ->
    val points = group.nodeIds.map { positions.getValue(it) }
    val x = points.minOf { it.x } - 24f
    val y = points.minOf { it.y } - 52f
    LayoutRegion(group.copy(nodeIds = group.nodeIds.toList()), x, y, points.maxOf { it.x } + 204f - x, points.maxOf { it.y } + 90f - y)
}
