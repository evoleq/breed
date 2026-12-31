package org.evoleq.breed.lab.ui

internal sealed interface ReplayPublication {
    data class Fresh(val pair: ReplayFrameResult.Accepted) : ReplayPublication
    data class Stale(val pair: ReplayFrameResult.Accepted, val failure: ReplayFrameResult) : ReplayPublication
    data class Unavailable(val failure: ReplayFrameResult) : ReplayPublication
}

/** Observation changes do not replace the acquisition; failed rewinds never expose future facts. */
internal fun replayPublication(previous: ReplayFrameResult.Accepted?, acquisition: ReplayAcquisition,
    requestedRevision: Long?, result: ReplayFrameResult): ReplayPublication {
    if (result is ReplayFrameResult.Accepted) {
        return if (result.key.acquisition == acquisition && result.key.revision == requestedRevision)
            ReplayPublication.Fresh(result)
        else ReplayPublication.Unavailable(ReplayFrameResult.Unavailable(ReplayFrameUnavailable.CaptureMissionMismatch))
    }
    val incompatible = result is ReplayFrameResult.Unavailable && result.reason in setOf(
        ReplayFrameUnavailable.MissingFrame, ReplayFrameUnavailable.CaptureMissionMismatch,
        ReplayFrameUnavailable.InvalidRevision)
    val sameAcquisition = previous?.key?.acquisition?.copy(observation = acquisition.observation) == acquisition
    return if (!incompatible && sameAcquisition && requestedRevision != null &&
        previous != null && previous.key.revision <= requestedRevision)
        ReplayPublication.Stale(previous, result)
    else ReplayPublication.Unavailable(result)
}
