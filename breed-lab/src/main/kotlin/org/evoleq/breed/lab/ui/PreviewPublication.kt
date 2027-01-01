package org.evoleq.breed.lab.ui

import androidx.compose.runtime.*
import androidx.compose.ui.geometry.Offset
import evoleq.toolkit.evolution.Evolve
import evoleq.toolkit.evolution.Flow
import evoleq.toolkit.graph.SnapshotPolicy
import evoleq.toolkit.graph.TypedElement
import kotlinx.coroutines.flow.collect

/** Each value is one fact/policy revision. Geometry seeds layout only at initialization. */
internal data class PreviewRevision(
    val facts: List<TypedElement<String, PreviewContent>>,
    val geometry: Map<String, Offset>,
    val policy: SnapshotPolicy<String>? = null,
)
internal sealed interface PreviewPublicationFailure {
    data class Candidate(val candidate: PreviewCandidate) : PreviewPublicationFailure
    data object GraphChanged : PreviewPublicationFailure
    data class BlankNodeIdentity(val local: String) : PreviewPublicationFailure
    data object TopologyChanged : PreviewPublicationFailure
    data object GroupClassificationChanged : PreviewPublicationFailure
    data object InvalidGeometry : PreviewPublicationFailure
}
internal data class PreviewPublication(
    val scene: PreviewProjection? = null,
    val failure: PreviewPublicationFailure? = null,
)

/** Validate the entire candidate before the single publication. No layout or execution capability.
 * The default layout belongs to ui004-synthetic-process-v1; isolated galleries supply their scope.
 * Existing layout cannot safely migrate topology, graph scope or declared group membership.
 * Reject those changes; content revisions preserve every layout and interaction owner.
 * Blank local node IDs are readable graph identities but cannot enter the writable layout.
 */
internal fun previewPublicationFlow(expectedScope: String = "ui004-synthetic-process-v1") = Flow<PreviewPublication, PreviewRevision, GraphPositionCommand> {
    on<PreviewRevision> { previous, revision ->
        val candidate = projectPreview(revision.facts, revision.geometry, revision.policy)
        val next = (candidate as? PreviewCandidate.Accepted)?.projection
        val old = previous.scene
        val blankNode = next?.nodes?.firstOrNull { it.id.isBlank() }
        val failure = when {
            next == null -> PreviewPublicationFailure.Candidate(candidate)
            next.nodes.isEmpty() || next.nodes.any { !it.position.x.isFinite() || !it.position.y.isFinite() } ->
                PreviewPublicationFailure.InvalidGeometry
            graphScope(next) != expectedScope -> PreviewPublicationFailure.GraphChanged
            blankNode != null -> PreviewPublicationFailure.BlankNodeIdentity(blankNode.id)
            old != null && topology(old) != topology(next) -> PreviewPublicationFailure.TopologyChanged
            old != null && old.nodes.associate { it.id to it.kind } != next.nodes.associate { it.id to it.kind } ->
                PreviewPublicationFailure.GroupClassificationChanged
            else -> null
        }
        Evolve(if (failure == null) PreviewPublication(retainPreview(old, candidate))
            else previous.copy(failure = failure))
    }
}

private fun graphScope(scene: PreviewProjection): String? =
    scene.snapshot.elements().firstOrNull()?.let { PreviewKey.decode(it.id).graph }

private fun topology(scene: PreviewProjection) = scene.snapshot.elements().associate { it.id to it.refs }

/** The actual Compose host observes successive immutable revisions. Projection occurs only on
 * source emissions, never on a drag/recomposition. One state assignment publishes each result.
 * Exceptions deliberately escape the structured effect; no retry or fallback catches.
 */
@Composable
internal fun rememberTitleOwner(source: State<PreviewRevision>, expectedScope: String): MutableState<TitleOwner> {
    val owner = remember(expectedScope) { mutableStateOf(TitleOwner()) }
    val liveSource by rememberUpdatedState(source)
    LaunchedEffect(source, expectedScope) {
        // Include the owner's observation epoch: synchronous Apply may have observed an
        // intermediate value which snapshotFlow never emitted (A -> B -> A).
        snapshotFlow { source.value to owner.value.generation }.collect { (revision, _) ->
            if (liveSource === source && source.value == revision)
                owner.value = observeTitleSource(owner.value, source, revision, expectedScope)
        }
    }
    return owner
}

@Composable
internal fun rememberPreviewPublication(source: State<PreviewRevision>, expectedScope: String = "ui004-synthetic-process-v1"): State<PreviewPublication> {
    val owner = rememberTitleOwner(source, expectedScope)
    return remember(owner) { derivedStateOf { owner.value.publication } }
}
