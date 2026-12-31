package org.evoleq.breed.lab.ui

import org.evoleq.breed.lab.*
import kotlin.test.*

class ReplayFailurePublicationTest {
    private fun pair(): ReplayFrameResult.Accepted {
        val replay = recordedReplayShowcase().replay
        val acquisition = ReplayAcquisition("synthetic", "journal", replay.snapshot.state.mission, "capture", 1, 1)
        val resolved = assertIs<ReplayFrameResolution.Resolved>(resolveReplayFrame(replay,
            ReplaySelection.AcceptedEvent("long-question"), acquisition))
        val graph = replay.graphThrough(57)
        return assertIs<ReplayFrameResult.Accepted>(projectReplayFrame(resolved,
            replayPresentationGeometry(graph.nodes.map { it.id }, graph.edges.map { it.id })))
    }
    @Test fun sameAcquisitionFailureRetainsSafePairButNotActionsAndRecoveryIsFresh() {
        val pair = pair()
        val failure = ReplayFrameResult.Unavailable(ReplayFrameUnavailable.MissingGeometry)
        val stale = assertIs<ReplayPublication.Stale>(replayPublication(pair, pair.key.acquisition.copy(observation = 2), 58, failure))
        assertSame(pair, stale.pair)
        val interaction = ReplayGraphInteraction(stale.pair, stale)
        var graphActions = 0
        var navigation = 0
        interaction.graphAction { graphActions++ }
        interaction.select(GraphTarget.Node(pair.projection.nodes.first().id))
        assertNull(interaction.selected)
        assertEquals(0, graphActions)
        ReplayNavigation(interaction, {}, { navigation++ }, {}).navigate(ReplaySelection.Origin)
        assertEquals(1, navigation)
        assertIs<ReplayPublication.Fresh>(replayPublication(pair, pair.key.acquisition, 57, pair))
    }
    @Test fun rewindReplacementAndInvalidSelectionCannotShowUnsafeEvidence() {
        val pair = pair()
        val failure = ReplayFrameResult.Unavailable(ReplayFrameUnavailable.MissingGeometry)
        assertIs<ReplayPublication.Unavailable>(replayPublication(pair, pair.key.acquisition, 56, failure))
        assertIs<ReplayPublication.Unavailable>(replayPublication(pair, pair.key.acquisition.copy(captureId = "new"), 58, failure))
        assertIs<ReplayPublication.Unavailable>(replayPublication(pair, pair.key.acquisition, null, failure))
    }
}
