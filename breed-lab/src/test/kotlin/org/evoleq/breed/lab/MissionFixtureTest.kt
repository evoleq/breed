package org.evoleq.breed.lab

import org.evoleq.breed.core.*
import kotlin.test.*

class MissionFixtureTest {
    @Test
    fun approvalBecomesObservedOnlyAfterApplication() {
        val fixture = MissionFixture()
        val before = fixture.view()
        assertEquals(Phase.INITIAL_GATE, before.phase)
        assertEquals(1L, before.revision)
        assertEquals(listOf(Phase.INITIAL_GATE), before.history.map { it.to })
        val approval = assertNotNull(before.approval)
        assertEquals(Phase.IMPLEMENTOR_PLAN, approval.destination)
        assertIs<Transition.Applied>(fixture.approve(approval))
        val after = fixture.view()
        assertEquals(2L, after.revision)
        assertEquals(Phase.IMPLEMENTOR_PLAN, after.phase)
        assertEquals(listOf(Phase.INITIAL_GATE, Phase.IMPLEMENTOR_PLAN), after.history.map { it.to })
        assertNull(after.approval)
        assertIs<Transition.Rejected>(fixture.approve(approval))
        assertEquals(after, fixture.view())
    }

    @Test
    fun staleAndWrongTargetPreserveTheView() {
        val fixture = MissionFixture()
        val before = fixture.view()
        val approval = assertNotNull(before.approval)
        assertIs<Transition.Rejected>(fixture.approve(approval.copy(revision = 0)))
        assertIs<Transition.Rejected>(fixture.approve(approval.copy(targetId = "wrong")))
        assertEquals(before, fixture.view())
    }

    @Test
    fun trustedBoundaryRejectsImpersonationAndHandlesDuplicateDelivery() {
        val fixture = MissionFixture()
        val before = fixture.view()
        val event = fixture.approvalEvent(assertNotNull(before.approval))
        val impostor = event.copy(participant = Participant("impostor", Role.HUMAN))
        assertIs<Transition.Rejected>(fixture.submit(impostor))
        assertEquals(before, fixture.view())
        val applied = assertIs<Transition.Applied>(fixture.submit(event))
        assertEquals(event, applied.state.journal.last())
        assertEquals(applied.state, replay(fixture.genesis, applied.state.journal).first)
        val duplicate = assertIs<Transition.Duplicate>(fixture.submit(event))
        assertEquals(applied.state, duplicate.state)
    }
}
