package org.evoleq.breed.lab.ui

import evoleq.toolkit.evolution.Evolve
import evoleq.toolkit.evolution.Flow

internal data class GroupTitleRequestId(val value: String)
internal data class GroupTitleEnvironment(val viewId: String, val declaredIds: Set<String>, val visibleIds: Set<String>, val available: Boolean = true)
internal data class GroupTitleIntent(val requestId: GroupTitleRequestId, val change: GroupTitleChange, val context: AssignmentContext)
internal enum class GroupTitleOutcome { Saved, DefiniteFailure, Uncertain }
internal data class PendingGroupTitle(val intent: GroupTitleIntent, val uncertain: Boolean = false)
internal fun GraphPositionState.groupTitleBusy() = pendingGroupTitle != null

/** Request ownership and layout transaction prerequisites, shared with the host before observation. */
internal fun currentGroupTitleRequest(state: GraphPositionState, action: GraphPositionAction.RenameGroup): Boolean {
    val id = action.requestId ?: return false
    return id.value.isNotBlank() && id !in state.completedGroupTitleRequests && !state.groupTitleBusy() &&
        state.assignmentReady && state.pendingAssignment == null && state.assignmentConfirmation == null &&
        state.pendingGroupCreation == null && state.pendingDetaches.isEmpty() &&
        action.expected == state.assignmentContext()
}

/** Host integration is deferred: this bridge explicitly refuses the description without IO. */
internal fun unsupportedGroupTitleCommand(command: GraphPositionCommand.PersistGroupTitle) =
    GraphPositionAction.GroupTitleCompleted(command.intent, GroupTitleOutcome.DefiniteFailure)

/**
 * Admit with the existing pure decision, describe one write, then accept only an exact receipt.
 * Environment is current caller evidence (including settled external write queues); absent evidence
 * disables requests. Completed identities are retained for this state owner's lifetime, including
 * Install. A fresh owner requires a fresh host identity namespace; this is not global exactly-once.
 * Uncertainty is sticky for ordinary receipts; only explicit recoverGroupTitle may retire it.
 */
internal fun groupTitleFlow(environment: GroupTitleEnvironment?) = Flow<GraphPositionState, GraphPositionAction, GraphPositionCommand> {
    on<GraphPositionAction.RenameGroup> { state, action ->
        if (environment == null || !currentGroupTitleRequest(state, action)) return@on Evolve(state)
        val id = action.requestId!!
        when (val decision = decideGroupTitle(state, environment.viewId, action.target, action.text,
            environment.declaredIds, environment.visibleIds, environment.available)) {
            is GroupTitleDecision.Accepted -> {
                val intent = GroupTitleIntent(id, decision.change, state.assignmentContext())
                Evolve(state.copy(pendingGroupTitle = PendingGroupTitle(intent)),
                    GraphPositionCommand.PersistGroupTitle(intent))
            }
            else -> Evolve(state)
        }
    }
    on<GraphPositionAction.GroupTitleCompleted> { state, action ->
        Evolve(groupTitleStateAfterReceipt(state, action) ?: state)
    }
}

/** One receipt authority shared by the Flow and the host's feedback admission evidence. */
internal fun groupTitleStateAfterReceipt(state: GraphPositionState,
    action: GraphPositionAction.GroupTitleCompleted): GraphPositionState? {
    val pending = state.pendingGroupTitle
    if (pending == null || pending.uncertain || pending.intent != action.intent ||
        pending.intent.context != state.assignmentContext()) return null
    return when (action.outcome) {
        GroupTitleOutcome.Uncertain -> state.copy(pendingGroupTitle = pending.copy(uncertain = true))
        GroupTitleOutcome.DefiniteFailure -> state.copy(pendingGroupTitle = null,
            completedGroupTitleRequests = state.completedGroupTitleRequests + pending.intent.requestId)
        GroupTitleOutcome.Saved -> state.copy(pendingGroupTitle = null,
            completedGroupTitleRequests = state.completedGroupTitleRequests + pending.intent.requestId,
            groupTitles = state.groupTitles + (pending.intent.change.target.groupId to pending.intent.change.title))
    }
}
