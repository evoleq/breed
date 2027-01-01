package org.evoleq.breed.lab.ui

import org.evoleq.breed.lab.ReplayProjection
import org.evoleq.breed.lab.ReplaySelection

/** Catalog identity is separate from capture identity; only a successful reload advances observation. */
internal data class MissionGraphSelection(
    val sourceNamespace: String, val sourceId: String, val mission: String,
    val cardRevision: Long, val catalogObservation: Long,
)
internal enum class MissionGraphFailure {
    InvalidCardRevision, SourceMismatch, MissionMismatch, MissingFrame, InvalidFrame,
    StateRevisionMismatch, CatalogRefreshRequired,
}
internal sealed interface MissionGraphResult {
    data class Ready(val selection: MissionGraphSelection, val publication: ReplayPublication.Fresh) : MissionGraphResult
    data class Conflict(val selection: MissionGraphSelection, val capturedRevision: Long) : MissionGraphResult
    data class Unavailable(val reason: MissionGraphFailure) : MissionGraphResult
    data class ProjectionFailed(val publication: ReplayPublication, val capturedRevision: Long? = null) : MissionGraphResult
}

/** Pure Mission decision only. The caller retains conflict across Back until a successful catalog reload. */
internal fun missionGraph(
    selection: MissionGraphSelection, acquisition: ReplayAcquisition, replay: ReplayProjection,
    conflict: MissionGraphResult.Conflict? = null,
): MissionGraphResult {
    fun unavailable(reason: MissionGraphFailure) = MissionGraphResult.Unavailable(reason)
    if (selection.cardRevision < 0) return unavailable(MissionGraphFailure.InvalidCardRevision)
    if (selection.sourceNamespace != acquisition.sourceNamespace || selection.sourceId != acquisition.sourceId)
        return unavailable(MissionGraphFailure.SourceMismatch)
    if (selection.mission != acquisition.mission || replay.snapshot.state.mission != selection.mission)
        return unavailable(MissionGraphFailure.MissionMismatch)
    if (conflict != null && selection.catalogObservation <= conflict.selection.catalogObservation)
        return unavailable(MissionGraphFailure.CatalogRefreshRequired)

    // Validate the complete index/revision correspondence before graphThrough's prefix precondition.
    val latest = replay.revisions.lastOrNull() ?: return unavailable(MissionGraphFailure.MissingFrame)
    if (replay.revisions.withIndex().any { (index, frame) -> frame.revision != index.toLong() })
        return unavailable(MissionGraphFailure.InvalidFrame)
    if (replay.revisions.any { it.event?.mission?.let { mission -> mission != selection.mission } == true })
        return unavailable(MissionGraphFailure.MissionMismatch)
    if (latest.revision != replay.snapshot.state.revision)
        return unavailable(MissionGraphFailure.StateRevisionMismatch)
    val resolved = resolveReplayFrame(replay, ReplaySelection.Latest, acquisition)
    if (resolved !is ReplayFrameResolution.Resolved || resolved.position.index != replay.revisions.lastIndex)
        return unavailable(MissionGraphFailure.InvalidFrame)
    if (selection.cardRevision != latest.revision)
        return MissionGraphResult.Conflict(selection, latest.revision)

    val graph = replay.graphThrough(latest.revision)
    val result = projectReplayFrame(resolved,
        replayPresentationGeometry(graph.nodes.map { it.id }, graph.edges.map { it.id }))
    // Each call describes a new acquisition result. No preceding pair can leak into failed capture.
    return when (val publication = replayPublication(null, acquisition, latest.revision, result)) {
        is ReplayPublication.Fresh -> MissionGraphResult.Ready(selection, publication)
        else -> MissionGraphResult.ProjectionFailed(publication, latest.revision)
    }
}
