package org.evoleq.breed.lab.ui

import org.evoleq.breed.lab.*
import kotlin.test.*

class ReplayPickingTest {
    @Test fun actualR57RoutesChooseQuestionsAtBothManualScales() {
        val replay = recordedReplayShowcase().replay
        val resolved = assertIs<ReplayFrameResolution.Resolved>(resolveReplayFrame(replay,
            ReplaySelection.AcceptedEvent("long-question"),
            ReplayAcquisition("synthetic", "journal", replay.snapshot.state.mission, "capture", 1, 1)))
        val graph = replay.graphThrough(57)
        val pair = assertIs<ReplayFrameResult.Accepted>(projectReplayFrame(resolved,
            replayPresentationGeometry(graph.nodes.map { it.id }, graph.edges.map { it.id })))
        val edges = replayPresentationEdges(pair)
        val positions = pair.projection.nodes.associate { it.id to it.position }
        val hints = graphRoutes(edges.map { GraphConnection(it.id, it.from, it.to, it.label) })
        val routes = edges.zip(hints).associate { (edge, hint) -> edge.id to graphRoute(edge, positions, hint,
            positions.values.maxOf { it.y + 66f }, (edges.size + 1) * 32f) }
        val scene = GraphHitScene(emptyMap(), emptyMap(), routes.mapValues { (_, route) ->
            route.points.map { LayoutPoint(it.x, it.y) }
        })
        val expectedIds = graph.edges.first().eventIds
        assertEquals(29, expectedIds.size)
        for ((point, zoom) in listOf(LayoutPoint(90f, 130f) to .2f, LayoutPoint(111f, 130f) to 1f)) {
            assertEquals(2, graphHitsAt(scene, point, 7f / zoom).size)
            val target = replayTargetAt(scene, point, 7f / zoom)
            assertEquals(GraphTarget.Edge(edges.first().id), target)
            val inspection = assertIs<ReplayInspection.Present>(inspectReplayTarget(pair, target))
            assertEquals(expectedIds, inspection.events.mapNotNull { it.event?.id })
        }
    }

    @Test fun priorityOwnershipTiesAndBackgroundKeepTheirMeaning() {
        val point = LayoutPoint(0f, 0f)
        val bounds = GraphBounds(-1f, -1f, 2f, 2f)
        val paths = linkedMapOf("first" to listOf(point, LayoutPoint(10f, 0f)),
            "last" to listOf(point, LayoutPoint(10f, 0f)))
        val scene = GraphHitScene(emptyMap(), emptyMap(), paths)
        assertEquals(GraphTarget.Edge("last"), replayTargetAt(scene, point, 7f))
        assertEquals(listOf(GraphHit.Edge("last"), GraphHit.Edge("first")), graphHitsAt(scene, point, 7f))
        val label = scene.copy(labels = mapOf("label" to bounds), labelOwners = mapOf("label" to "first"))
        assertEquals(GraphTarget.Edge("first"), replayTargetAt(label, point, 7f))
        assertEquals(GraphTarget.Node("node"), replayTargetAt(label.copy(nodes = mapOf("node" to bounds)), point, 7f))
        assertEquals(GraphTarget.Background, replayTargetAt(scene, LayoutPoint(100f, 100f), 7f))
        assertEquals(GraphTarget.Background, replayTargetAt(GraphHitScene(emptyMap(), emptyMap(), emptyMap()), point, 7f))
    }
}
