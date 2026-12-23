package org.evoleq.breed.lab.ui

import evoleq.toolkit.evolution.Evolve
import evoleq.toolkit.evolution.Flow
import evoleq.toolkit.evolution.IdTransition

internal data class PendingDetach(val requestId: String, val group: LayoutMembership.Group)
internal data class GraphPositionState(
    val positions: Map<String, LayoutPoint>,
    val memberships: Map<String, LayoutMembership> = emptyMap(),
    val pendingDetaches: Map<String, PendingDetach> = emptyMap(),
)
internal sealed interface GraphPositionAction {
    data class Install(
        val positions: Map<String, LayoutPoint>,
        val memberships: Map<String, LayoutMembership> = emptyMap(),
    ) : GraphPositionAction
    data class Move(val id: String, val delta: LayoutPoint) : GraphPositionAction
    data class Cancel(val id: String, val origin: LayoutPoint) : GraphPositionAction
    data class Translate(val origins: Map<String, LayoutPoint>, val delta: LayoutPoint) : GraphPositionAction
    data class DropSet(val ids: Set<String>) : GraphPositionAction
    data class Drop(val id: String) : GraphPositionAction
    data class Detach(val id: String, val requestId: String) : GraphPositionAction
    data class DetachWritten(val id: String, val requestId: String) : GraphPositionAction
    data class DetachFailed(val id: String, val requestId: String) : GraphPositionAction
}
internal sealed interface GraphPositionCommand {
    data class PersistNodes(val positions: Map<String, LayoutPoint>) : GraphPositionCommand
    data class PersistNode(val id: String, val point: LayoutPoint) : GraphPositionCommand
    data class PersistDetach(val id: String, val point: LayoutPoint, val requestId: String) : GraphPositionCommand
}

private fun LayoutPoint.finite() = x.isFinite() && y.isFinite()

private fun positionChanges() = Flow<GraphPositionState, GraphPositionAction, GraphPositionCommand> {
    on<GraphPositionAction.Install> { _, action ->
        require(action.positions.values.all { it.finite() })
        require(action.memberships.keys.all { it in action.positions })
        Evolve(GraphPositionState(action.positions.toMap(), action.memberships.toMap()))
    }
    on<GraphPositionAction.Translate> { state, action ->
        val translated = action.origins.mapValues { (_, p) -> LayoutPoint(p.x+action.delta.x,p.y+action.delta.y) }
        Evolve(if (translated.isNotEmpty() && translated.keys.all { it in state.positions } &&
            translated.values.all { it.finite() }) state.copy(positions=state.positions+translated) else state)
    }
    on<GraphPositionAction.Move> { state, action ->
        val origin = state.positions[action.id]
        val destination = origin?.let { LayoutPoint(it.x + action.delta.x, it.y + action.delta.y) }
        Evolve(if (destination?.finite() == true) state.copy(positions = state.positions + (action.id to destination)) else state)
    }
    on<GraphPositionAction.Cancel> { state, action ->
        Evolve(if (action.id in state.positions && action.origin.finite())
            state.copy(positions = state.positions + (action.id to action.origin)) else state)
    }
}

private fun positionPersistence() = Flow<GraphPositionState, GraphPositionAction, GraphPositionCommand> {
    on<GraphPositionAction.DropSet> { state, action ->
        if (action.ids.isEmpty() || action.ids.any { it !in state.positions }) Evolve(state)
        else Evolve(state, GraphPositionCommand.PersistNodes(state.positions.filterKeys { it in action.ids }))
    }
    on<GraphPositionAction.Drop> { state, action ->
        val point = state.positions[action.id]
        if (point == null) Evolve(state)
        else Evolve(state, GraphPositionCommand.PersistNode(action.id, point))
    }
}

private fun membershipChanges() = Flow<GraphPositionState, GraphPositionAction, GraphPositionCommand> {
    on<GraphPositionAction.Detach> { state, action ->
        val point = state.positions[action.id]
        val membership = state.memberships[action.id]
        if (point == null || membership !is LayoutMembership.Group ||
            action.id in state.pendingDetaches || action.requestId.isBlank()) Evolve(state)
        else Evolve(
            state.copy(pendingDetaches = state.pendingDetaches + (action.id to PendingDetach(action.requestId, membership))),
            GraphPositionCommand.PersistDetach(action.id, point, action.requestId),
        )
    }
    on<GraphPositionAction.DetachWritten> { state, action ->
        val pending = state.pendingDetaches[action.id]
        if (pending?.requestId != action.requestId) Evolve(state)
        else Evolve(state.copy(
            memberships = if (state.memberships[action.id] == pending.group)
                state.memberships + (action.id to LayoutMembership.Free) else state.memberships,
            pendingDetaches = state.pendingDetaches - action.id,
        ))
    }
    on<GraphPositionAction.DetachFailed> { state, action ->
        Evolve(if (state.pendingDetaches[action.id]?.requestId == action.requestId)
            state.copy(pendingDetaches = state.pendingDetaches - action.id) else state)
    }
}

/** Domain transitions return immutable state and descriptions; the host interprets writes. */
internal fun graphPositionFlow() = Flow<GraphPositionState, GraphPositionAction, GraphPositionCommand> {
    include(positionChanges())
    include(positionPersistence())
    include(membershipChanges())
    otherwise(IdTransition())
}
