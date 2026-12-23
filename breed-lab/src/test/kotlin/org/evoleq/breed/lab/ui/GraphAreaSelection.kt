package org.evoleq.breed.lab.ui

import evoleq.toolkit.evolution.Evolution
import evoleq.toolkit.evolution.Flow
import evoleq.toolkit.evolution.IdTransition
import kotlin.math.*

internal sealed interface AreaSelection {
    data object Inactive : AreaSelection
    data class Dragging(val anchor: LayoutPoint,val current: LayoutPoint) : AreaSelection
    data class Ready(val bounds: GraphBounds,val nodeIds: Set<String>) : AreaSelection
}
internal sealed interface AreaAction {
    data class Begin(val point: LayoutPoint) : AreaAction
    data class Extend(val point: LayoutPoint) : AreaAction
    data class Finish(val nodes: Map<String,GraphBounds>) : AreaAction
    data object Dismiss : AreaAction
}
private fun normalizedArea(a: LayoutPoint,b: LayoutPoint) =
    GraphBounds(min(a.x,b.x),min(a.y,b.y),abs(a.x-b.x),abs(a.y-b.y))
private fun LayoutPoint.finite() = x.isFinite() && y.isFinite()

internal fun areaBounds(selection: AreaSelection): GraphBounds? = when(selection) {
    AreaSelection.Inactive -> null
    is AreaSelection.Dragging -> normalizedArea(selection.anchor,selection.current)
    is AreaSelection.Ready -> selection.bounds
}
/** Full containment, inclusive boundary. A group's ownership is neither queried nor changed. */
internal fun areaNodeIds(selection: AreaSelection,nodes: Map<String,GraphBounds>): Set<String> = when(selection) {
    AreaSelection.Inactive -> emptySet()
    is AreaSelection.Ready -> selection.nodeIds
    is AreaSelection.Dragging -> {
        val bounds=normalizedArea(selection.anchor,selection.current)
        nodes.filterValues { node -> bounds.contains(LayoutPoint(node.x,node.y)) &&
            bounds.contains(LayoutPoint(node.x+node.width,node.y+node.height)) }.keys.toSet()
    }
}

/** Transient view state only. The command type excludes persistence and execution effects. */
internal fun graphAreaFlow() = Flow<AreaSelection,AreaAction,Nothing> {
    on<AreaAction.Begin> { state,action ->
        Evolution<AreaSelection,Nothing>(if(action.point.finite()) AreaSelection.Dragging(action.point,action.point) else state,emptyList())
    }
    on<AreaAction.Extend> { state,action ->
        val bounds=(state as? AreaSelection.Dragging)?.let { normalizedArea(it.anchor,action.point) }
        Evolution<AreaSelection,Nothing>(if(state is AreaSelection.Dragging && action.point.finite() &&
            bounds?.width?.isFinite()==true && bounds.height.isFinite()) state.copy(current=action.point) else state,emptyList())
    }
    on<AreaAction.Finish> { state,action ->
        val bounds=areaBounds(state)
        Evolution<AreaSelection,Nothing>(if(state is AreaSelection.Dragging && bounds!=null) {
            if(bounds.width>0f && bounds.height>0f) AreaSelection.Ready(bounds,areaNodeIds(state,action.nodes))
            else AreaSelection.Inactive
        } else state,emptyList())
    }
    on<AreaAction.Dismiss> { _,_ -> Evolution<AreaSelection,Nothing>(AreaSelection.Inactive,emptyList()) }
    otherwise(IdTransition())
}
