package org.evoleq.breed.lab.ui

import kotlin.math.*

internal sealed interface GraphTarget {
    data class Node(val id: String) : GraphTarget
    data class Group(val id: String) : GraphTarget
    data class Edge(val id: String) : GraphTarget
    data object Area : GraphTarget
    data object Background : GraphTarget
}
internal data class GraphBounds(val x: Float,val y: Float,val width: Float,val height: Float) {
    fun contains(point: LayoutPoint) = point.x >= x && point.x <= x+width && point.y >= y && point.y <= y+height
}
internal data class GraphHitScene(
    val nodes: Map<String,GraphBounds>,
    val groups: Map<String,GraphBounds>,
    val edges: Map<String,List<LayoutPoint>>,
    val labels: Map<String,GraphBounds> = emptyMap(),
)
private fun distanceToSegment(p: LayoutPoint,a: LayoutPoint,b: LayoutPoint): Float {
    val dx=b.x-a.x; val dy=b.y-a.y
    val length=dx*dx+dy*dy
    val t=if(length==0f) 0f else (((p.x-a.x)*dx+(p.y-a.y)*dy)/length).coerceIn(0f,1f)
    return hypot(p.x-a.x-t*dx,p.y-a.y-t*dy)
}
/** Topmost node → label/edge → group → canvas. Tolerance is supplied in world units. */
internal fun graphTargetAt(scene: GraphHitScene,point: LayoutPoint,tolerance: Float): GraphTarget =
    scene.nodes.entries.reversed().firstOrNull { it.value.contains(point) }?.let { GraphTarget.Node(it.key) }
        ?: scene.labels.entries.reversed().firstOrNull { it.value.contains(point) }?.let { GraphTarget.Edge(it.key) }
        ?: scene.edges.entries.reversed().firstOrNull { (_,path) ->
            path.zipWithNext().any { (a,b) -> distanceToSegment(point,a,b)<=tolerance }
        }?.let { GraphTarget.Edge(it.key) }
        ?: scene.groups.entries.reversed().firstOrNull { it.value.contains(point) }?.let { GraphTarget.Group(it.key) }
        ?: GraphTarget.Background

/** A gesture captures immutable origins once. Group membership never changes as a side effect of moving. */
internal fun dragOrigins(target: GraphTarget,state: GraphPositionState): Map<String,LayoutPoint> = when(target) {
    is GraphTarget.Node -> state.positions.filterKeys { it==target.id }
    is GraphTarget.Group -> {
        val members=state.memberships.filterValues { it==LayoutMembership.Group(target.id) }.keys
        if(members.any { it in state.pendingDetaches }) emptyMap() else state.positions.filterKeys { it in members }
    }
    is GraphTarget.Edge, GraphTarget.Area, GraphTarget.Background -> emptyMap()
}
