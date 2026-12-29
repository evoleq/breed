package org.evoleq.breed.lab.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.Constraints
import org.evoleq.breed.core.Transition
import org.evoleq.breed.lab.MissionFixture
import org.evoleq.breed.lab.projectDemo
import kotlin.test.*

class DemoReviewRegressionTest {
    private fun pair(fixture: MissionFixture = MissionFixture()): DemoPreviewResult.Accepted {
        val graph = projectDemo(fixture.view())
        return assertIs<DemoPreviewResult.Accepted>(projectDemoPreview(graph,
            graph.components.mapIndexed { i, c -> c.id to Offset(35f, i * 130f) }.toMap()))
    }

    @Test fun capturedViewportActionsAreRevokedAcrossTheFullLifetimeTable() {
        for (replacement in listOf("inactive", "equal reentry", "source", "observation", "dispose", "composition")) {
            val owner = DemoPreviewLifetime()
            val source = Any()
            val token = owner.activate(source)
            val read = pair()
            owner.publish(token, read)
            val captured = owner.viewportAction(token)
            var viewport = 0
            captured.apply { viewport++ }
            assertEquals(1, viewport)
            when (replacement) {
                "inactive" -> owner.deactivate()
                "equal reentry" -> { owner.deactivate(); owner.publish(owner.activate(source), read) }
                "source" -> owner.publish(owner.replace(Any()), read)
                "observation" -> owner.publish(token, read.copy())
                "dispose" -> owner.dispose()
                "composition" -> captured.revoke()
            }
            // Same admission used by transform, zoom and fit callbacks while still mounted.
            repeat(3) { captured.apply { viewport++ } }
            assertEquals(1, viewport, replacement)
        }
    }

    @Test fun narrowWorldMeasurementPreservesPaintPickAgreementForNodesAndLabels() {
        val scene = GraphHitScene(mapOf("n" to GraphBounds(-20f, 10f, 180f, 66f)), emptyMap(),
            mapOf("e" to listOf(LayoutPoint(-70f, -40f), LayoutPoint(220f, -40f))),
            mapOf("label" to GraphBounds(-50f, 100f, 240f, 21f)), mapOf("label" to "e"))
        val density = 2f
        val constraints = demoWorldConstraints(scene, Constraints.fixed(300, 240), density)
        val origin = demoBoardOrigin(scene)
        for ((id, bounds) in scene.nodes + scene.labels) {
            val paintedWidth = minOf(bounds.width, constraints.maxWidth / density)
            for (zoom in listOf(.2f, .5f, 1f, 3f)) {
                for (inside in listOf(true, false)) {
                    val world = LayoutPoint(bounds.x + paintedWidth + if (inside) -.25f else .25f, bounds.y + 5f)
                    val pan = Offset(11f, 7f)
                    val screen = (Offset(world.x, world.y) - origin) * zoom + pan
                    val inverse = (screen - pan) / zoom + origin
                    val target = graphTargetAt(scene, LayoutPoint(inverse.x, inverse.y), 0f)
                    val expected = if (!inside) GraphTarget.Background else if (id == "n") GraphTarget.Node("n") else GraphTarget.Edge("e")
                    assertEquals(expected, target, "$id zoom=$zoom inside=$inside")
                }
            }
        }
        assertTrue(origin.x <= -70f && origin.y <= -40f, "negative routes must fit the board")
    }

    @Test fun targetRemainsTheActualProposalWithPendingAndConfirmedAdapterEvidence() {
        val fixture = MissionFixture()
        repeat(2) { revision ->
            val graph = projectDemo(fixture.view())
            val read = pair(fixture)
            assertNotNull(graph.target)
            assertTrue(demoTargetText(read.evidence).startsWith("Target: ${graph.target} ·"), "revision=$revision")
            if (revision == 0) assertIs<Transition.Applied>(fixture.approve(assertNotNull(fixture.view().approval)))
            else assertNull(read.evidence.approval)
        }
    }
}
