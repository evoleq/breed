package org.evoleq.breed.lab

import org.evoleq.breed.core.Transition
import org.evoleq.breed.core.evolve
import kotlin.test.*

private data object UnmatchedApprovalInput : ApprovalInput

class DemoApprovalTest {
    @Test
    fun flowDescribesOneKernelDecisionWithoutInstallingIt() {
        val fixture = MissionFixture()
        val view = fixture.view()
        val approval = assertNotNull(view.approval)
        val event = fixture.approvalEvent(approval)
        val before = replay(fixture.genesis, view.history.map { it.event }).first
        val request = ApprovalRequested(approval, event.id)
        val flow = demoApprovalFlow(event.participant)

        val result = flow.evolve(before, request)
        assertSame(before, result.state)
        val applied = assertIs<Transition.Applied>(result.commands.submittedDecision())
        assertEquals(evolve(before, event), applied)
        assertEquals(before.journal + event, applied.state.journal)
        assertEquals(before.revision + 1, applied.state.revision)

        val stale = request.copy(approval = approval.copy(revision = 0))
        val wrongTarget = request.copy(approval = approval.copy(targetId = "wrong"))
        for (invalid in listOf(stale, wrongTarget)) {
            val rejected = flow.evolve(before, invalid)
            assertSame(before, rejected.state)
            assertIs<Transition.Rejected>(rejected.commands.submittedDecision())
        }

        val duplicate = flow.evolve(applied.state, request)
        assertSame(applied.state, duplicate.state)
        assertEquals(applied.state, assertIs<Transition.Duplicate>(duplicate.commands.submittedDecision()).state)
        assertEquals(view, fixture.view())
    }

    @Test
    fun kernelAdmissionRejectsAnUnregisteredHuman() {
        val fixture = MissionFixture()
        val view = fixture.view()
        val approval = assertNotNull(view.approval)
        val event = fixture.approvalEvent(approval)
        val before = replay(fixture.genesis, view.history.map { it.event }).first
        val request = ApprovalRequested(approval, event.id)
        val unregistered = event.participant.copy(id = "unregistered-human")

        val result = demoApprovalFlow(unregistered).evolve(before, request)

        assertIs<Transition.Rejected>(result.commands.submittedDecision())
        assertSame(before, result.state)
        assertEquals(view, fixture.view())
    }

    @Test
    fun unmatchedInputIsIdentityAndSubmissionRequiresExactlyOneDecision() {
        val fixture = MissionFixture()
        val view = fixture.view()
        val approval = assertNotNull(view.approval)
        val event = fixture.approvalEvent(approval)
        val before = replay(fixture.genesis, view.history.map { it.event }).first
        val flow = demoApprovalFlow(event.participant)

        val unmatched = flow.evolve(before, UnmatchedApprovalInput)
        assertSame(before, unmatched.state)
        assertTrue(unmatched.commands.isEmpty())
        assertFailsWith<IllegalStateException> { unmatched.commands.submittedDecision() }

        val decision = evolve(before, event)
        assertSame(decision, listOf(decision).submittedDecision())
        assertFailsWith<IllegalStateException> { listOf(decision, decision).submittedDecision() }
        assertEquals(view, fixture.view())
    }
}
