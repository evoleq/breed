package org.evoleq.breed.lab.ui

/** A gesture captures immutable origins once. Group membership never changes as a side effect of moving. */
internal fun dragOrigins(target: GraphTarget,state: GraphPositionState): Map<String,LayoutPoint> = when(target) {
    is GraphTarget.Node -> state.positions.filterKeys { it==target.id }
    is GraphTarget.Group -> {
        val members=state.memberships.filterValues { it==LayoutMembership.Group(target.id) }.keys
        if(members.any { it in state.pendingDetaches }) emptyMap() else state.positions.filterKeys { it in members }
    }
    is GraphTarget.Edge, GraphTarget.Area, GraphTarget.Background -> emptyMap()
}
