package org.evoleq.breed.lab

import org.evoleq.breed.core.Command
import org.evoleq.breed.core.Transition
import kotlin.test.*

class DemoGraphTest {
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
