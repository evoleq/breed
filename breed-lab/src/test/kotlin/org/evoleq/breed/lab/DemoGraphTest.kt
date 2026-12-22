package org.evoleq.breed.lab

import com.intellij.openapi.diagnostic.ControlFlowException
import java.util.concurrent.CancellationException
import org.evoleq.breed.core.Command
import org.evoleq.breed.core.Event
import org.evoleq.breed.core.Participant
import org.evoleq.breed.core.Role
import org.evoleq.breed.core.Transition
import org.evoleq.breed.lab.ui.demoEdgeStatus
import org.evoleq.breed.lab.ui.demoNodes
import org.evoleq.breed.lab.ui.publishDemoApproval
import kotlin.test.*

class DemoGraphTest {
    @Test
    fun selectedApprovalUsesHostEventIdAndPublishesConfirmedGraph() {
        val fixture = MissionFixture()
        val before = projectDemo(fixture.view())
        assertEquals("human", before.next)
        val approval = assertNotNull(before.approval)
        assertEquals(before, projectDemo(fixture.view()))
        val published = mutableListOf<DemoGraph>()
        val publish: (DemoGraph) -> Unit = { graph ->
            assertEquals(projectDemo(fixture.view()), graph)
            assertEquals(2L, graph.revision)
            published.add(graph)
        }

        val stale = publishDemoApproval(fixture, approval.copy(revision = 0), "stale", publish)
        assertTrue(stale.startsWith("Demo approval rejected:"))
        assertTrue(published.isEmpty())
        assertEquals(before, projectDemo(fixture.view()))

        val wrongTarget = publishDemoApproval(fixture, approval.copy(targetId = "wrong"), "wrong", publish)
        assertTrue(wrongTarget.startsWith("Demo approval rejected:"))
        assertTrue(published.isEmpty())
        assertEquals(before, projectDemo(fixture.view()))

        val eventId = "selected-approval"
        assertEquals("Demo approval recorded", publishDemoApproval(fixture, approval, eventId, publish))
        val after = published.single()
        assertEquals(before.edges.map { it.link.id }, after.edges.map { it.link.id })
        assertEquals(eventId, after.edges.single { it.link.id == "approval" }.event?.id)
        assertEquals(approval.destination, after.phase)
        assertEquals("implementor", after.next)
        assertNull(after.approval)
        assertEquals(
            "Demo approval already delivered",
            publishDemoApproval(fixture, approval, eventId, publish)
        )
        assertEquals(listOf(after), published)
        assertEquals(1, fixture.view().history.count { it.event.id == eventId })
    }

    @Test
    fun publicationFailureRecoversBeforeReplacingTheGraph() {
        assertPublicationRecovery(replaceBeforeFailure = false)
    }

    @Test
    fun publicationFailureRecoversAfterReplacingTheGraph() {
        assertPublicationRecovery(replaceBeforeFailure = true)
    }

    private fun assertPublicationRecovery(replaceBeforeFailure: Boolean) {
        val fixture = MissionFixture()
        val approval = assertNotNull(fixture.view().approval)
        var displayed = projectDemo(fixture.view())
        var attempts = 0
        val feedback = publishDemoApproval(fixture, approval, "recover") { graph ->
            assertEquals(projectDemo(fixture.view()), graph)
            assertFalse(Thread.holdsLock(fixture))
            assertEquals(2L, graph.revision)
            attempts++
            if (attempts == 1 && !replaceBeforeFailure) error("Publication failed before graph replacement")
            displayed = graph
            if (attempts == 1) error("Publication failed after graph replacement")
        }
        assertEquals("Demo approval recorded after refreshing the graph", feedback)
        assertEquals(2, attempts)
        assertEquals(projectDemo(fixture.view()), displayed)
        assertEquals("recover", displayed.edges.single { it.link.id == "approval" }.event?.id)
        assertEquals(1, fixture.view().history.count { it.event.command is Command.Approve })
    }

