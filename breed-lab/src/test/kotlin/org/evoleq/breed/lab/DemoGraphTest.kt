package org.evoleq.breed.lab

import org.evoleq.breed.core.Command
import org.evoleq.breed.core.Transition
import org.evoleq.breed.lab.ui.demoEdgeStatus
import org.evoleq.breed.lab.ui.demoNodes
import kotlin.test.*

class DemoGraphTest {
    @Test
    fun rendererDistinguishesProposalFromResponsibilityTransferAtBothRevisions() {
        val fixture = MissionFixture()
        val before = projectDemo(fixture.view())
        assertEquals(
            mapOf("proposal" to "Observed proposal", "approval" to "Possible transfer"),
            before.edges.associate { it.link.id to demoEdgeStatus(it) }
        )

        assertIs<Transition.Applied>(fixture.approve(assertNotNull(before.approval)))
        val after = projectDemo(fixture.view())
        assertEquals(
            mapOf("proposal" to "Observed proposal", "approval" to "Observed transfer"),
            after.edges.associate { it.link.id to demoEdgeStatus(it) }
        )
    }

    @Test
    fun projectsOnlyConfirmedResponsibilityTransfers() {
        val fixture = MissionFixture()
        val before = fixture.view()
        val graph = projectDemo(before)
        assertEquals(listOf(true, false), graph.edges.map { it.event != null })
        val approval = assertNotNull(graph.approval)
        val event = fixture.approvalEvent(approval)
        for (invalid in listOf(
            event.copy(mission = "other"),
            event.copy(command = Command.Approve("other")),
            event.copy(revision = 0),
            event.copy(participant = event.participant.copy(id = "other"))
        )) {
            assertIs<Transition.Rejected>(fixture.submit(invalid))
            assertEquals(graph, projectDemo(fixture.view()))
        }
        val applied = assertIs<Transition.Applied>(fixture.submit(event))
        val after = projectDemo(fixture.view())
        assertEquals(graph.edges.map { it.link.id }, after.edges.map { it.link.id })
        assertEquals(event, after.edges.last().event)
        assertEquals("implementor", after.next)
        assertEquals(2L, after.revision)
        assertNull(after.approval)
        assertIs<Transition.Duplicate>(fixture.submit(event))
        assertEquals(after, projectDemo(fixture.view()))
        val (state, history) = replay(fixture.genesis, applied.state.journal)
        assertEquals(after, projectDemo(MissionView(state.phase, state.revision, null, history)))
    }

    @Test
    fun rendererUsesProjectedLabelsAndPlacesNeutralService() {
        val components = demoComponents.map { it.copy(label = "Named ${it.id}") } +
            DemoComponent("service", "Neutral service", parentId = "implementor")
        val nodes = demoNodes(projectDemo(MissionFixture().view(), components))
        assertEquals(components.map { it.id }, nodes.map { it.id })
        assertEquals(listOf("Named reviewer", "Named human (next)", "Named implementor",
            "Neutral service"), nodes.map { it.label })
        assertEquals(listOf(.125f, .375f, .625f, .875f), nodes.map { it.center })
        assertEquals("implementor", nodes.last().parentId)
    }

    @Test
    fun unknownHumanMappingCannotExposeGraphConnectionsOrApproval() {
        val fixture = MissionFixture()
        val before = fixture.view()
        assertIs<Transition.Applied>(fixture.approve(assertNotNull(before.approval)))
        val after = fixture.view()
        val human = demoComponents.single { it.id == "human" }
        for (participant in listOf(null, assertNotNull(human.participant).copy(id = "other"))) {
            val components = demoComponents.map { if (it.id == human.id) it.copy(participant = participant) else it }
            for (view in listOf(before, after)) {
                val graph = projectDemo(view, components)
                assertEquals(components, graph.components)
                assertTrue(graph.edges.isEmpty())
                assertNull(graph.approval)
                assertNull(graph.next)
            }
        }
    }

    @Test
    fun topologyLabelsAndNeutralComponentsDoNotDriveTransitions() {
        val view = MissionFixture().view()
        val renamed = demoComponents.map { it.copy(label = "Renamed") } +
            DemoComponent("service", "Service", parentId = "implementor")
        val graph = projectDemo(view, renamed)
        assertEquals(projectDemo(view).edges, graph.edges)
        assertEquals(renamed, graph.components)
        val unknown = projectDemo(view, renamed.filterNot { it.id == "human" })
        assertTrue(unknown.edges.isEmpty())
        assertNull(unknown.approval)
        val unexpected = view.copy(history = view.history.map {
            it.copy(event = it.event.copy(participant = it.event.participant.copy(id = "other")))
        })
        assertNull(projectDemo(unexpected).approval)
        assertTrue(projectDemo(unexpected).edges.none { it.event != null })
    }
}
