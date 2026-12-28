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

/** Matching receipt owns preparation and commit. A failed policy never installs layout or
 * discards drafts; its failure receipt is committed while the pending id still matches.
 * The host supplies one atomic state publication, with no storage commands.
 */
internal fun completeTitleReload(state: GraphReloadState, id: Long, completion: GraphReloadCompletion,
    titles: TitleOwner, scope: String,
    flow: Flow<GraphReloadState, GraphReloadAction, GraphReloadCommand> = graphReloadFlow(),
    commit: (GraphReloadState, TitleOwner, GraphLayout?) -> Unit) {
    if (state.pending != id) return
    fun terminal(result: GraphReloadCompletion) {
        commit(flow.evolve(state, GraphReloadAction.Finished(id, result)).state, titles, null)
    }
    if (completion !is GraphReloadCompletion.Success) { terminal(completion); return }
    val result = flow.evolve(state, GraphReloadAction.Finished(id, completion))
    val install = result.commands.filterIsInstance<GraphReloadCommand.Install>().singleOrNull { it.id == id }
    if (install == null) { commit(result.state, titles, null); return }
    val restored = try {
        resetTitles(titles, scope)
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        terminal(GraphReloadCompletion.Cancelled)
        throw cancelled
    } catch (failure: Exception) {
        terminal(GraphReloadCompletion.Failure)
        throw failure
    }
    if (restored.publication.failure != null) { terminal(GraphReloadCompletion.Failure); return }
    commit(result.state, restored, install.layout)
}
