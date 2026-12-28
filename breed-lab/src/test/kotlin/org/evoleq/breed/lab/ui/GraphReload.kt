package org.evoleq.breed.lab.ui

import evoleq.toolkit.evolution.Evolution
import evoleq.toolkit.evolution.Flow
import evoleq.toolkit.evolution.IdTransition

/** Gallery owner only: admission is synchronous; IO never owns the UI thread. */
internal data class GraphReloadState(val pending: Long? = null, val problem: String? = null)
/** Breed prerequisites, evaluated synchronously before a read is launched. */
internal enum class GraphReloadAdmission {
    Ready, NotReady, Closing, Assignment, PendingDetach, AssignmentConfirmation, GroupCreation, Gesture, Context, LayoutSave
}
internal sealed interface GraphReloadCompletion {
    data class Success(val layout: GraphLayout) : GraphReloadCompletion
    data object Failure : GraphReloadCompletion
    data object Cancelled : GraphReloadCompletion
}
internal sealed interface GraphReloadAction {
    data class Request(val id: Long, val admission: GraphReloadAdmission) : GraphReloadAction
    data class Finished(val id: Long, val completion: GraphReloadCompletion) : GraphReloadAction
}
internal sealed interface GraphReloadCommand {
    data class Read(val id: Long) : GraphReloadCommand
    data class Install(val id: Long, val layout: GraphLayout) : GraphReloadCommand
}
internal fun graphEditingAllowed(state: GraphReloadState) = state.pending == null
internal fun graphReloadFlow() = Flow<GraphReloadState, GraphReloadAction, GraphReloadCommand> {
    on<GraphReloadAction.Request> { state, action ->
        if(state.pending != null || action.admission != GraphReloadAdmission.Ready) Evolution(state, emptyList())
        else Evolution(GraphReloadState(action.id), listOf(GraphReloadCommand.Read(action.id)))
    }
    on<GraphReloadAction.Finished> { state, action ->
        if(state.pending != action.id) Evolution(state, emptyList())
        else when(val completion = action.completion) {
            is GraphReloadCompletion.Success -> Evolution(GraphReloadState(),
                listOf(GraphReloadCommand.Install(action.id, completion.layout)))
            GraphReloadCompletion.Failure -> Evolution(GraphReloadState(problem="Reload fehlgeschlagen"), emptyList())
            GraphReloadCompletion.Cancelled -> Evolution(GraphReloadState(problem="Reload abgebrochen"), emptyList())
        }
    }
    otherwise(IdTransition())
}
internal fun validReloadLayout(layout: GraphLayout, scope: String, nodes: Set<String>, declaredGroups: Set<String>): Boolean {
    val groups = declaredGroups + layout.groupTitles.keys
    return layout.viewId == scope && layout.positions.keys == nodes && layout.memberships.keys == nodes &&
        layout.positions.values.all { it.x.isFinite() && it.y.isFinite() } &&
        layout.memberships.values.all { it == LayoutMembership.Free || (it as LayoutMembership.Group).id in groups } &&
        layout.groupBounds.keys.all { it in groups } && layout.groupBounds.values.all { it.finiteGeometry() } &&
        layout.groupTitles.all { (id, title) -> id.isNotBlank() && title.isNotBlank() && id in layout.groupBounds }
}
