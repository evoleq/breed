package org.evoleq.breed.workflow

import org.evoleq.breed.core.*

/** Task projection, not a capability granting access to the whole state or repository. */
data class Task(
    val mission: String,
    val revision: Long,
    val phase: Phase,
    val participant: Participant,
    val reviewerPlan: Plan?,
    val implementorPlan: Plan?,
    val proposal: Plan?,
    val approved: Plan?,
    val handover: Evidence?,
    val review: ReviewRecord?,
    val answers: List<Answer>,
    val messages: List<ReceivedMessage> = emptyList(),
    val feedback: List<HumanFeedback> = emptyList(),
    val verification: VerificationReceipt? = null,
    /** Set only when the owner asked for the handover of this finished commit again. */
    val repeatHandoverOf: String? = null
) {
    /** The only turns that may change the workspace. Adapters must start every other turn read-only. */
    val mayWrite: Boolean get() = participant.role == Role.IMPLEMENTOR && phase == Phase.IMPLEMENT && repeatHandoverOf == null
}

fun Cooperation.task(): Task? {
    val role = phase.actor ?: return null
    if (role !in setOf(Role.REVIEWER, Role.IMPLEMENTOR)) return null
    if (turns >= turnLimit) return null
    val independent = phase == Phase.REVIEWER_PLAN || phase == Phase.IMPLEMENTOR_PLAN
    return Task(mission, revision, phase, participants.getValue(role),
        reviewerPlan.takeUnless { independent }, implementorPlan.takeUnless { independent },
        proposal.takeUnless { independent }, approved, handover, review,
        answers.filter { it.question.phase == phase && it.question.from == role },
        if (independent) emptyList() else journal.flatMap { event ->
            event.messages.filter { it.to == role }.map { ReceivedMessage(event.id, event.participant, it) }
        }, feedback.values.filter { !independent || it.input.recipient == role }, verification)
}

/** Implementations may live locally or remotely; no dependency on a provider. */
fun interface Agent { fun respond(task: Task): Command }

/**
 * In-memory simulation of one agent turn. Real effectful adapters need durable claim,
 * identity verification, timeout and external capability enforcement BEFORE dispatch.
 * This function must not be used as an exactly-once effect executor.
 */
fun turn(state: Cooperation, eventId: String, agent: Agent): Transition {
    val task = state.task() ?: return Transition.Rejected("Human gate, budget or terminal state")
    if (eventId.isBlank() || state.journal.any { it.id == eventId })
        return Transition.Rejected("Dispatch identity already used or blank")
    return evolve(state, Event(task.mission, eventId, task.revision, task.participant, agent.respond(task)))
}

/**
 * Local driver for pure test adapters only. Stops at the next human gate, terminal
 * state or rejected command. No global coordinator or network service is required.
 */
fun simulateUntilGate(initial: Cooperation, agents: Map<Role, Agent>): Transition {
    var state = initial
    while (true) {
        val task = state.task() ?: return Transition.Applied(state)
        val agent = agents[task.participant.role] ?: return Transition.Rejected("Missing adapter")
        val id = "simulation-${state.revision}"
        when (val result = turn(state, id, agent)) {
            is Transition.Applied -> state = result.state
            is Transition.Duplicate -> return Transition.Rejected("Duplicate simulation dispatch")
            is Transition.Rejected -> return result
        }
    }
}
