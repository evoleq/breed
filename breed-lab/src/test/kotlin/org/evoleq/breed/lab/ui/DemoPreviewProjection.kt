package org.evoleq.breed.lab.ui

import androidx.compose.ui.geometry.Offset
import evoleq.toolkit.graph.TypedElement
import evoleq.toolkit.types.Option
import org.evoleq.breed.core.Participant
import org.evoleq.breed.core.Phase
import org.evoleq.breed.core.Role
import org.evoleq.breed.lab.DemoGraph
import org.evoleq.breed.lab.demoComponents

internal const val DEMO_PREVIEW_SCOPE = "ui004-synthetic-project-demo-v1"

// Slot kinds come from the authoritative declarations, never the observed binding or label.
private val demoComponentKinds = demoComponents.associate { component ->
    component.id to when (component.participant?.role) {
        Role.HUMAN -> DraftKind.HUMAN
        null -> DraftKind.SERVICE
        else -> DraftKind.ROLE
    }
}

/** Read evidence only. These types carry neither Approval nor a command/dispatch capability. */
internal enum class DemoReadProvenance { SyntheticProjectDemo }
internal data class DemoParticipantRead(val componentId: String, val participant: Participant?, val parentId: String?)
internal data class DemoResponsibilityRead(val componentId: String, val participant: Participant)
internal data class DemoApprovalRead(val revision: Long, val proposalId: String, val destination: Phase)
internal sealed interface DemoEventRead {
    data object Pending : DemoEventRead
    data class Confirmed(val mission: String, val eventId: String, val revision: Long, val participant: Participant) : DemoEventRead
}
internal data class DemoEdgeRead(val id: String, val from: String, val to: String, val event: DemoEventRead)
internal data class DemoReadEvidence(
    val provenance: DemoReadProvenance,
    val phase: Phase,
    val revision: Long,
    val proposalId: String?,
    val proposalText: String?,
    val participants: List<DemoParticipantRead>,
    val next: DemoResponsibilityRead?,
    val approval: DemoApprovalRead?,
    val edges: List<DemoEdgeRead>,
)
internal sealed interface DemoPreviewResult {
    data class Accepted(val projection: PreviewProjection, val evidence: DemoReadEvidence) : DemoPreviewResult
    data class ProjectionFailure(val candidate: PreviewCandidate) : DemoPreviewResult
    data class InvalidResponsibility(val componentId: String) : DemoPreviewResult
}

/**
 * Second consumer: already interpreted projectDemo output -> ordinary preview read -> typed evidence.
 * projectDemo owns history interpretation; core and the host retain all authorization. Geometry is
 * supplied independently. Evidence is not a payload and is never recovered from structural JSON.
 */
internal fun projectDemoPreview(graph: DemoGraph, geometry: Map<String, Offset>): DemoPreviewResult {
    val components = graph.components.toList()
    val edges = graph.edges.toList()
    fun id(kind: PreviewKind, local: String) = PreviewKey(DEMO_PREVIEW_SCOPE, kind, local).encoded()
    val rows = components.map { component ->
        val kind = demoComponentKinds[component.id] ?: DraftKind.SERVICE
        TypedElement(id(PreviewKind.Node, component.id), value = Option.Some<PreviewContent>(
            PreviewContent.Node(component.label, kind, "Synthetic projectDemo observation")))
    } + edges.flatMap { edge -> listOf(
        TypedElement(id(PreviewKind.Edge, edge.link.id),
            listOf(id(PreviewKind.Node, edge.link.from), id(PreviewKind.Node, edge.link.to)),
            Option.Some<PreviewContent>(PreviewContent.Edge(pending = edge.event == null, bottom = false))),
        TypedElement(id(PreviewKind.Label, edge.link.id), listOf(id(PreviewKind.Edge, edge.link.id)),
            Option.Some<PreviewContent>(PreviewContent.Label(edge.link.label)))
    ) }
    // ToolKit structure, mandatory scope/shape and content checks precede sidecar publication.
    val candidate = projectPreview(rows, geometry)
    if (candidate !is PreviewCandidate.Accepted) return DemoPreviewResult.ProjectionFailure(candidate)
    val next = graph.next?.let { componentId ->
        val participant = components.singleOrNull { it.id == componentId }?.participant
            ?: return DemoPreviewResult.InvalidResponsibility(componentId)
        DemoResponsibilityRead(componentId, participant)
    }
    val evidence = DemoReadEvidence(
        DemoReadProvenance.SyntheticProjectDemo, graph.phase, graph.revision, graph.target, graph.plan,
        components.map { DemoParticipantRead(it.id, it.participant, it.parentId) }, next,
        graph.approval?.let { DemoApprovalRead(it.revision, it.targetId, it.destination) },
        edges.map { edge -> DemoEdgeRead(edge.link.id, edge.link.from, edge.link.to,
            edge.event?.let { DemoEventRead.Confirmed(it.mission, it.id, it.revision, it.participant) }
                ?: DemoEventRead.Pending) },
    )
    return DemoPreviewResult.Accepted(candidate.projection, evidence)
}
