package org.evoleq.breed.lab.ui

import evoleq.toolkit.evolution.Evolve
import evoleq.toolkit.evolution.Flow
import evoleq.toolkit.evolution.IdTransition

internal data class PendingDetach(val requestId: String, val group: LayoutMembership.Group)
internal data class GraphPositionState(
    val positions: Map<String, LayoutPoint>,
    val memberships: Map<String, LayoutMembership> = emptyMap(),
    val pendingDetaches: Map<String, PendingDetach> = emptyMap(),
    val groupBounds: Map<String, GraphBounds> = emptyMap(),
    val dropProblem: NodeDropProblem? = null,
    val groupTitles: Map<String,String> = emptyMap(),
    val pendingGroupCreation: PendingGroupCreation? = null,
    val groupCreationProblem: GroupCreationProblem? = null,
    val assignmentReady: Boolean = false,
    val assignmentRequests: Set<String> = emptySet(),
    val pendingAssignment: PendingAssignment? = null,
    val assignmentConfirmation: GraphPositionAction.Assign? = null,
    val assignmentProblem: AssignmentProblem? = null,
    val pendingGroupTitle: PendingGroupTitle? = null,
    val completedGroupTitleRequests: Set<GroupTitleRequestId> = emptySet(),
)
internal sealed interface GraphPositionAction {
    data class RenameGroup(val requestId: GroupTitleRequestId?, val target: GroupTitleTarget, val text: String, val expected: AssignmentContext) : GraphPositionAction
    data class GroupTitleCompleted(val intent: GroupTitleIntent, val outcome: GroupTitleOutcome) : GraphPositionAction
    data class Assign(val node: String, val target: String, val requestId: String,
        val expected: AssignmentContext) : GraphPositionAction
    data class ConfirmAssignment(val requestId: String) : GraphPositionAction
    data class CancelAssignment(val requestId: String) : GraphPositionAction
    data class AssignmentWritten(val requestId: String) : GraphPositionAction
    data class AssignmentFailed(val requestId: String) : GraphPositionAction
    data class Install(
        val positions: Map<String, LayoutPoint>,
        val memberships: Map<String, LayoutMembership> = emptyMap(),
        val groupBounds: Map<String, GraphBounds> = emptyMap(),
        val groupTitles: Map<String,String> = emptyMap(),
    ) : GraphPositionAction
    data class CreateGroup(val id: String,val title: String,val nodeIds: Set<String>,val requestId: String) : GraphPositionAction
    data class GroupCreationWritten(val requestId: String) : GraphPositionAction
    data class GroupCreationFailed(val requestId: String) : GraphPositionAction
    data class Move(val id: String, val delta: LayoutPoint) : GraphPositionAction
    data class Cancel(val id: String, val origin: LayoutPoint) : GraphPositionAction
    data class Translate(val origins: Map<String, LayoutPoint>, val delta: LayoutPoint, val groupOrigins: Map<String,GraphBounds> = emptyMap()) : GraphPositionAction
    data class FinishNode(val drag: NodeDragSnapshot) : GraphPositionAction
    data class DropSet(val ids: Set<String>) : GraphPositionAction
    data class Drop(val id: String) : GraphPositionAction
    data class Detach(val id: String, val requestId: String) : GraphPositionAction
    data class DetachWritten(val id: String, val requestId: String) : GraphPositionAction
    data class DetachFailed(val id: String, val requestId: String) : GraphPositionAction
}
internal sealed interface GraphPositionCommand {
    data class RecoverGroupTitle(val reloadId: Long, val intent: GroupTitleIntent) : GraphPositionCommand
    data class PersistGroupTitle(val intent: GroupTitleIntent) : GraphPositionCommand
    data class PersistAssignment(val assignment: PendingAssignment) : GraphPositionCommand
    data class PersistGroupCreation(val creation: PendingGroupCreation) : GraphPositionCommand
    data class PersistNodes(val positions: Map<String, LayoutPoint>, val groupBounds: Map<String, GraphBounds> = emptyMap()) : GraphPositionCommand
    data class PersistNode(val id: String, val point: LayoutPoint) : GraphPositionCommand
    data class PersistDetach(val id: String, val point: LayoutPoint, val requestId: String,
        val positions: Map<String,LayoutPoint> = emptyMap(), val groupBounds: Map<String,GraphBounds> = emptyMap()) : GraphPositionCommand
}

