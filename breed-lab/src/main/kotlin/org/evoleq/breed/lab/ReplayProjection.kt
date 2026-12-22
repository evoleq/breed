package org.evoleq.breed.lab

import org.evoleq.breed.core.Command
import org.evoleq.breed.core.Cooperation
import org.evoleq.breed.core.Event
import org.evoleq.breed.core.Participant
import org.evoleq.breed.core.Phase
import org.evoleq.breed.core.Question
import org.evoleq.breed.core.Role
import org.evoleq.breed.runner.Snapshot
import org.evoleq.breed.runner.decodeMissionSnapshot
import java.io.InputStream

internal enum class TransferKind { HANDOFF, APPROVAL, EXECUTION, EVIDENCE, INFORMATION, RESULT }

internal data class ReplayTransfer(val from: Role, val to: Role?, val kind: TransferKind)
internal data class ReplayEdge(val transfer: ReplayTransfer, val eventIds: List<String>)

internal sealed interface GraphEndpoint {
    data class Role(val participantId: String) : GraphEndpoint
    data object Result : GraphEndpoint
    data object Unknown : GraphEndpoint
}

internal data class GraphEdgeId(val from: GraphEndpoint, val to: GraphEndpoint, val kind: TransferKind) {
    fun touches(node: GraphEndpoint): Boolean = from == node || to == node
}

internal data class ReplayGraphNode(val id: GraphEndpoint, val label: String)
internal data class ReplayGraphEdge(val id: GraphEdgeId, val eventIds: List<String>)
internal data class ReplayGraph(val nodes: List<ReplayGraphNode>, val edges: List<ReplayGraphEdge>)

internal data class ReplayRevision(
    val revision: Long,
    val phase: Phase,
    val event: Event?,
    val question: Question?,
    val blockingFeedbackIds: List<String>,
    val transfers: List<ReplayTransfer>,
    val terminalReason: String?
)

internal sealed interface ReplaySelection {
    data object Origin : ReplaySelection
    data object Latest : ReplaySelection
    data class AcceptedEvent(val id: String) : ReplaySelection
}

internal sealed interface ReplayPosition {
    data class Frame(val index: Int) : ReplayPosition
    data class Invalidated(val event: ReplaySelection.AcceptedEvent) : ReplayPosition
}

internal data class ReplayProjection(
    val participants: Map<Role, Participant>,
    val revisions: List<ReplayRevision>,
    val snapshot: Snapshot
) {
    data class TimelineEntry(val revision: Long, val event: Event?)

    fun position(selection: ReplaySelection): ReplayPosition = when (selection) {
        ReplaySelection.Origin -> ReplayPosition.Frame(0)
        ReplaySelection.Latest -> ReplayPosition.Frame(revisions.lastIndex)
        is ReplaySelection.AcceptedEvent -> revisions.indexOfFirst { it.event?.id == selection.id }
            .takeIf { it >= 0 }?.let { ReplayPosition.Frame(it) }
            ?: ReplayPosition.Invalidated(selection)
    }

    fun lastHandoffThrough(position: ReplayPosition.Frame): ReplaySelection.AcceptedEvent? =
        (position.index downTo 0).firstNotNullOfOrNull { index ->
            val step = revisions[index]
            step.event?.takeIf { step.transfers.any { transfer -> transfer.kind == TransferKind.HANDOFF } }
                ?.let { ReplaySelection.AcceptedEvent(it.id) }
        }

    fun timelineAt(revision: Long): List<TimelineEntry> = revisions.takeWhile { it.revision <= revision }.map {
        TimelineEntry(it.revision, it.event)
    }

    fun componentEvents(role: Role?, revision: Long): List<ReplayRevision> =
        revisions.take(revision.toInt() + 1).filter { step ->
            step.event?.participant?.role == role && step.event != null ||
                step.transfers.any { it.from == role || it.to == role }
        }

    fun effectsAt(revision: Long): Snapshot? = snapshot.takeIf { it.state.revision == revision }

    fun endpoint(role: Role): GraphEndpoint =
        participants[role]?.let { GraphEndpoint.Role(it.id) } ?: GraphEndpoint.Unknown

    fun graphThrough(revision: Long, labels: Map<GraphEndpoint, String> = emptyMap()): ReplayGraph {
        val edges = groupTransfers(revision, ::edgeId).map { (id, events) -> ReplayGraphEdge(id, events) }
        val nodes = participants.map { (role, participant) ->
            ReplayGraphNode(endpoint(role), "$role · ${participant.id}")
        } + listOf(
            ReplayGraphNode(GraphEndpoint.Result, "Result"),
            ReplayGraphNode(GraphEndpoint.Unknown, "Unknown")
        )
        return ReplayGraph(nodes.map { it.copy(label = labels[it.id] ?: it.label) }, edges)
    }

    private fun edgeId(transfer: ReplayTransfer): GraphEdgeId {
        val destination = when {
            transfer.to != null -> endpoint(transfer.to)
            transfer.kind == TransferKind.RESULT -> GraphEndpoint.Result
            else -> GraphEndpoint.Unknown
        }
        return GraphEdgeId(endpoint(transfer.from), destination, transfer.kind)
    }

    fun edgesThrough(revision: Long): List<ReplayEdge> =
        groupTransfers(revision) { it }.map { (transfer, events) -> ReplayEdge(transfer, events) }

    private fun <K> groupTransfers(
        revision: Long,
        keyOf: (ReplayTransfer) -> K
    ): Map<K, List<String>> {
        require(revision in 0..revisions.last().revision)
        val eventsByKey = linkedMapOf<K, MutableList<String>>()
        for (frame in revisions.take(revision.toInt() + 1)) {
            val event = frame.event ?: continue
            for (key in frame.transfers.map(keyOf).distinct()) {
                eventsByKey.getOrPut(key) { mutableListOf() }.add(event.id)
            }
        }
        return eventsByKey
    }
}

