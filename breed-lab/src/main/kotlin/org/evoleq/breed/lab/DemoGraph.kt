package org.evoleq.breed.lab

import org.evoleq.breed.core.Command
import org.evoleq.breed.core.Event
import org.evoleq.breed.core.Participant
import org.evoleq.breed.core.Phase
import org.evoleq.breed.core.Role

internal data class DemoComponent(
    val id: String,
    val label: String,
    val participant: Participant? = null,
    val parentId: String? = null
)

internal data class DemoLink(val id: String, val from: String, val to: String, val label: String)
internal data class DemoEdge(val link: DemoLink, val event: Event?)
internal data class DemoGraph(
    val components: List<DemoComponent>,
    val edges: List<DemoEdge>,
    val phase: Phase,
    val revision: Long,
    val next: String?,
    val plan: String?,
    val target: String?,
    val approval: Approval?
)

internal val demoComponents = listOf(
    DemoComponent("reviewer", "Reviewer", Participant("fixture-reviewer", Role.REVIEWER)),
    DemoComponent("human", "Human interaction", Participant("fixture-human", Role.HUMAN)),
    DemoComponent("implementor", "Implementor", Participant("fixture-implementor", Role.IMPLEMENTOR))
)
private val demoParticipants = demoComponents.associate { it.id to requireNotNull(it.participant) }
private val proposalLink = DemoLink("proposal", "reviewer", "human", "Plan proposal")
private val approvalLink = DemoLink("approval", "human", "implementor", "Responsibility transfer")

internal fun projectDemo(view: MissionView, components: List<DemoComponent> = demoComponents): DemoGraph {
    val byId = components.associateBy { it.id }
    fun hasMappedEndpoints(link: DemoLink) = listOf(link.from, link.to).all { id ->
        byId[id]?.participant == demoParticipants.getValue(id)
    }
    val proposal = view.history.firstOrNull {
        it.from == Phase.REVIEWER_PLAN && it.to == Phase.INITIAL_GATE &&
            it.event.participant == byId[proposalLink.from]?.participant && it.event.command is Command.Propose
    }?.event?.takeIf { hasMappedEndpoints(proposalLink) }
    val transfer = view.history.firstOrNull {
        proposal != null && it.from == Phase.INITIAL_GATE && it.to == Phase.IMPLEMENTOR_PLAN &&
            it.event.participant == byId[approvalLink.from]?.participant &&
            (it.event.command as? Command.Approve)?.targetId == proposal.id
    }?.event?.takeIf { hasMappedEndpoints(approvalLink) }
    val approval = view.approval?.takeIf {
        proposal != null && it.targetId == proposal.id && hasMappedEndpoints(approvalLink)
    }
    val edges = buildList {
        if (proposal != null) add(DemoEdge(proposalLink, proposal))
        if (transfer != null || approval != null) add(DemoEdge(approvalLink, transfer))
    }
    val next = when {
        transfer != null && view.phase == Phase.IMPLEMENTOR_PLAN -> approvalLink.to
        approval != null -> approvalLink.from
        else -> null
    }
    return DemoGraph(components.toList(), edges, view.phase, view.revision, next,
        (proposal?.command as? Command.Propose)?.text, proposal?.id, approval)
}
