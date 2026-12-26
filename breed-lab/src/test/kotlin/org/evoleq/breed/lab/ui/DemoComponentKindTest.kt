package org.evoleq.breed.lab.ui

import androidx.compose.ui.geometry.Offset
import org.evoleq.breed.core.Transition
import org.evoleq.breed.lab.*
import kotlin.test.*

class DemoComponentKindTest {
    private fun assertUnboundHuman(view: MissionView) {
        val components = demoComponents.map {
            if (it.id == "human") it.copy(participant = null, label = "Service") else it
        }
        val geometry = components.mapIndexed { i, c -> c.id to Offset(100f * i, 20f) }.toMap()
        val result = assertIs<DemoPreviewResult.Accepted>(
            projectDemoPreview(projectDemo(view, components), geometry))
        assertTrue(result.projection.edges.isEmpty())
        assertNull(result.evidence.approval)
        assertNull(result.evidence.next)
        assertNull(result.evidence.participants.single { it.componentId == "human" }.participant)
        assertEquals(DraftKind.HUMAN, result.projection.nodes.single { it.id == "human" }.kind)
    }

    @Test fun unboundHumanBeforeApproval() = assertUnboundHuman(MissionFixture().view())

    @Test fun unboundHumanAfterApproval() {
        val fixture = MissionFixture()
        assertIs<Transition.Applied>(fixture.approve(assertNotNull(fixture.view().approval)))
        assertUnboundHuman(fixture.view())
    }
}
