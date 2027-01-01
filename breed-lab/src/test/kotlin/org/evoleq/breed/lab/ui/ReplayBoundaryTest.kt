package org.evoleq.breed.lab.ui

import org.evoleq.breed.lab.*
import org.evoleq.breed.lab.host.ReplayRequests
import kotlin.test.*

class ReplayBoundaryTest {
    @Test fun retainedClassicActionsCannotMutateOrConsumeAfterHostDeactivation() {
        val requests = ReplayRequests { true }
        val request = requests.begin("source")
        requests.setActive(true)
        val token = requests.interaction(request)
        val interaction = ReplayGraphInteraction(null, admit = { requests.admitted(token, it) })
        var mutations = 0
        var consumed = 0
        val callbacks = listOf("plus", "minus", "fit", "drag").map { action ->
            componentViewportAction(interaction::apply) {
                mutations++
                if (action == "drag") consumed++
            }
        }
        callbacks.forEach { it() }
        assertEquals(4, mutations)
        assertEquals(1, consumed)
        requests.setActive(false)
        callbacks.forEach { it() }
        assertEquals(4, mutations, "retained Classic camera effects must be rejected")
        assertEquals(1, consumed, "rejected drag must not consume input")
    }

    @Test fun oldObservationAndLocallyRevokedCallbacksStayRejected() {
        val requests = ReplayRequests { true }
        val request = requests.begin("source")
        requests.setActive(true)
        val token = requests.interaction(request)
        val interaction = ReplayGraphInteraction(null, admit = { requests.admitted(token, it) })
        var effects = 0
        val callback = componentViewportAction(interaction::apply) { effects++ }
        requests.nextObservation(token)
        callback()
        assertEquals(0, effects)
        val local = ReplayGraphInteraction(null)
        val revoked = componentViewportAction(local::apply) { effects++ }
        local.revoke()
        revoked()
        assertEquals(0, effects)
    }

    @Test fun defaultDemoViewportRemainsUngated() {
        var effects = 0
        componentViewportAction(null) { effects++ }()
        assertEquals(1, effects)
    }

    @Test fun staleUnavailableAndInactiveFocusExcludedWithFreshRecovery() {
        val replay = recordedReplayShowcase().replay
        val acquisition = ReplayAcquisition("synthetic", "journal", replay.snapshot.state.mission, "capture", 1, 1)
        val resolved = assertIs<ReplayFrameResolution.Resolved>(resolveReplayFrame(replay,
            ReplaySelection.AcceptedEvent("long-question"), acquisition))
        val graph = replay.graphThrough(57)
        val pair = assertIs<ReplayFrameResult.Accepted>(projectReplayFrame(resolved,
            replayPresentationGeometry(graph.nodes.map { it.id }, graph.edges.map { it.id })))
        val failure = ReplayFrameResult.Unavailable(ReplayFrameUnavailable.MissingGeometry)
        val stale = replayPublication(pair, acquisition.copy(observation = 2), 58, failure)
        val staleInteraction = ReplayGraphInteraction(pair, stale)
        assertFalse(replayGraphFocusEnabled(staleInteraction), "stale targets must leave focus traversal")
        assertFalse(replayGraphFocusEnabled(ReplayGraphInteraction(null)))
        assertFalse(replayGraphFocusEnabled(ReplayGraphInteraction(pair, hostEnabled = false)))
        val fresh = ReplayGraphInteraction(pair)
        assertTrue(replayGraphFocusEnabled(fresh), "fresh recovery restores eligibility")
        val target = GraphTarget.Node(pair.projection.nodes.first().id)
        staleInteraction.select(target)
        assertNull(staleInteraction.selected)
        fresh.select(target)
        assertEquals(target, fresh.selected)
    }
}
