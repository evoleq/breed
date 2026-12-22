package org.evoleq.breed.lab

import evoleq.toolkit.evolution.Evolve
import evoleq.toolkit.evolution.Flow
import evoleq.toolkit.evolution.IdTransition
import org.evoleq.breed.core.Command
import org.evoleq.breed.core.Cooperation
import org.evoleq.breed.core.Event
import org.evoleq.breed.core.Participant
import org.evoleq.breed.core.Transition
import org.evoleq.breed.core.evolve

internal interface ApprovalInput
internal data class ApprovalRequested(val approval: Approval, val eventId: String) : ApprovalInput

internal fun decideApproval(snapshot: Cooperation, request: ApprovalRequested, human: Participant): Transition =
    evolve(snapshot, Event(
        snapshot.mission, request.eventId, request.approval.revision,
        human, Command.Approve(request.approval.targetId)
    ))

internal fun demoApprovalFlow(human: Participant) = Flow<Cooperation, ApprovalInput, Transition> {
    on<ApprovalRequested> { snapshot, request ->
        Evolve(snapshot, decideApproval(snapshot, request, human))
    }
    otherwise(IdTransition())
}

internal fun List<Transition>.submittedDecision(): Transition {
    check(size == 1) { "Submitted approval requires exactly one decision" }
    return single()
}
