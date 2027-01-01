package org.evoleq.breed.lab.ui

import androidx.compose.ui.geometry.Offset
import org.evoleq.breed.lab.MissionFixture
import org.evoleq.breed.lab.projectDemo
import kotlin.test.*

class DemoPreviewViewportContractTest {
    @Test fun selectionKeepsViewportLiveAndCompositionReentryGetsAFreshCapability() {
        val owner = DemoPreviewLifetime()
        val token = owner.activate(Any())
        val graph = projectDemo(MissionFixture().view())
        val pair = assertIs<DemoPreviewResult.Accepted>(projectDemoPreview(graph,
            graph.components.mapIndexed { i, node -> node.id to Offset(35f, i * 130f) }.toMap()))
        assertTrue(owner.publish(token, pair))
        val captured = owner.viewportAction(token)
        val observation = owner.observationGeneration()
        var changes = 0
        captured.apply { changes++ }
        assertTrue(owner.select(token, PreviewKey(DEMO_PREVIEW_SCOPE, PreviewKind.Node, pair.projection.nodes.first().id)))
        assertEquals(observation, owner.observationGeneration())
        captured.apply { changes++ }
        assertEquals(2, changes)
        captured.revoke()
        val remounted = owner.viewportAction(token)
        captured.apply { changes += 100 }
        remounted.apply { changes++ }
        assertEquals(3, changes)
        assertTrue(owner.publish(token, pair.copy()))
        remounted.apply { changes += 100 }
        owner.viewportAction(token).apply { changes++ }
        assertEquals(4, changes)
    }
}