private fun LayoutPoint.finite() = x.isFinite() && y.isFinite()

/** Single Install authority, also used by correlated storage recovery. Null means refused. */
internal fun installGraphPositionLayout(state: GraphPositionState, action: GraphPositionAction.Install): GraphPositionState? {
    if (state.groupTitleBusy()) return null
    if (state.pendingAssignment != null || state.pendingGroupCreation != null || state.pendingDetaches.isNotEmpty()) return null
    require(action.positions.values.all { it.finite() })
    require(action.memberships.keys.all { it in action.positions })
    require(action.groupBounds.values.all { it.finiteGeometry() })
    require(action.groupTitles.all { (id,title) -> id.isNotBlank() && title.isNotBlank() && id in action.groupBounds })
    return GraphPositionState(action.positions.toMap(), action.memberships.toMap(),
        groupBounds=action.groupBounds.toMap(),groupTitles=action.groupTitles.toMap(), assignmentReady=true,
        completedGroupTitleRequests=state.completedGroupTitleRequests)
}

private fun positionChanges() = Flow<GraphPositionState, GraphPositionAction, GraphPositionCommand> {
    on<GraphPositionAction.Install> { state, action ->
        Evolve(installGraphPositionLayout(state, action) ?: state)
    }
    on<GraphPositionAction.Translate> { state, action ->
        if (state.groupTitleBusy()) return@on Evolve(state)
        if (state.pendingAssignment != null || state.pendingGroupCreation != null) return@on Evolve(state)
        val translated = action.origins.mapValues { (_, p) -> LayoutPoint(p.x+action.delta.x,p.y+action.delta.y) }
        val boundaries=action.groupOrigins.mapValues { (_,b) -> b.copy(x=b.x+action.delta.x,y=b.y+action.delta.y) }
        Evolve(if (translated.isNotEmpty() && translated.keys.all { it in state.positions } &&
            translated.values.all { it.finite() } && boundaries.keys.all { it in state.groupBounds } &&
            boundaries.values.all { it.finiteGeometry() }) state.copy(
                positions=state.positions+translated,groupBounds=state.groupBounds+boundaries,dropProblem=null,assignmentProblem=null) else state)
    }
    on<GraphPositionAction.Move> { state, action ->
        if (state.groupTitleBusy()) return@on Evolve(state)
        if (state.pendingAssignment != null || state.pendingGroupCreation != null) return@on Evolve(state)
        val origin = state.positions[action.id]
        val destination = origin?.let { LayoutPoint(it.x + action.delta.x, it.y + action.delta.y) }
        Evolve(if (destination?.finite() == true) state.copy(positions = state.positions + (action.id to destination), dropProblem=null, assignmentProblem=null) else state)
    }
    on<GraphPositionAction.Cancel> { state, action ->
        if (state.groupTitleBusy()) return@on Evolve(state)
        if (state.pendingAssignment != null || state.pendingGroupCreation != null) return@on Evolve(state)
        Evolve(if (action.id in state.positions && action.origin.finite())
            state.copy(positions = state.positions + (action.id to action.origin)) else state)
    }
}

