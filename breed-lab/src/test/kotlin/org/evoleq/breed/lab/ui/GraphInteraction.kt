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
    val labelOwners: Map<String,String> = emptyMap(),
)
private fun distanceToSegment(p: LayoutPoint,a: LayoutPoint,b: LayoutPoint): Float {
    val dx=b.x-a.x; val dy=b.y-a.y
    val length=dx*dx+dy*dy
    val t=if(length==0f) 0f else (((p.x-a.x)*dx+(p.y-a.y)*dy)/length).coerceIn(0f,1f)
    return hypot(p.x-a.x-t*dx,p.y-a.y-t*dy)
}
/** Raw identity is separate from menu ownership. Lists follow actual descending paint order. */
internal sealed interface GraphHit {
    data class Node(val id: String) : GraphHit
    data class Group(val id: String) : GraphHit
    data class Edge(val id: String) : GraphHit
    data class Label(val id: String, val owner: String) : GraphHit
}
internal fun graphHitsAt(scene: GraphHitScene, point: LayoutPoint, tolerance: Float): List<GraphHit> =
    scene.nodes.entries.reversed().filter { it.value.contains(point) }.map { GraphHit.Node(it.key) } +
        scene.labels.entries.reversed().filter { it.value.contains(point) }.map { GraphHit.Label(it.key,scene.labelOwners[it.key] ?: it.key) } +
        scene.edges.entries.reversed().filter { (_,path) ->
            path.zipWithNext().any { (a,b) -> distanceToSegment(point,a,b)<=tolerance }
        }.map { GraphHit.Edge(it.key) } +
        scene.groups.entries.reversed().filter { it.value.contains(point) }.map { GraphHit.Group(it.key) }

/** Click menus retain label → owning edge resolution. Empty hit collection means background. */
internal fun graphTargetAt(scene: GraphHitScene, point: LayoutPoint, tolerance: Float): GraphTarget =
    when(val hit=graphHitsAt(scene,point,tolerance).firstOrNull()) {
        is GraphHit.Node -> GraphTarget.Node(hit.id)
        is GraphHit.Group -> GraphTarget.Group(hit.id)
        is GraphHit.Edge -> GraphTarget.Edge(hit.id)
        is GraphHit.Label -> GraphTarget.Edge(hit.owner)
        null -> GraphTarget.Background
    }

/** A gesture captures immutable origins once. Group membership never changes as a side effect of moving. */
internal fun dragOrigins(target: GraphTarget,state: GraphPositionState): Map<String,LayoutPoint> = when(target) {
    is GraphTarget.Node -> state.positions.filterKeys { it==target.id }
    is GraphTarget.Group -> {
        val members=state.memberships.filterValues { it==LayoutMembership.Group(target.id) }.keys
        if(members.any { it in state.pendingDetaches }) emptyMap() else state.positions.filterKeys { it in members }
    }
    is GraphTarget.Edge, GraphTarget.Area, GraphTarget.Background -> emptyMap()
}
