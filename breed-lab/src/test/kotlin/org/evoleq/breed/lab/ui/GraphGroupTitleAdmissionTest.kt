package org.evoleq.breed.lab.ui

import androidx.compose.runtime.mutableStateOf
import kotlin.test.*

class GraphGroupTitleAdmissionTest {
    private val scope = "ui004-synthetic-process-v1"
    private val env = GroupTitleEnvironment(scope, emptySet(), setOf("custom"))
    private fun layout() = GraphPositionState(mapOf("node" to LayoutPoint(5f, 9f)),
        memberships = mapOf("node" to LayoutMembership.Group("custom")),
        groupBounds = mapOf("custom" to GraphBounds(0f, 0f, 400f, 200f)),
        groupTitles = mapOf("custom" to "Old"), assignmentReady = true)
    private fun request(s: GraphPositionState) = GraphPositionAction.RenameGroup(
        GroupTitleRequestId("r1"), GroupTitleTarget(scope, "custom", "Old"), "New", s.assignmentContext())

    private fun rejected(change: (GraphPositionAction.RenameGroup) -> GraphPositionAction.RenameGroup,
        retired: Boolean = false, available: Boolean = true) {
        var state = layout().let { if (retired) it.copy(completedGroupTitleRequests = setOf(GroupTitleRequestId("r1"))) else it }
        val beforeLayout = state
        val revision = PreviewRevision(syntheticRows(), syntheticGeometry)
        val source = mutableStateOf(revision)
        val owner = mutableStateOf(observeTitleSource(TitleOwner(), source, revision, scope))
        val key = PreviewKey(scope, PreviewKind.Node, "review")
        owner.value = beginTitle(owner.value, key, true)
        owner.value = applyTitle(owner.value, owner.value.active!!, "Session edit", true, scope).owner
        // A successor editor must also survive the obsolete proof callback.
        owner.value = beginTitle(owner.value, key, true)
        val beforeOwner = owner.value
        source.value = revision.copy(geometry = emptyMap())
        var syncs = 0
        var publications = 0
        var enqueues = 0
        val action = change(request(state))
        if (admitGroupTitleHostRequest(action, { state }, { env }, { available }, {
                syncs++
                owner.value = observeTitleSource(owner.value, source, source.value, scope)
            })) {
            val evolved = graphPositionFlow(env).evolve(state, action)
            state = evolved.state
            publications++
            enqueues += evolved.commands.size
        }
        assertEquals(0, syncs, "obsolete request must reject before observing intermediate source")
        assertEquals(0, publications)
        assertEquals(0, enqueues)
        assertEquals(beforeLayout, state)
        assertSame(beforeOwner, owner.value)
        assertEquals(beforeOwner.generation, owner.value.generation)
        assertEquals("Session edit", owner.value.publication.scene!!.nodes.first { it.id == "review" }.title)
    }
    @Test fun staleExpectedContextCannotObserveSource() = rejected({ it.copy(expected = it.expected.copy(titles = emptyMap())) })
    @Test fun retiredIdentityCannotObserveSource() = rejected({ it }, retired = true)
    @Test fun missingIdentityCannotObserveSource() = rejected({ it.copy(requestId = null) })
    @Test fun blankIdentityCannotObserveSource() = rejected({ it.copy(requestId = GroupTitleRequestId(" ")) })
    @Test fun wrongScopeCannotObserveSource() = rejected({ it.copy(target = it.target.copy(viewId = "foreign")) })
    @Test fun unavailableCannotObserveSource() = rejected({ it }, available = false)

    @Test fun invalidAndUnchangedInputRetainCommandFreeBehavior() {
        val state = layout()
        for (text in listOf("Old", "\nX")) {
            var syncs = 0
            val action = request(state).copy(text = text)
            assertTrue(admitGroupTitleHostRequest(action, { state }, { env }, { true }, { syncs++ }))
            val result = graphPositionFlow(env).evolve(state, action)
            assertEquals(1, syncs)
            assertEquals(state, result.state)
            assertTrue(result.commands.isEmpty())
        }
    }

    @Test fun admittedRequestSynchronizesOnceAndDescribesOneWrite() {
        val state = layout()
        val action = request(state)
        var syncs = 0
        assertTrue(admitGroupTitleHostRequest(action, { state }, { env }, { true }, { syncs++ }))
        val result = graphPositionFlow(env).evolve(state, action)
        assertEquals(1, syncs)
        assertEquals(1, result.commands.size)
        assertEquals(state.copy(pendingGroupTitle = result.state.pendingGroupTitle), result.state)
    }
    @Test fun revokedContextOrAvailabilityDuringSyncCannotEmitCommand() {
        for (context in listOf(true, false)) {
            var state = layout()
            val action = request(state)
            var available = true
            var commands = 0
            var syncs = 0
            if (admitGroupTitleHostRequest(action, { state }, { env }, { available }, {
                    syncs++
                    if (context) state = state.copy(groupTitles = mapOf("custom" to "Successor"))
                    else available = false
                })) commands += graphPositionFlow(env).evolve(state, action).commands.size
            assertEquals(1, syncs)
            assertEquals(0, commands)
            assertEquals(if (context) layout().copy(groupTitles = mapOf("custom" to "Successor")) else layout(), state)
        }
    }
}
