package org.evoleq.breed.lab.ui

internal fun declaredMemberships(groups: List<LayoutGroupSpec>): Map<String, LayoutMembership> {
    require(groups.map { it.id }.distinct().size == groups.size && groups.none { it.id.isBlank() })
    val entries = groups.flatMap { group -> group.nodeIds.map { it to LayoutMembership.Group(group.id) } }
    require(entries.map { it.first }.distinct().size == entries.size) { "A node has one declared parent group" }
    return entries.toMap()
}

internal fun activeLayoutGroups(
    declared: List<LayoutGroupSpec>,
    memberships: Map<String, LayoutMembership>,
): List<LayoutGroupSpec> = declared.map { group ->
    group.copy(nodeIds = group.nodeIds.filter { memberships[it] == LayoutMembership.Group(group.id) })
}

/** Overlay saved membership → arrange grouped nodes and free anchors → install an owned snapshot. */
internal fun restoreMembershipLayout(
    groups: List<LayoutGroupSpec>,
    links: List<LayoutLink>,
    defaults: Map<String, LayoutPoint>,
    saved: GraphLayout,
): GraphPositionState {
    val declared = declaredMemberships(groups)
    require(declared.keys == defaults.keys) { "Each preview node needs a declared initial group" }
    val memberships = declared + saved.memberships.filterKeys { it in defaults }
    val active = activeLayoutGroups(groups, memberships)
    val grouped = active.flatMap { it.nodeIds }.toSet()
    val unbound = defaults.filterKeys { it !in grouped }.mapValues { (id, point) -> saved.positions[id] ?: point }
    val positions = groupedGraphLayout(active, links, saved.positions, unbound)
    val derived=graphGroupRegions(active,positions).associate { it.group.id to GraphBounds(it.x,it.y,it.width,it.height) }
    val boundaries=derived + saved.groupBounds.filterKeys { it in derived }
    return GraphPositionState(positions,memberships,groupBounds=boundaries)
}
