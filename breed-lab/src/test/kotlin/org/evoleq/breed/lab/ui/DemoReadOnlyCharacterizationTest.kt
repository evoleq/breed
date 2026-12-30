package org.evoleq.breed.lab.ui

import androidx.compose.ui.geometry.Offset
import org.evoleq.breed.core.Transition
import org.evoleq.breed.lab.MissionFixture
import org.evoleq.breed.lab.projectDemo
import kotlin.test.*

/** Existing read boundaries only; no Compose host or approval-isolation claim. */
class DemoReadOnlyCharacterizationTest {
    @Test fun labelPickingResolvesTheAcceptedTransferAtPendingAndConfirmedRevisions() {
        val fixture = MissionFixture()
        repeat(2) { revision ->
            val observation = fixture.view()
            val graph = projectDemo(observation)
            val geometry = graph.components.mapIndexed { index, component ->
                component.id to Offset(index * 310f, 20f)
            }.toMap()
            val accepted = assertIs<DemoPreviewResult.Accepted>(projectDemoPreview(graph, geometry))
            val transfer = accepted.projection.edges.single { it.id == "approval" }
            val owner = accepted.projection.labelTarget(transfer.id)
            assertEquals(GraphTarget.Edge("approval"), owner)
            val key = PreviewKey(DEMO_PREVIEW_SCOPE, PreviewKind.Label, transfer.id)
            assertEquals(listOf(key.copy(kind = PreviewKind.Edge).encoded()), accepted.projection.snapshot[key.encoded()])
            val routed = route(transfer, geometry)
            // Controlled bounds exercise the ordinary picker, not Compose text measurement.
            val scene = GraphHitScene(emptyMap(), emptyMap(),
                mapOf(transfer.id to routed.points.map { LayoutPoint(it.x, it.y) }),
                mapOf("transfer-label" to GraphBounds(routed.label.x - 2f, routed.label.y - 2f, 4f, 4f)),
                mapOf("transfer-label" to owner.id))
            val picked = graphTargetAt(scene, LayoutPoint(routed.label.x, routed.label.y), 1f)
            assertEquals(owner, picked)
            val evidence = accepted.evidence.edges.single { it.id == assertIs<GraphTarget.Edge>(picked).id }
            assertEquals("human" to "implementor", evidence.from to evidence.to)
            if (revision == 0) assertEquals(DemoEventRead.Pending, evidence.event)
            else assertIs<DemoEventRead.Confirmed>(evidence.event)
            assertEquals(GraphTarget.Background, graphTargetAt(scene, LayoutPoint(-100f, -100f), 1f))
            assertEquals(observation, fixture.view())
            if (revision == 0) {
                // Explicit legacy setup advances the fixture; reading and picking above do not.
                assertIs<Transition.Applied>(fixture.approve(assertNotNull(observation.approval)))
            }
        }
    }
}
