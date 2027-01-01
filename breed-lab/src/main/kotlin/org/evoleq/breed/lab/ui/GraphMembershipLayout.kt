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
    groupTitles: Map<String,String> = emptyMap(),
): List<LayoutGroupSpec> = (declared+groupTitles.toSortedMap().map { (id,title) -> LayoutGroupSpec(id,title,emptyList()) }).map { group ->
    group.copy(nodeIds=memberships.filterValues { it==LayoutMembership.Group(group.id) }.keys.sorted())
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
    val active = activeLayoutGroups(groups,memberships,saved.groupTitles)
    val grouped = active.flatMap { it.nodeIds }.toSet()
    val unbound = defaults.filterKeys { it !in grouped }.mapValues { (id, point) -> saved.positions[id] ?: point }
    val positions = groupedGraphLayout(active, links, saved.positions, unbound)
    val derived=graphGroupRegions(active,positions).associate { it.group.id to GraphBounds(it.x,it.y,it.width,it.height) }
    val boundaries=derived + saved.groupBounds.filterKeys { id -> id in groups.map { it.id } || id in saved.groupTitles }
    return GraphPositionState(positions,memberships,groupBounds=boundaries,groupTitles=saved.groupTitles)
}

/** Large frames first; smaller overlapping frames stay visible and hit priority matches paint order. */
internal fun projectGroupRegions(groups: List<LayoutGroupSpec>,positions: Map<String,LayoutPoint>,
    fixedBounds: Map<String,GraphBounds>): List<LayoutRegion> = graphGroupRegions(groups,positions).map { region ->
        fixedBounds[region.group.id]?.let { region.copy(x=it.x,y=it.y,width=it.width,height=it.height) } ?: region
    }.sortedWith(compareByDescending<LayoutRegion> { it.width.toDouble()*it.height }.thenBy { it.group.id })