/** Keep event details and compact navigation frames, without retaining every cumulative journal. */
internal fun projectReplay(source: InputStream, genesis: Cooperation): ReplayProjection {
    var before = genesis
    val revisions = mutableListOf(genesis.frame(null, emptyList()))
    val snapshot = decodeMissionSnapshot(source, genesis) { after ->
        val event = after.journal.last()
        revisions.add(after.frame(event, transfers(before, after, event)))
        before = after
    }
    return ReplayProjection(genesis.participants.toMap(), revisions.toList(), snapshot)
}

private fun Cooperation.frame(event: Event?, transfers: List<ReplayTransfer>) =
    ReplayRevision(
        revision, phase, event, question, feedbackBlockingApproval().map { it.id }, transfers,
        when (val command = event?.command) {
            is Command.Stop -> command.reason
            is Command.Close -> command.rationale
            else -> if (phase == Phase.HALTED) "Turn limit reached" else null
        }
    )

private fun transfers(before: Cooperation, after: Cooperation, event: Event): List<ReplayTransfer> {
    val actor = event.participant.role
    val next = after.phase.actor
    val command = event.command
    val transfer = when (command) {
        is Command.Propose -> when (before.phase) {
            Phase.REVIEWER_PLAN -> Role.HUMAN
            Phase.IMPLEMENTOR_PLAN, Phase.IMPLEMENTOR_DIALOGUE -> Role.REVIEWER
            Phase.REVIEWER_DIALOGUE -> Role.IMPLEMENTOR
            else -> null
        }?.takeIf { it == next && it != actor }
            ?.let { ReplayTransfer(actor, it, TransferKind.HANDOFF) }
        is Command.Agree -> if (after.phase == Phase.PLAN_GATE)
            ReplayTransfer(actor, Role.HUMAN, TransferKind.HANDOFF) else null
        is Command.Ask -> ReplayTransfer(actor, Role.HUMAN, TransferKind.INFORMATION)
        is Command.Handover -> when (after.phase) {
            Phase.VERIFICATION -> ReplayTransfer(actor, Role.VERIFIER, TransferKind.HANDOFF)
            Phase.REVIEW -> ReplayTransfer(actor, Role.REVIEWER, TransferKind.HANDOFF)
            else -> null
        }
        is Command.Resolve -> ReplayTransfer(actor, before.question?.from, TransferKind.INFORMATION)
        is Command.Approve -> ReplayTransfer(actor, next, TransferKind.APPROVAL)
        is Command.Verify, is Command.Review -> ReplayTransfer(actor, next, TransferKind.EVIDENCE)
        is Command.Close, is Command.Stop -> ReplayTransfer(actor, null, TransferKind.RESULT)
        is Command.SubmitFeedback -> ReplayTransfer(actor, command.recipient, TransferKind.INFORMATION)
        is Command.AddressFeedback -> ReplayTransfer(actor, Role.HUMAN, TransferKind.INFORMATION)
    }
    return buildList {
        transfer?.let { add(it) }
        if (next == null && transfer?.kind != TransferKind.RESULT) {
            add(ReplayTransfer(actor, null, TransferKind.RESULT))
        }
        addAll(event.messages.map { ReplayTransfer(actor, it.to, TransferKind.INFORMATION) })
    }.distinct()
}