    @Test
    fun publicationRetryObservesAnInterveningCommit() {
        val fixture = MissionFixture()
        val before = fixture.view()
        val approval = assertNotNull(before.approval)
        val approvalEvent = fixture.approvalEvent(approval).copy(id = "fresh-retry-approval")
        val proposalEvent = Event(
            fixture.genesis.mission, "fresh-retry-proposal", 2L,
            Participant("fixture-implementor", Role.IMPLEMENTOR),
            Command.Propose("Implementor plan")
        )
        val observedRevisions = mutableListOf<Long>()
        var displayed = projectDemo(before)

        val feedback = publishDemoApproval(fixture, approval, approvalEvent.id) { graph ->
            observedRevisions.add(graph.revision)
            displayed = graph
            if (observedRevisions.size == 1) {
                assertIs<Transition.Applied>(fixture.submit(proposalEvent))
                error("Publication failed after graph replacement")
            }
        }

        assertEquals(listOf(2L, 3L), observedRevisions)
        assertEquals("Demo approval recorded after refreshing the graph", feedback)
        val after = fixture.view()
        assertEquals(3L, after.revision)
        assertEquals(before.history.map { it.event } + listOf(approvalEvent, proposalEvent),
            after.history.map { it.event })
        assertEquals(projectDemo(after), displayed)
    }

    @Test
    fun repeatedPublicationFailureReportsTheCommittedApproval() {
        val fixture = MissionFixture()
        val approval = assertNotNull(fixture.view().approval)
        var attempts = 0

        val feedback = publishDemoApproval(fixture, approval, "refresh-failure") {
            attempts++
            error("Publication unavailable")
        }

        assertEquals("Demo approval recorded, but the graph could not be refreshed", feedback)
        assertEquals(2, attempts)
        assertEquals(1, fixture.view().history.count { it.event.id == "refresh-failure" })
    }

    @Test
    fun cancelledPublicationPropagatesWithoutRetryingTheCommittedApproval() {
        val fixture = MissionFixture()
        val approval = assertNotNull(fixture.view().approval)
        val cancellation = CancellationException("Publication cancelled")
        var attempts = 0

        val thrown = assertFailsWith<CancellationException> {
            publishDemoApproval(fixture, approval, "cancelled") {
                attempts++
                throw cancellation
            }
        }

        assertSame(cancellation, thrown)
        assertEquals(1, attempts)
        assertEquals(1, fixture.view().history.count { it.event.id == "cancelled" })
    }

    @Test
    fun cancelledRefreshPropagatesAfterOneObservationRetry() {
        val fixture = MissionFixture()
        val approval = assertNotNull(fixture.view().approval)
        val cancellation = CancellationException("Refresh cancelled")
        val observations = mutableListOf<DemoGraph>()

        val thrown = assertFailsWith<CancellationException> {
            publishDemoApproval(fixture, approval, "cancelled-refresh") { graph ->
                assertEquals(2L, graph.revision)
                observations.add(graph)
                if (observations.size == 1) error("Publication unavailable")
                throw cancellation
            }
        }

        assertSame(cancellation, thrown)
        assertEquals(listOf(projectDemo(fixture.view()), projectDemo(fixture.view())), observations)
        assertEquals(1, fixture.view().history.count { it.event.command is Command.Approve })
        assertEquals(1, fixture.view().history.count { it.event.id == "cancelled-refresh" })
    }

    @Test
    fun ideaControlFlowPropagatesFromEitherPublicationAttempt() {
        for (failingAttempt in 1..2) {
            val fixture = MissionFixture()
            val before = fixture.view()
            val approval = assertNotNull(before.approval)
            val signal = IdeaControlFlowSignal()
            var attempts = 0

            val thrown = assertFailsWith<IdeaControlFlowSignal> {
                publishDemoApproval(fixture, approval, "idea-control-flow") {
                    attempts++
                    if (attempts == failingAttempt) throw signal
                    error("Publication unavailable")
                }
            }

            assertSame(signal, thrown)
            assertEquals(failingAttempt, attempts)
            val after = fixture.view()
            assertEquals(before.revision + 1, after.revision)
            assertEquals(before.history.map { it.event }, after.history.dropLast(1).map { it.event })
            assertEquals("idea-control-flow", after.history.last().event.id)
        }
    }

    private class IdeaControlFlowSignal : RuntimeException(), ControlFlowException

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
