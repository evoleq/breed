package org.evoleq.breed.lab.ui

import androidx.compose.ui.geometry.Offset
import org.evoleq.breed.core.Transition
import org.evoleq.breed.lab.*
import kotlin.test.*

class DemoPreviewProjectionTest {
    private fun geometry(graph: DemoGraph) = graph.components.mapIndexed { index, component ->
        component.id to Offset(index * 100f, 20f)
    }.toMap()
    private fun read(graph: DemoGraph) = assertIs<DemoPreviewResult.Accepted>(
        projectDemoPreview(graph, geometry(graph)))

    @Test fun actualSyntheticViewsPreservePendingAndConfirmedEvidenceWithoutChangingTheFixture() {
        val fixture = MissionFixture()
        val beforeView = fixture.view()
        val beforeGraph = projectDemo(beforeView)
        val before = read(beforeGraph)
        assertEquals(beforeView, fixture.view())
        assertEquals(DemoReadProvenance.SyntheticProjectDemo, before.evidence.provenance)
        assertEquals(beforeGraph.phase, before.evidence.phase)
        assertEquals(beforeGraph.revision, before.evidence.revision)
        assertEquals(beforeGraph.target, before.evidence.proposalId)
        assertEquals(beforeGraph.plan, before.evidence.proposalText)
        assertEquals(beforeGraph.components.map { DemoParticipantRead(it.id, it.participant, it.parentId) }, before.evidence.participants)
        assertEquals(DemoResponsibilityRead("human", demoComponents.single { it.id == "human" }.participant!!), before.evidence.next)
        val pending = before.evidence.edges.single { it.id == "approval" }
        assertEquals("human" to "implementor", pending.from to pending.to)
        assertEquals(DemoEventRead.Pending, pending.event)
        val approval = assertNotNull(beforeGraph.approval)
        assertEquals(DemoApprovalRead(approval.revision, approval.targetId,
            approval.destination), before.evidence.approval)
        val proposal = beforeGraph.edges.single { it.link.id == "proposal" }.event!!
        assertEquals(DemoEventRead.Confirmed(proposal.mission, proposal.id, proposal.revision, proposal.participant),
            before.evidence.edges.single { it.id == "proposal" }.event)
        val event = fixture.approvalEvent(approval).copy(id = "demo-preview-confirmed")
        assertIs<Transition.Applied>(fixture.submit(event))
        val afterView = fixture.view()
        val afterGraph = projectDemo(afterView)
        val after = read(afterGraph)
        assertEquals(afterView, fixture.view())
        assertEquals(afterGraph.phase, after.evidence.phase)
        assertEquals(afterGraph.revision, after.evidence.revision)
        assertEquals(before.evidence.proposalId, after.evidence.proposalId)
        assertNull(after.evidence.approval)
        assertEquals(DemoResponsibilityRead("implementor", demoComponents.single { it.id == "implementor" }.participant!!),
            after.evidence.next)
        val confirmed = after.evidence.edges.single { it.id == "approval" }
        assertEquals(pending.from to pending.to, confirmed.from to confirmed.to)
        assertEquals(DemoEventRead.Confirmed(event.mission, event.id, event.revision, event.participant), confirmed.event)
        assertEquals(listOf(false, true), before.projection.edges.map { it.pending })
        assertEquals(listOf(false, false), after.projection.edges.map { it.pending })
        assertEquals(listOf("reviewer" to "human", "human" to "implementor"), after.projection.edges.map { it.from to it.to })
        // Replay receives only the fixture's confirmed journal, never imported graph data.
        val (state, history) = replay(fixture.genesis, afterView.history.map { it.event })
        assertEquals(after, read(projectDemo(MissionView(state.phase, state.revision, null, history))))
    }

    @Test fun unknownHumanSuppressesAllConnectionsAndResponsibilityAtBothRevisions() {
        val fixture = MissionFixture()
        val before = fixture.view()
        assertIs<Transition.Applied>(fixture.approve(before.approval!!))
        val after = fixture.view()
        val human = demoComponents.single { it.id == "human" }
        for (participant in listOf(null, human.participant!!.copy(id = "other"))) {
            val components = demoComponents.map { if (it.id == human.id) it.copy(participant = participant) else it }
            for (view in listOf(before, after)) {
                val result = read(projectDemo(view, components))
                assertTrue(result.projection.edges.isEmpty())
                assertTrue(result.evidence.edges.isEmpty())
                assertNull(result.evidence.approval)
                assertNull(result.evidence.next)
                assertNull(result.evidence.proposalId)
                assertEquals(participant, result.evidence.participants.single { it.componentId == "human" }.participant)
            }
        }
    }

