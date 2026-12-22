package org.evoleq.breed.lab

import evoleq.toolkit.evolution.Evolution
import evoleq.toolkit.evolution.Evolve
import evoleq.toolkit.evolution.Transition as Step
import evoleq.toolkit.evolution.IdTransition
import evoleq.toolkit.evolution.times
import org.evoleq.breed.core.Transition
import kotlin.test.*

private data object UnmatchedApprovalInput : ApprovalInput

class DemoApprovalTest {
    @Test
    fun realStagesComposeWithIdentityAndRequireDecisionFirst() {
        val fixture = MissionFixture()
        val approval = assertNotNull(fixture.view().approval)
        val event = fixture.approvalEvent(approval)
        val before = ApprovalStep.Pending(replay(fixture.genesis, fixture.view().history.map { it.event }).first)
        val request = ApprovalRequested(approval, event.id)
        val decide = decideApproval(event.participant)
        val describe = describeApproval
        val identity = IdTransition<ApprovalStep, ApprovalRequested, ApprovalEffect>()
        val composed = decide * describe
        val applied = assertIs<Transition.Applied>(assertIs<ApprovalStep.Decided>(composed(before, request).state).decision)
        val flow = demoApprovalFlow(event.participant)
        for ((state, input) in listOf(
            before to request,
            before to request.copy(approval = approval.copy(revision = 0)),
            ApprovalStep.Pending(applied.state) to request
        )) {
            val result = composed(state, input)
            assertEquals(result, (identity * composed)(state, input))
            assertEquals(result, (composed * identity)(state, input))
            assertEquals(result, flow.evolve(state, input))
            assertFailsWith<IllegalStateException> { (describe * decide)(state, input) }
        }
        assertEquals(
            listOf(
                ApprovalEffect.Commit(applied.state),
                ApprovalEffect.Publish,
                ApprovalEffect.Feedback("Demo approval recorded")
            ),
            flow.evolve(before, request).commands
        )
        val unchanged: Evolution<ApprovalStep, ApprovalEffect> = Evolve(before)
        assertEquals(unchanged, flow.evolve(before, UnmatchedApprovalInput))
    }

    @Test
    fun observationStageExtendsCompositionWithoutChangingApprovalEffects() {
        val fixture = MissionFixture()
        val view = fixture.view()
        val approval = assertNotNull(view.approval)
        val event = fixture.approvalEvent(approval)
        val before = replay(fixture.genesis, view.history.map { it.event }).first
        val request = ApprovalRequested(approval, event.id)
        val decide = decideApproval(event.participant)
        val applied = assertIs<Transition.Applied>(
            assertIs<ApprovalStep.Decided>(decide(ApprovalStep.Pending(before), request).state).decision
        )
        val decideWithTrace = lift(decide)
        val describeWithTrace = lift(describeApproval)
        val observe: Step<TracedApproval, ApprovalRequested, ApprovalEffect> = { state, input ->
            val step = state.step
            check(step is ApprovalStep.Decided) { "Observation requires a decision" }
            val trace = when (step.decision) {
                is Transition.Applied -> Outcome.Applied
                is Transition.Rejected -> Outcome.Rejected
                is Transition.Duplicate -> Outcome.Duplicate
            }
            Evolve(state.copy(observation = Observation(input.eventId, trace)))
        }
        for ((snapshot, input, outcome) in listOf(
            Triple(before, request, Outcome.Applied),
            Triple(before, request.copy(approval = approval.copy(revision = 0)), Outcome.Rejected),
            Triple(applied.state, request, Outcome.Duplicate)
        )) {
            val state = TracedApproval(ApprovalStep.Pending(snapshot))
            val original = (decide * describeApproval)(state.step, input)
            val extended = ((decideWithTrace * describeWithTrace) * observe)(state, input)
            assertEquals(extended, (decideWithTrace * (describeWithTrace * observe))(state, input))
            assertEquals(original.state, extended.state.step)
            assertEquals(original.commands, extended.commands)
            assertEquals(Observation(input.eventId, outcome), extended.state.observation)
            assertFailsWith<IllegalStateException> { (observe * decideWithTrace * describeWithTrace)(state, input) }
        }
        assertEquals(view, fixture.view())
    }

    private enum class Outcome { Applied, Rejected, Duplicate }
    private data class Observation(val eventId: String, val outcome: Outcome)
    private data class TracedApproval(val step: ApprovalStep, val observation: Observation? = null)

    private fun lift(
        step: Step<ApprovalStep, ApprovalRequested, ApprovalEffect>
    ): Step<TracedApproval, ApprovalRequested, ApprovalEffect> = { state, input ->
        val result = step(state.step, input)
        Evolution(state.copy(step = result.state), result.commands)
    }
}
