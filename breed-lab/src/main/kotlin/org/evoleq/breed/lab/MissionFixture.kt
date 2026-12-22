package org.evoleq.breed.lab

import org.evoleq.breed.core.Command
import org.evoleq.breed.core.Cooperation
import org.evoleq.breed.core.Event
import org.evoleq.breed.core.Participant
import org.evoleq.breed.core.Phase
import org.evoleq.breed.core.Role
import org.evoleq.breed.core.Transition
import org.evoleq.breed.core.evolve
import java.util.UUID

internal data class Approval(val revision: Long, val targetId: String, val destination: Phase)

internal data class HistoryEntry(val event: Event, val from: Phase, val to: Phase)

internal data class MissionView(
    val phase: Phase,
    val revision: Long,
    val approval: Approval?,
    val history: List<HistoryEntry>
)

internal fun replay(genesis: Cooperation, journal: List<Event>): Pair<Cooperation, List<HistoryEntry>> {
    var state = genesis
    val history = journal.map { event ->
        val before = state.phase
        val result = evolve(state, event)
        check(result is Transition.Applied) { "Invalid journal event ${event.id}: $result" }
        state = result.state
        HistoryEntry(event, before, state.phase)
    }
    return state to history
}

internal class MissionFixture {
    private val human = Participant("fixture-human", Role.HUMAN)
    private val reviewer = Participant("fixture-reviewer", Role.REVIEWER)
    private val approvalFlow = demoApprovalFlow(human)
    internal val genesis = Cooperation.start(
        "breed-lab-demo",
        listOf(human, reviewer, Participant("fixture-implementor", Role.IMPLEMENTOR))
    )
    private var state = replay(
        genesis,
        listOf(Event(genesis.mission, "reviewer-plan", genesis.revision, reviewer,
            Command.Propose("Approve the initial plan to start implementor planning.")))
    ).first

    @Synchronized
    fun view(): MissionView {
        val approval = state.reviewerPlan?.let { plan ->
            val probe = approvalEvent(state.revision, plan.id, "approval-preview")
            val result = evolve(state, probe)
            (result as? Transition.Applied)?.let { Approval(state.revision, plan.id, it.state.phase) }
        }
        return MissionView(state.phase, state.revision, approval, replay(genesis, state.journal).second)
    }

    fun approve(approval: Approval): Transition =
        approve(ApprovalRequested(approval, UUID.randomUUID().toString())).first

    @Synchronized
    internal fun approve(request: ApprovalRequested): Pair<Transition, List<ApprovalEffect>> {
        val step = approvalFlow.evolve(ApprovalStep.Pending(state), request)
        val decided = step.state
        check(decided is ApprovalStep.Decided) { "Submitted approval requires a decision" }
        val effects = step.commands.iterator()
        val decision = decided.decision
        if (decision is Transition.Applied) {
            check(effects.hasNext() && effects.next() == ApprovalEffect.Commit(decision.state)) {
                "Applied approval must commit its decided snapshot first"
            }
            state = decision.state
        }
        return decision to collectUiEffects(effects, mutableListOf())
    }

    private tailrec fun collectUiEffects(
        effects: Iterator<ApprovalEffect>,
        pending: MutableList<ApprovalEffect>
    ): List<ApprovalEffect> {
        if (!effects.hasNext()) return pending
        val effect = effects.next()
        check(effect !is ApprovalEffect.Commit) { "Unexpected approval commit" }
        pending.add(effect)
        return collectUiEffects(effects, pending)
    }

    internal fun approvalEvent(approval: Approval): Event =
        approvalEvent(approval.revision, approval.targetId, UUID.randomUUID().toString())

    private fun approvalEvent(revision: Long, targetId: String, id: String): Event =
        Event(genesis.mission, id, revision, human, Command.Approve(targetId))

    @Synchronized
    internal fun submit(event: Event): Transition {
        val result = evolve(state, event)
        if (result is Transition.Applied) state = result.state
        return result
    }
}