    @Test fun declaredRoleKindsSurviveMissingAndMismatchedBindingsAtBothRevisions() {
        val fixture = MissionFixture()
        val before = fixture.view()
        assertIs<Transition.Applied>(fixture.approve(assertNotNull(before.approval)))
        val expectedKinds = mapOf("reviewer" to DraftKind.ROLE, "human" to DraftKind.HUMAN,
            "implementor" to DraftKind.ROLE)
        for (slot in demoComponents) {
            val declaredParticipant = assertNotNull(slot.participant)
            val mismatchedRole = assertNotNull(demoComponents.first {
                it.participant?.role != declaredParticipant.role
            }.participant)
            for (participant in listOf(null, declaredParticipant.copy(id = "other"), mismatchedRole)) {
                val components = demoComponents.map {
                    if (it.id == slot.id) it.copy(label = "Service", participant = participant) else it
                }
                for (view in listOf(before, fixture.view())) {
                    val graph = projectDemo(view, components)
                    val result = read(graph)
                    assertEquals(expectedKinds, result.projection.nodes.associate { it.id to it.kind })
                    assertEquals("Service", result.projection.nodes.single { it.id == slot.id }.title)
                    assertEquals(components.map { DemoParticipantRead(it.id, it.participant, it.parentId) },
                        result.evidence.participants)
                    assertEquals(graph.edges.map { it.link.from to it.link.to },
                        result.projection.edges.map { it.from to it.to })
                    assertEquals(graph.approval?.let { DemoApprovalRead(it.revision, it.targetId, it.destination) },
                        result.evidence.approval)
                    assertEquals(graph.next?.let { id -> DemoResponsibilityRead(id,
                        assertNotNull(components.single { it.id == id }.participant)) }, result.evidence.next)
                    assertEquals(graph.target, result.evidence.proposalId)
                }
            }
        }
    }

    @Test fun namesAndNeutralComponentsAreContentWhileIdentityAndGeometryHaveSeparateOwners() {
        val fixture = MissionFixture()
        val renamed = demoComponents.map { it.copy(label = "Same neutral label") } + DemoComponent("service", "Same neutral label", parentId = "implementor")
        val before = fixture.view()
        assertIs<Transition.Applied>(fixture.approve(before.approval!!))
        for (view in listOf(before, fixture.view())) {
            val graph = projectDemo(view, renamed)
            val result = read(graph)
            assertEquals(renamed.map { it.label }, result.projection.nodes.map { it.title })
            assertEquals(listOf(DraftKind.ROLE, DraftKind.HUMAN, DraftKind.ROLE, DraftKind.SERVICE),
                result.projection.nodes.map { it.kind })
            assertEquals(graph.edges.map { it.link.from to it.link.to }, result.projection.edges.map { it.from to it.to })
            assertEquals("implementor", result.evidence.participants.last().parentId)
            assertNull(result.evidence.participants.last().participant)
            val moved = assertIs<DemoPreviewResult.Accepted>(projectDemoPreview(graph, geometry(graph).mapValues { it.value + Offset(2f, 3f) }))
            assertEquals(result.evidence, moved.evidence)
            assertEquals(result.projection.snapshot, moved.projection.snapshot)
            assertNotEquals(result.projection.nodes, moved.projection.nodes)
            result.projection.snapshot.elements().forEach {
                val key = PreviewKey.decode(it.id)
                assertEquals(DEMO_PREVIEW_SCOPE, key.graph)
                assertEquals(it.id, key.encoded())
            }
            assertTrue(result.projection.snapshot.elements().map { it.id }.toSet().intersect(
                syntheticRows().map { it.id }.toSet()).isEmpty())
            val wire = PreviewCandidate.Accepted(result.projection).encodePreviewGraphJson()
            for (excluded in listOf("fixture-human", "reviewer-plan", "Same neutral label", "SyntheticProjectDemo", "revision", "participant", "proposalId", "position")) assertFalse(wire.contains(excluded))
        }
    }

    @Test fun invalidInputReturnsTypedFailureRatherThanPartialEvidence() {
        val graph = projectDemo(MissionFixture().view())
        assertIs<PreviewCandidate.Invalid>(assertIs<DemoPreviewResult.ProjectionFailure>(
            projectDemoPreview(graph.copy(components = graph.components + graph.components.first()), geometry(graph))).candidate)
        val dangling = graph.copy(edges = graph.edges.map { it.copy(link = it.link.copy(to = "absent")) })
        assertIs<PreviewCandidate.Invalid>(assertIs<DemoPreviewResult.ProjectionFailure>(projectDemoPreview(dangling, geometry(graph))).candidate)
        assertIs<PreviewCandidate.Unavailable>(assertIs<DemoPreviewResult.ProjectionFailure>(projectDemoPreview(graph, emptyMap())).candidate)
        assertEquals(DemoPreviewResult.InvalidResponsibility("absent"), projectDemoPreview(graph.copy(next = "absent"), geometry(graph)))
    }
}
