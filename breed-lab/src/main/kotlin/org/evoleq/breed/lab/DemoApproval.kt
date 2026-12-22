package org.evoleq.breed.lab

import evoleq.toolkit.evolution.Evolve
import evoleq.toolkit.evolution.Flow
import evoleq.toolkit.evolution.IdTransition
import evoleq.toolkit.evolution.Transition
import evoleq.toolkit.evolution.times
import org.evoleq.breed.core.Command
import org.evoleq.breed.core.Cooperation
import org.evoleq.breed.core.Event
import org.evoleq.breed.core.Participant
import org.evoleq.breed.core.Transition as Decision
import org.evoleq.breed.core.evolve

internal interface ApprovalInput
internal data class ApprovalRequested(val approval: Approval, val eventId: String) : ApprovalInput

internal sealed interface ApprovalStep {
    data class Pending(val snapshot: Cooperation) : ApprovalStep
    data class Decided(val decision: Decision) : ApprovalStep
}

internal sealed interface ApprovalEffect {
    data class Commit(val snapshot: Cooperation) : ApprovalEffect
    data object Publish : ApprovalEffect
    data class Feedback(val message: String) : ApprovalEffect
}

internal fun decideApproval(human: Participant): Transition<ApprovalStep, ApprovalRequested, ApprovalEffect> =
    { step, request ->
        check(step is ApprovalStep.Pending) { "Approval already decided" }
        val event = Event(
            step.snapshot.mission, request.eventId, request.approval.revision,
            human, Command.Approve(request.approval.targetId)
        )
        Evolve(ApprovalStep.Decided(evolve(step.snapshot, event)))
    }

internal val describeApproval: Transition<ApprovalStep, ApprovalRequested, ApprovalEffect> = { step, _ ->
    check(step is ApprovalStep.Decided) { "Approval effects require a decision" }
    when (val decision = step.decision) {
        is Decision.Applied -> Evolve(
            step, ApprovalEffect.Commit(decision.state), ApprovalEffect.Publish,
            ApprovalEffect.Feedback("Demo approval recorded")
        )
        is Decision.Duplicate -> Evolve(step, ApprovalEffect.Feedback("Demo approval already delivered"))
        is Decision.Rejected -> Evolve(step, ApprovalEffect.Feedback("Demo approval rejected: ${decision.reason}"))
    }
}

internal fun demoApprovalFlow(human: Participant) = Flow<ApprovalStep, ApprovalInput, ApprovalEffect> {
    on<ApprovalRequested>(decideApproval(human) * describeApproval)
    otherwise(IdTransition())
}
