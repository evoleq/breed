package org.evoleq.breed.lab.ui

import androidx.compose.ui.geometry.Offset
import org.evoleq.breed.lab.*
import kotlin.test.*

class ReplayPresentationTest {
    @Test fun compactRowRetainsEveryEndpointAndFitsTwoCardsAtNarrowWidthWithoutScalingText() {
        val endpoints = listOf(GraphEndpoint.Role("owner"), GraphEndpoint.Role("reviewer"),
            GraphEndpoint.Role("implementor"), GraphEndpoint.Result, GraphEndpoint.Unknown)
        val geometry = replayPresentationGeometry(endpoints)
        assertEquals(endpoints, geometry.keys.toList())
        assertEquals(5, geometry.values.toSet().size)
        assertTrue(geometry.values.all { it.x.isFinite() && it.y == 0f })
        val camera = replayGraphCamera(GraphBounds(-16f, -16f, 964f, 240f), 404f, 200f)
        assertEquals(1f, camera.zoom)
        assertTrue(geometry.getValue(endpoints[1]).x + 180f + 32f <= 404f)
        assertEquals(Offset(752f, 0f), geometry.getValue(GraphEndpoint.Unknown))
    }

    @Test fun connectedEndpointsLeadWithoutDroppingUnconnectedNodes() {
        val a = GraphEndpoint.Role("a")
        val b = GraphEndpoint.Role("b")
        val endpoints = listOf(GraphEndpoint.Unknown, a, GraphEndpoint.Result, b)
        val geometry = replayPresentationGeometry(endpoints, listOf(GraphEdgeId(a, b, TransferKind.INFORMATION)))
        assertEquals(listOf(a, b, GraphEndpoint.Unknown, GraphEndpoint.Result), geometry.keys.toList())
        assertEquals(endpoints.toSet(), geometry.keys)
    }

    @Test fun compactLabelsPreserveIdentityCountsLabelOwnershipAndOrderedPrefixEvidence() {
        val replay = recordedReplayShowcase().replay
        val acquisition = ReplayAcquisition("synthetic", "journal", replay.snapshot.state.mission, "capture", 1, 1)
        val resolved = assertIs<ReplayFrameResolution.Resolved>(resolveReplayFrame(replay,
            ReplaySelection.AcceptedEvent("long-question"), acquisition))
        val endpoints = replay.graphThrough(57).nodes.map { it.id }
        val compact = assertIs<ReplayFrameResult.Accepted>(projectReplayFrame(resolved, replayPresentationGeometry(endpoints, replay.graphThrough(57).edges.map { it.id })))
        val previous = assertIs<ReplayFrameResult.Accepted>(projectReplayFrame(resolved,
            endpoints.mapIndexed { i, endpoint -> endpoint to Offset(i * 320f, 0f) }.toMap()))
        assertEquals(previous.evidence, compact.evidence)
        assertEquals(previous.projection.nodes.map { it.id }, compact.projection.nodes.map { it.id })
        val displayed = replayPresentationEdges(compact)
        assertEquals(compact.projection.edges.map { it.id }, displayed.map { it.id })
        assertEquals(listOf("INFORMATION ×29", "INFORMATION ×28"), displayed.map { it.label })
        for (edge in displayed) {
            val target = compact.projection.labelTarget(edge.id)
            assertEquals(GraphTarget.Edge(edge.id), target)
            val inspection = assertIs<ReplayInspection.Present>(inspectReplayTarget(compact, target))
            assertFalse(inspection.events.any { it.event?.id == "later-answer" })
            assertEquals(inspectReplayTarget(previous, target), inspection)
        }
        assertTrue(compact.projection.edges.all { it.label.contains(" → ") })
    }
}