private fun positionPersistence() = Flow<GraphPositionState, GraphPositionAction, GraphPositionCommand> {
    on<GraphPositionAction.DropSet> { state, action ->
        if (state.groupTitleBusy()) return@on Evolve(state)
        if (state.pendingAssignment != null || state.pendingGroupCreation != null) return@on Evolve(state)
        if (action.ids.isEmpty() || action.ids.any { it !in state.positions }) Evolve(state)
        else Evolve(state.copy(dropProblem=null,assignmentProblem=null), GraphPositionCommand.PersistNodes(
            if(state.groupBounds.isEmpty()) state.positions.filterKeys { it in action.ids } else state.positions,
            state.groupBounds))
    }
    on<GraphPositionAction.Drop> { state, action ->
        if (state.groupTitleBusy()) return@on Evolve(state)
        if (state.pendingAssignment != null || state.pendingGroupCreation != null) return@on Evolve(state)
        val point = state.positions[action.id]
        if (point == null) Evolve(state)
        else Evolve(state.copy(dropProblem=null,assignmentProblem=null), GraphPositionCommand.PersistNode(action.id, point))
    }
}

private fun membershipChanges() = Flow<GraphPositionState, GraphPositionAction, GraphPositionCommand> {
    on<GraphPositionAction.Detach> { state, action ->
        if (state.groupTitleBusy()) return@on Evolve(state)
        if (state.pendingAssignment != null || state.pendingGroupCreation != null) return@on Evolve(state)
        val point = state.positions[action.id]
        val membership = state.memberships[action.id]
        if (point == null || membership !is LayoutMembership.Group ||
            action.id in state.pendingDetaches || action.requestId.isBlank()) Evolve(state)
        else Evolve(
            state.copy(pendingDetaches = state.pendingDetaches + (action.id to PendingDetach(action.requestId, membership)),dropProblem=null,assignmentProblem=null),
            GraphPositionCommand.PersistDetach(action.id, point, action.requestId,
                if(state.groupBounds.isEmpty()) emptyMap() else state.positions,state.groupBounds),
        )
    }
    on<GraphPositionAction.DetachWritten> { state, action ->
        if (state.groupTitleBusy()) return@on Evolve(state)
        val pending = state.pendingDetaches[action.id]
        if (pending?.requestId != action.requestId) Evolve(state)
        else Evolve(state.copy(
            memberships = if (state.memberships[action.id] == pending.group)
                state.memberships + (action.id to LayoutMembership.Free) else state.memberships,
            pendingDetaches = state.pendingDetaches - action.id,
        ))
    }
    on<GraphPositionAction.DetachFailed> { state, action ->
        if (state.groupTitleBusy()) return@on Evolve(state)
        Evolve(if (state.pendingDetaches[action.id]?.requestId == action.requestId)
            state.copy(pendingDetaches = state.pendingDetaches - action.id) else state)
    }
}

private fun constrainedNodeDrops() = Flow<GraphPositionState,GraphPositionAction,GraphPositionCommand> {
    on<GraphPositionAction.FinishNode> { state,action ->
        if (state.groupTitleBusy()) return@on Evolve(state)
        if (state.pendingAssignment != null || state.pendingGroupCreation != null) return@on Evolve(state)
        val point=state.positions[action.drag.id]
        if(point==null) Evolve(state)
        else {
            val problem=nodeDropProblem(action.drag,point)
            if(problem==null) Evolve(state.copy(dropProblem=null,assignmentProblem=null),GraphPositionCommand.PersistNodes(state.positions,state.groupBounds))
            else Evolve(state.copy(positions=state.positions+(action.drag.id to LayoutPoint(action.drag.origin.x,action.drag.origin.y)),dropProblem=problem,assignmentProblem=null))
        }
    }
}

/** Domain transitions return immutable state and descriptions; the host interprets writes. */
internal fun graphPositionFlow(titleEnvironment: GroupTitleEnvironment? = null) = Flow<GraphPositionState, GraphPositionAction, GraphPositionCommand> {
    include(groupTitleFlow(titleEnvironment))
    include(positionChanges())
    include(positionPersistence())
    include(constrainedNodeDrops())
    include(membershipChanges())
    include(groupCreationFlow())
    include(assignmentFlow())
    otherwise(IdTransition())
}
