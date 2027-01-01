package org.evoleq.breed.lab.ui

internal sealed interface NodeDragLimit {
    data object Free : NodeDragLimit
    data class Group(val id: String,val bounds: GraphBounds) : NodeDragLimit
    data object Unavailable : NodeDragLimit
}
internal data class NodeDragSnapshot(val id: String,val origin: GraphBounds,val limit: NodeDragLimit)
internal enum class NodeDropProblem { OUTSIDE_GROUP, GROUP_UNAVAILABLE }

internal fun GraphBounds.finiteGeometry() = x.isFinite() && y.isFinite() && width.isFinite() &&
    height.isFinite() && width>0f && height>0f && (x+width).isFinite() && (y+height).isFinite()

internal fun captureNodeDrag(id: String,state: GraphPositionState,origin: GraphBounds): NodeDragSnapshot {
    val membership=state.memberships[id]
    val limit=when(membership) {
        LayoutMembership.Free -> NodeDragLimit.Free
        is LayoutMembership.Group -> state.groupBounds[membership.id]?.let { NodeDragLimit.Group(membership.id,it) }
            ?: NodeDragLimit.Unavailable
        null -> NodeDragLimit.Unavailable
    }
    return NodeDragSnapshot(id,origin,limit)
}

/** Full node containment, inclusive boundary. This decides a proposed drop without effects. */
internal fun nodeDropProblem(drag: NodeDragSnapshot,point: LayoutPoint): NodeDropProblem? = when(val limit=drag.limit) {
    NodeDragLimit.Free -> null
    NodeDragLimit.Unavailable -> NodeDropProblem.GROUP_UNAVAILABLE
    is NodeDragLimit.Group -> if(limit.bounds.contains(point) &&
        limit.bounds.contains(LayoutPoint(point.x+drag.origin.width,point.y+drag.origin.height))) null
        else NodeDropProblem.OUTSIDE_GROUP
}
