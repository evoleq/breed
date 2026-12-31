package org.evoleq.breed.lab.ui

import androidx.compose.ui.geometry.Offset
import kotlin.test.*
import org.evoleq.breed.lab.*

class ReplayGraphSlotTest {
    @Test fun observedLoopHasAnExposedSelectableCorridor() {
        val edge = DraftEdge("loop", "review", "review", "Observed INFORMATION ×1", false, true)
        val route = graphRoute(edge, mapOf("review" to Offset.Zero))
        assertTrue(route.points[1].x != route.points[2].x,
            "A recorded self transfer must expose a horizontal selectable corridor")
        assertTrue(route.points.last() != route.points[route.points.lastIndex - 1],
            "The observed loop must have a nonzero arrow segment")
    }
    @Test fun revokedPointerFocusAndViewportCallbacksCannotMutateThePair() {
        val replay = recordedReplayShowcase().replay
        val acquisition = ReplayAcquisition("synthetic", "journal", replay.snapshot.state.mission, "capture", 1, 1)
        val resolved = assertIs<ReplayFrameResolution.Resolved>(resolveReplayFrame(replay,
            ReplaySelection.AcceptedEvent("long-question"), acquisition))
        val geometry = replay.graphThrough(0).nodes.mapIndexed { i, node -> node.id to Offset(i * 320f, 0f) }.toMap()
        val pair = assertIs<ReplayFrameResult.Accepted>(projectReplayFrame(resolved, geometry))
        val observation = ReplayGraphInteraction(pair)
        val target = GraphTarget.Edge(pair.projection.edges.first().id)
        val captured = { observation.select(target) }
        captured()
        assertEquals(target, observation.selected)
        assertFalse(assertIs<ReplayInspection.Present>(inspectReplayTarget(pair, target)).events.any { it.event?.id == "later-answer" })
        observation.revoke()
        captured()
        var viewportMutations = 0
        observation.apply { viewportMutations++ }
        assertNull(observation.selected)
        assertEquals(0, viewportMutations)
        val unavailable = ReplayGraphInteraction(null)
        unavailable.select(target)
        assertNull(unavailable.selected)
    }

    @Test fun allocatedCorridorsHaveDistinctLanesAndLoopPorts() {
        val positions = mapOf("a" to Offset.Zero, "b" to Offset(320f, 0f))
        val edges = listOf(DraftEdge("one", "a", "b", "one", false, true),
            DraftEdge("two", "a", "b", "two", false, true),
            DraftEdge("loop", "a", "a", "loop", false, true))
        val hints = graphRoutes(edges.map { GraphConnection(it.id, it.from, it.to, it.label) })
        val routes = edges.zip(hints).map { (edge, hint) -> graphRoute(edge, positions, hint, 66f, 128f) }
        assertEquals(3, routes.map { it.label.y }.toSet().size)
        assertTrue(routes.zipWithNext().all { (a, b) -> b.label.y - a.label.y >= 32f })
        assertTrue(routes.last().points[1].x != routes.last().points[2].x)
    }
}
