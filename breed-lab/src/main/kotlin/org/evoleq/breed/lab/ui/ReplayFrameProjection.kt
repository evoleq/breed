package org.evoleq.breed.lab.ui

import androidx.compose.ui.geometry.Offset
import evoleq.toolkit.graph.TypedElement
import evoleq.toolkit.types.Option
import org.evoleq.breed.core.Role
import org.evoleq.breed.lab.*
import org.evoleq.breed.runner.Claim
import org.evoleq.breed.runner.QuotaWait
import org.evoleq.breed.runner.UsageRecord

/** Supplied by authorized acquisition; captureId does not claim historical run equivalence. */
internal data class ReplayAcquisition(
    val sourceNamespace: String, val sourceId: String, val mission: String,
    val captureId: String, val request: Long, val observation: Long,
)
internal data class ReplayFrameKey(val acquisition: ReplayAcquisition, val revision: Long)
internal sealed interface ReplayFrameResolution {
    data class Resolved(val replay: ReplayProjection, val position: ReplayPosition.Frame,
                        val acquisition: ReplayAcquisition) : ReplayFrameResolution
    data class InvalidatedSelection(val selection: ReplaySelection.AcceptedEvent) : ReplayFrameResolution
    data object Unavailable : ReplayFrameResolution
}
internal data class ReplayEffectsRead(val claim: Claim?, val attempt: UsageRecord?, val quotaWait: QuotaWait?)
internal data class ReplayFrameEvidence(
    val frame: ReplayRevision, val graph: ReplayGraph,
    val timeline: List<ReplayProjection.TimelineEntry>,
    val current: GraphEndpoint, val effects: ReplayEffectsRead?,
    val endpointsByRole: Map<Role, GraphEndpoint>,
)
internal enum class ReplayFrameUnavailable { MissingFrame, InvalidRevision, CaptureMissionMismatch, MissingGeometry, NonfiniteGeometry }
internal sealed interface ReplayFrameResult {
    class Accepted private constructor(val key: ReplayFrameKey, val projection: PreviewProjection,
                                       val evidence: ReplayFrameEvidence) : ReplayFrameResult {
        companion object {
            /** Prefix interpretation stays with ReplayProjection; ToolKit owns structural validation. */
            fun project(resolved: ReplayFrameResolution.Resolved,
                        geometry: Map<GraphEndpoint, Offset>): ReplayFrameResult {
                val (replay, position, acquisition) = resolved
                val frame = replay.revisions.getOrNull(position.index)
                    ?: return ReplayFrameResult.Unavailable(ReplayFrameUnavailable.MissingFrame)
                if (replay.snapshot.state.mission != acquisition.mission)
                    return ReplayFrameResult.Unavailable(ReplayFrameUnavailable.CaptureMissionMismatch)
                // Replay's prefix reader indexes by revision: malformed caller frames must not
                // enter its throwing precondition or silently select a different prefix.
                if (frame.revision != position.index.toLong() ||
                    replay.revisions.lastOrNull()?.revision != replay.revisions.lastIndex.toLong())
                    return ReplayFrameResult.Unavailable(ReplayFrameUnavailable.InvalidRevision)
                val graph = replay.graphThrough(frame.revision)
                val points = linkedMapOf<String, Offset>()
                for (node in graph.nodes) {
                    val point = geometry[node.id] ?: return ReplayFrameResult.Unavailable(ReplayFrameUnavailable.MissingGeometry)
                    if (!point.x.isFinite() || !point.y.isFinite())
                        return ReplayFrameResult.Unavailable(ReplayFrameUnavailable.NonfiniteGeometry)
                    points[endpointId(node.id)] = point
                }
                val scope = replayScope(acquisition)
                fun id(kind: PreviewKind, local: String) = PreviewKey(scope, kind, local).encoded()
                val current = frame.phase.actor?.let(replay::endpoint) ?: GraphEndpoint.Result
                val labels = graph.nodes.associate { it.id to it.label }
                val rows = graph.nodes.map { node ->
                    val kind = if (node.id is GraphEndpoint.Role &&
                        replay.participants[Role.HUMAN]?.id == node.id.participantId) DraftKind.HUMAN else DraftKind.ROLE
                    TypedElement(id(PreviewKind.Node, endpointId(node.id)), value = Option.Some<PreviewContent>(
                        PreviewContent.Node(node.label, kind, if (node.id == current) "Current" else "Observed endpoint")))
                } + graph.edges.flatMap { edge ->
                    val local = edgeId(edge.id)
                    listOf(
                        TypedElement(id(PreviewKind.Edge, local),
                            listOf(id(PreviewKind.Node, endpointId(edge.id.from)), id(PreviewKind.Node, endpointId(edge.id.to))),
                            Option.Some<PreviewContent>(PreviewContent.Edge(pending = false, bottom = false))),
                        TypedElement(id(PreviewKind.Label, local), listOf(id(PreviewKind.Edge, local)),
                            Option.Some<PreviewContent>(PreviewContent.Label(
                                "${labels.getValue(edge.id.from)} → ${labels.getValue(edge.id.to)} · Observed ${edge.id.kind} ×${edge.eventIds.size}")))
                    )
                }
                val candidate = projectPreview(rows, points)
                if (candidate !is PreviewCandidate.Accepted) return ReplayFrameResult.ProjectionFailure(candidate)
                val effects = replay.effectsAt(frame.revision)?.let { snapshot ->
                    ReplayEffectsRead(snapshot.claim, snapshot.usage.lastOrNull { it.dispatchId == snapshot.claim?.id }, snapshot.quotaWait)
                }
                // No captured Snapshot or full ReplayProjection crosses into accepted inspection evidence.
                val evidence = ReplayFrameEvidence(frame.copy(blockingFeedbackIds = frame.blockingFeedbackIds.toList(),
                    transfers = frame.transfers.toList()), graph, replay.timelineAt(frame.revision).toList(), current, effects,
                    replay.participants.keys.associateWith(replay::endpoint))
                return ReplayFrameResult.Accepted(ReplayFrameKey(acquisition, frame.revision), candidate.projection, evidence)
            }
        }
    }
    data class ProjectionFailure(val candidate: PreviewCandidate) : ReplayFrameResult
    data class Unavailable(val reason: ReplayFrameUnavailable) : ReplayFrameResult
}
internal sealed interface ReplayInspection {
    data class Present(val target: GraphTarget, val events: List<ReplayProjection.TimelineEntry>) : ReplayInspection
    data object Absent : ReplayInspection
}
/** Resolution owns selection interpretation; revision is read only from its selected frame. */
internal fun resolveReplayFrame(replay: ReplayProjection, selection: ReplaySelection,
                                acquisition: ReplayAcquisition): ReplayFrameResolution {
    if (replay.snapshot.state.mission != acquisition.mission) return ReplayFrameResolution.Unavailable
    return when (val position = replay.position(selection)) {
        is ReplayPosition.Invalidated -> ReplayFrameResolution.InvalidatedSelection(position.event)
        is ReplayPosition.Frame -> ReplayFrameResolution.Resolved(replay, position, acquisition)
    }
}

