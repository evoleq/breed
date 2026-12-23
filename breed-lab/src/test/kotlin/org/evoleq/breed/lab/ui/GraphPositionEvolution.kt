package org.evoleq.breed.lab.ui

import evoleq.toolkit.evolution.Evolve
import evoleq.toolkit.evolution.Flow
import evoleq.toolkit.evolution.IdTransition

internal data class GraphPositionState(val positions: Map<String, LayoutPoint>)
internal sealed interface GraphPositionAction {
    data class Install(val positions: Map<String, LayoutPoint>) : GraphPositionAction
    data class Move(val id: String, val delta: LayoutPoint) : GraphPositionAction
    data class Cancel(val id: String, val origin: LayoutPoint) : GraphPositionAction
    data class Drop(val id: String) : GraphPositionAction
}
internal sealed interface GraphPositionCommand {
    data class PersistNode(val id: String, val point: LayoutPoint) : GraphPositionCommand
}

private fun LayoutPoint.finite() = x.isFinite() && y.isFinite()

private fun positionChanges() = Flow<GraphPositionState, GraphPositionAction, GraphPositionCommand> {
    on<GraphPositionAction.Install> { _, action ->
        require(action.positions.values.all { it.finite() })
        Evolve(GraphPositionState(action.positions.toMap()))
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
    on<GraphPositionAction.Drop> { state, action ->
        val point = state.positions[action.id]
        if (point == null) Evolve(state)
        else Evolve(state, GraphPositionCommand.PersistNode(action.id, point))
    }
}

/** Domain transitions return immutable state and descriptions; the host interprets writes. */
internal fun graphPositionFlow() = Flow<GraphPositionState, GraphPositionAction, GraphPositionCommand> {
    include(positionChanges())
    include(positionPersistence())
    otherwise(IdTransition())
}
