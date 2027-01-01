package org.evoleq.breed.lab.ui

import androidx.compose.runtime.mutableStateOf
import kotlin.test.*

class GraphGroupTitleDialogTest {
    private val target = GroupTitleTarget("view", "custom", "Old")
    private val environment = GroupTitleEnvironment("view", emptySet(), setOf("custom"))
    private fun state() = GraphPositionState(positions=mapOf("node" to LayoutPoint(5f,9f)),
        memberships=mapOf("node" to LayoutMembership.Group("custom")),
        groupBounds=mapOf("custom" to GraphBounds(0f,0f,200f,100f)), groupTitles=mapOf("custom" to "Old"), assignmentReady=true)
    @Test fun ownGroupOpensOneTypedOwnerAndPrefillsWithoutPublishing() {
        val owner=mutableStateOf(TitleOwner())
        val before=state()
        var buffer=""
        var observed=0
        groupTitleOpenCallback(owner,{before},{environment},target,0,{observed++},{true},{true}) { buffer=it }
        assertNotNull(owner.value.active, "eligible custom group must open the existing title owner")
        assertEquals(TitleTarget.Group(target,before.assignmentContext()),owner.value.active!!.target)
        assertEquals("Old",buffer)
        assertEquals(1,observed)
        assertEquals("Old",before.groupTitles["custom"])
    }
    @Test fun declaredMissingWrongScopeAndUnavailableCannotOpen() {
        for ((s,e,t,a) in listOf(
            listOf(state(),environment.copy(declaredIds=setOf("custom")),target,true),
            listOf(state().copy(groupTitles=emptyMap()),environment,target,true),
            listOf(state(),environment,target.copy(viewId="other"),true),
            listOf(state(),environment,target,false))) {
            assertNull(beginGroupTitle(TitleOwner(),s as GraphPositionState,e as GroupTitleEnvironment,t as GroupTitleTarget,a as Boolean).active)
        }
    }
    @Test fun obsoleteOpenDoesNotObserveOrInitialize() {
        val owner=mutableStateOf(TitleOwner(generation=2))
        var calls=0
        groupTitleOpenCallback(owner,{state()},{environment},target,1,{calls++},{true},{true}) {calls++}
        assertEquals(0,calls)
    }
    @Test fun invalidRemainsCorrectableThenOneIntentWaitsForMatchingReceipt() {
        val layout = state()
        val owner = mutableStateOf(beginGroupTitle(TitleOwner(),layout,environment,target,true))
        val token = owner.value.active!!
        var observed=0
        var accepted=0
        var committed=layout
        fun apply(text: String) = groupTitleApplyCallback(owner,token,text,{committed},{environment},
            {observed++},{true}) { decision ->
            if (decision is GroupTitleDecision.Accepted) {
                accepted++
                val action=GraphPositionAction.RenameGroup(GroupTitleRequestId("dialog:1"),target,
                    decision.change.title,(token.target as TitleTarget.Group).context)
                val evolved=graphPositionFlow(environment).evolve(committed,action)
                assertEquals(1,evolved.commands.size)
                committed=evolved.state
            }
        }
        apply("\n")
        assertEquals(token,owner.value.active)
        apply(" New ")
        assertNull(owner.value.active)
        apply("Again")
        assertEquals(2,observed)
        assertEquals(1,accepted)
        assertEquals("Old",committed.groupTitles["custom"])
        val intent=committed.pendingGroupTitle!!.intent
        committed=graphPositionFlow(environment).evolve(committed,
            GraphPositionAction.GroupTitleCompleted(intent,GroupTitleOutcome.Saved)).state
        assertEquals("New",committed.groupTitles["custom"])
    }
    @Test fun sourceReplacementDuringApplyCannotCompleteOrConsumeSuccessor() {
        val owner=mutableStateOf(beginGroupTitle(TitleOwner(),state(),environment,target,true))
        val token=owner.value.active!!
        val successor=token.copy(serial=token.serial+1,generation=token.generation+1)
        var completed=0
        groupTitleApplyCallback(owner,token,"New",{state()},{environment}, {
            owner.value=owner.value.copy(generation=successor.generation,active=successor)
        },{true}) {completed++}
        assertEquals(0,completed)
        assertEquals(successor,owner.value.active)
    }
    @Test fun unchangedConsumesWithoutIntentAndObsoleteCallbackCannotObserve() {
        val owner=mutableStateOf(beginGroupTitle(TitleOwner(),state(),environment,target,true))
        val token=owner.value.active!!
        var observations=0
        var completions=0
        repeat(2) {
            groupTitleApplyCallback(owner,token,"Old",{state()},{environment},{observations++},{true}) {
                assertEquals(GroupTitleDecision.Unchanged,it); completions++
            }
        }
        assertEquals(1,observations)
        assertEquals(1,completions)
        assertNull(owner.value.active)
    }
    @Test fun changedLayoutRejectsBeforeSourceObservation() {
        val owner=mutableStateOf(beginGroupTitle(TitleOwner(),state(),environment,target,true))
        val token=owner.value.active!!
        groupTitleApplyCallback(owner,token,"New",{state().copy(groupTitles=mapOf("custom" to "Other"))},
            {environment},{fail("unavailable callback observed source")},{true}) {fail("completed")}
        assertNull(owner.value.active)
    }

    @Test fun rejectedOwnerCannotObserveWaitingValidSource() {
        val scope = "ui004-synthetic-process-v1"
        val revision = PreviewRevision(syntheticRows(), syntheticGeometry)
        val source = mutableStateOf(revision)
        val accepted = observeTitleSource(TitleOwner(), source, revision, scope)
        val rejected = observeTitleSource(accepted, source, revision.copy(geometry = emptyMap()), scope)
        assertNotNull(rejected.publication.scene)
        assertNotNull(rejected.sourceFailure)
        for (blocked in listOf(rejected.copy(publication = rejected.publication.copy(failure = null)),
            rejected.copy(sourceFailure = null))) {
            val owner = mutableStateOf(blocked)
            var syncs = 0
            var initializations = 0
            val commands = mutableListOf<GraphPositionCommand>()
            groupTitleOpenCallback(owner, { state() }, { environment }, target, blocked.generation, {
                syncs++
                owner.value = observeTitleSource(owner.value, source, revision, scope)
            }, { true }, { true }) {
                initializations++
                commands += graphPositionFlow(environment).evolve(state(), GraphPositionAction.RenameGroup(
                    GroupTitleRequestId("unexpected"), target, "New", state().assignmentContext())).commands
            }
            assertEquals(0, syncs)
            assertEquals(0, initializations)
            assertTrue(commands.isEmpty())
            assertSame(blocked, owner.value)
            owner.value = observeTitleSource(owner.value, source, revision, scope)
            groupTitleOpenCallback(owner, { state() }, { environment }, target, owner.value.generation,
                { syncs++ }, { true }, { true }) { initializations++ }
            assertEquals(1, syncs)
            assertEquals(1, initializations)
            assertNotNull(owner.value.active)
        }
    }

}
