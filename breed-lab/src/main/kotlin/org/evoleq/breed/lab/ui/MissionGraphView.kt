package org.evoleq.breed.lab.ui

import org.evoleq.breed.lab.host.MissionGraphState

/** Immutable presentation decision. Effects remain with MissionGraphHost. */
internal data class MissionGraphView(
    val status: String,
    val selection: MissionGraphSelection? = null,
    val publication: ReplayPublication? = null,
    val canRefresh: Boolean = false,
    val capturedRevision: Long? = null,
)

internal fun missionGraphView(state: MissionGraphState): MissionGraphView {
    val view = when (state) {
        MissionGraphState.Cards -> MissionGraphView("Local missions")
        MissionGraphState.CatalogChanged -> MissionGraphView("Catalog changed · Back → catalog Refresh → reopen Graph")
        is MissionGraphState.CatalogInvalidated -> MissionGraphView(
            "Catalog changed · Back → catalog Refresh → reopen Graph", state.selection,
            capturedRevision = state.capturedRevision)
        is MissionGraphState.Loading -> MissionGraphView("Loading latest capture…", state.selection, canRefresh = true)
        is MissionGraphState.Unavailable -> MissionGraphView(state.message, state.selection, canRefresh = true)
        is MissionGraphState.Captured -> when (val result = state.result) {
            is MissionGraphResult.Ready -> MissionGraphView("Fresh · Read only", result.selection,
                result.publication, true, result.publication.pair.key.revision)
            is MissionGraphResult.Conflict -> MissionGraphView(
                "Conflict · card r${result.selection.cardRevision} / captured r${result.capturedRevision} · Back → catalog Refresh → reopen Graph",
                result.selection, capturedRevision = result.capturedRevision)
            is MissionGraphResult.Unavailable -> MissionGraphView(
                "Unavailable · ${result.reason} · Back → catalog Refresh → reopen Graph", state.selection,
                canRefresh = result.reason != MissionGraphFailure.CatalogRefreshRequired,
                capturedRevision = state.capturedRevision)
            is MissionGraphResult.ProjectionFailed -> MissionGraphView("Projection unavailable", state.selection,
                publication = result.publication, canRefresh = true, capturedRevision = result.capturedRevision)
        }
    }
    if (state == MissionGraphState.Cards) return view
    val selected = view.selection
    return view.copy(status = view.status + "\n" +
        "Mission: ${selected?.mission ?: "not selected"}\n" +
        "Source: ${selected?.let { "${it.sourceNamespace}:${it.sourceId}" } ?: "unknown"}\n" +
        "Card revision: ${selected?.let { "r${it.cardRevision}" } ?: "unknown"}\n" +
        "Captured revision: ${view.capturedRevision?.let { "r$it" } ?: "unknown"}")
}