// Tags and lengths make even delimiter-bearing participant/source identities unambiguous.
private fun tagged(tag: String, value: String) = "$tag${value.length}:$value"
private fun endpointId(endpoint: GraphEndpoint): String = when (endpoint) {
    is GraphEndpoint.Role -> tagged("role", endpoint.participantId)
    GraphEndpoint.Result -> tagged("result", "")
    GraphEndpoint.Unknown -> tagged("unknown", "")
}
private fun edgeId(edge: GraphEdgeId) = tagged("from", endpointId(edge.from)) +
    tagged("to", endpointId(edge.to)) + tagged("kind", edge.kind.name)
private fun replayScope(acquisition: ReplayAcquisition) = tagged("namespace", acquisition.sourceNamespace) +
    tagged("source", acquisition.sourceId) + tagged("mission", acquisition.mission) + tagged("capture", acquisition.captureId)

/** The paired value can be created only by its pure projection owner. */
internal fun projectReplayFrame(resolved: ReplayFrameResolution.Resolved,
                                geometry: Map<GraphEndpoint, Offset>): ReplayFrameResult =
    ReplayFrameResult.Accepted.project(resolved, geometry)

/** Missing targets are explicit; node details combine incident and actor evidence in timeline order. */
internal fun inspectReplayTarget(accepted: ReplayFrameResult.Accepted, target: GraphTarget): ReplayInspection {
    val evidence = accepted.evidence
    val incident = when (target) {
        is GraphTarget.Edge -> {
            if (accepted.projection.edges.none { it.id == target.id }) return ReplayInspection.Absent
            evidence.graph.edges.singleOrNull { edgeId(it.id) == target.id }?.eventIds
                ?: return ReplayInspection.Absent
        }
        is GraphTarget.Node -> {
            if (accepted.projection.nodes.none { it.id == target.id }) return ReplayInspection.Absent
            val endpoint = evidence.graph.nodes.singleOrNull { endpointId(it.id) == target.id }?.id
                ?: return ReplayInspection.Absent
            evidence.graph.edges.filter { it.id.touches(endpoint) }.flatMap { it.eventIds }
        }
        else -> return ReplayInspection.Absent
    }.toSet()
    val events = evidence.timeline.filter { step ->
        val event = step.event
        event != null && (event.id in incident || target is GraphTarget.Node &&
            evidence.endpointsByRole[event.participant.role]?.let(::endpointId) == target.id)
    }
    return ReplayInspection.Present(target, events)
}

/** Labels resolve only after membership in this exact validated pair has been established. */
internal fun inspectReplayTarget(accepted: ReplayFrameResult.Accepted, target: PreviewKey): ReplayInspection {
    if (accepted.projection.snapshot.elements().none { it.id == target.encoded() }) return ReplayInspection.Absent
    val resolved = when (target.kind) {
        PreviewKind.Node -> GraphTarget.Node(target.local)
        PreviewKind.Edge -> GraphTarget.Edge(target.local)
        PreviewKind.Label -> accepted.projection.labelTarget(target.local)
    }
    return inspectReplayTarget(accepted, resolved)
}

/** Display only: typed aggregate identity supplies compact labels; the accepted pair keeps full names. */
internal fun replayPresentationEdges(pair: ReplayFrameResult.Accepted): List<DraftEdge> {
    val labels = pair.evidence.graph.edges.associate { edge ->
        edgeId(edge.id) to "${edge.id.kind} ×${edge.eventIds.size}"
    }
    return pair.projection.edges.map { edge -> edge.copy(label = labels.getValue(edge.id), bottom = true) }
}
