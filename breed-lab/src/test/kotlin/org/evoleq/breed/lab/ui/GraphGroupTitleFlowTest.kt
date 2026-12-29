package org.evoleq.breed.lab.ui

import kotlin.test.*

class GraphGroupTitleFlowTest {
    private val env = GroupTitleEnvironment("view", emptySet(), setOf("custom"))
    private val flow = graphPositionFlow(env)
    private val target = GroupTitleTarget("view", "custom", "Old")
    private fun state() = GraphPositionState(mapOf("node" to LayoutPoint(5f, 9f)),
        memberships = mapOf("node" to LayoutMembership.Group("custom")),
        groupBounds = mapOf("custom" to GraphBounds(0f, 0f, 400f, 200f),
            "other" to GraphBounds(500f, 0f, 200f, 100f)),
        groupTitles = mapOf("custom" to "Old", "other" to "Other"), assignmentReady = true)
    private fun request(s: GraphPositionState = state(), id: String? = "r1", text: String = " New ") =
        GraphPositionAction.RenameGroup(id?.let(::GroupTitleRequestId), target, text, s.assignmentContext())
    private fun intent() = GroupTitleIntent(GroupTitleRequestId("r1"), GroupTitleChange(target, "New"), state().assignmentContext())
    private fun pending(uncertain: Boolean = false) = state().copy(pendingGroupTitle = PendingGroupTitle(intent(), uncertain))

    @Test fun acceptedDecisionEmitsOneDescriptionWithoutPublishing() {
        val before = state()
        val result = flow.evolve(before, request())
        assertEquals(listOf(GraphPositionCommand.PersistGroupTitle(intent())), result.commands)
        assertEquals(before.copy(pendingGroupTitle = PendingGroupTitle(intent())), result.state)
        assertEquals("Old", result.state.groupTitles["custom"])
    }
    @Test fun invalidNoopMissingIdentityAndUnavailableHaveNoCommands() {
        for (r in listOf(request(id = null), request(id = " "), request(text = "Old"), request(text = "\nX"),
            request().copy(target = target.copy(expectedTitle = "stale")), request().copy(target = target.copy(groupId = "missing")),
            request().copy(target = target.copy(viewId = "foreign")), request().copy(expected = state().assignmentContext().copy(titles = emptyMap())))) {
            assertEquals(state(), flow.evolve(state(), r).state)
            assertTrue(flow.evolve(state(), r).commands.isEmpty())
        }
        for (e in listOf(env.copy(available = false), env.copy(visibleIds = emptySet()), env.copy(declaredIds = setOf("custom"))))
            assertTrue(graphPositionFlow(e).evolve(state(), request()).commands.isEmpty())
        assertTrue(graphPositionFlow().evolve(state(), request()).commands.isEmpty())
    }
    @Test fun matchingSuccessChangesOnlyTitleAndRetiresIdentity() {
        val result = flow.evolve(pending(), GraphPositionAction.GroupTitleCompleted(intent(), GroupTitleOutcome.Saved))
        val expected = state().copy(groupTitles = state().groupTitles + ("custom" to "New"), completedGroupTitleRequests = setOf(GroupTitleRequestId("r1")))
        assertEquals(expected, result.state)
        assertTrue(result.commands.isEmpty())
        assertEquals(expected, flow.evolve(expected, GraphPositionAction.GroupTitleCompleted(intent(), GroupTitleOutcome.Saved)).state)
        assertTrue(flow.evolve(expected, request(expected).copy(target = target.copy(expectedTitle = "New"), text = "Third")).commands.isEmpty())
    }
    @Test fun wrongReceiptsAndCompetingRequestsCannotReleaseOwner() {
        for (i in listOf(intent().copy(requestId = GroupTitleRequestId("wrong")), intent().copy(change = GroupTitleChange(target.copy(viewId = "else"), "New")),
            intent().copy(change = GroupTitleChange(target.copy(groupId = "other"), "New")),
            intent().copy(change = GroupTitleChange(target, "Different")), intent().copy(context = intent().context.copy(titles = emptyMap()))))
            for (outcome in GroupTitleOutcome.entries)
                assertEquals(pending(), flow.evolve(pending(), GraphPositionAction.GroupTitleCompleted(i, outcome)).state)
        assertEquals(pending(), flow.evolve(pending(), request(id = "r2")).state)
    }
    @Test fun definiteFailureClearsOnlyItsPendingAndNeverReplaysCompletedId() {
        val done = flow.evolve(pending(), GraphPositionAction.GroupTitleCompleted(intent(), GroupTitleOutcome.DefiniteFailure)).state
        assertEquals(state().copy(completedGroupTitleRequests = setOf(GroupTitleRequestId("r1"))), done)
        assertTrue(flow.evolve(done, request()).commands.isEmpty())
        val fresh = flow.evolve(done, request(id = "fresh"))
        assertEquals(1, fresh.commands.size)
        for (outcome in GroupTitleOutcome.entries)
            assertEquals(fresh.state, flow.evolve(fresh.state, GraphPositionAction.GroupTitleCompleted(intent(), outcome)).state)
        val installed = flow.evolve(done, GraphPositionAction.Install(done.positions, done.memberships, done.groupBounds, done.groupTitles)).state
        assertEquals(done.completedGroupTitleRequests, installed.completedGroupTitleRequests)
        assertTrue(flow.evolve(installed, request()).commands.isEmpty())
    }
    @Test fun uncertaintyIsStickyEvenForLaterSuccessUntilExplicitReconciliation() {
        val uncertain = flow.evolve(pending(), GraphPositionAction.GroupTitleCompleted(intent(), GroupTitleOutcome.Uncertain)).state
        assertEquals(pending(true), uncertain)
        for (outcome in GroupTitleOutcome.entries)
            assertEquals(uncertain, flow.evolve(uncertain, GraphPositionAction.GroupTitleCompleted(intent(), outcome)).state)
    }
    @Test fun renameExcludesOtherTransactionsAndOtherTransactionsExcludeRename() {
        val s = state()
        val actions = listOf(GraphPositionAction.Move("node", LayoutPoint(1f, 1f)), GraphPositionAction.Cancel("node", LayoutPoint(0f, 0f)),
            GraphPositionAction.Translate(s.positions, LayoutPoint(1f, 1f)), GraphPositionAction.Drop("node"), GraphPositionAction.DropSet(setOf("node")),
            GraphPositionAction.Detach("node", "d"), GraphPositionAction.CreateGroup("new", "New", setOf("node"), "c"),
            GraphPositionAction.FinishNode(NodeDragSnapshot("node", GraphBounds(5f, 9f, 180f, 66f), NodeDragLimit.Free)),
            GraphPositionAction.ConfirmAssignment("a"), GraphPositionAction.CancelAssignment("a"),
            GraphPositionAction.DetachWritten("node", "d"), GraphPositionAction.DetachFailed("node", "d"),
            GraphPositionAction.GroupCreationWritten("c"), GraphPositionAction.GroupCreationFailed("c"),
            GraphPositionAction.AssignmentWritten("a"), GraphPositionAction.AssignmentFailed("a"),
            GraphPositionAction.Install(emptyMap()), GraphPositionAction.Assign("node", "custom", "a", s.assignmentContext()))
        for (busy in listOf(pending(), pending(true))) for (action in actions) {
            val result = flow.evolve(busy, action)
            assertEquals(busy, result.state, "blocked $action")
            assertTrue(result.commands.isEmpty())
        }
        val confirmation = GraphPositionAction.Assign("node", "custom", "a", s.assignmentContext())
        for (busy in listOf(s.copy(pendingDetaches = mapOf("node" to PendingDetach("d", LayoutMembership.Group("custom")))),
            s.copy(assignmentConfirmation = confirmation), s.copy(assignmentReady = false),
            s.copy(pendingGroupCreation = PendingGroupCreation("new", "New", setOf("node"), "c", s.positions, s.groupBounds)),
            s.copy(pendingAssignment = PendingAssignment("node", "custom", "a", LayoutPoint(1f, 1f), s.assignmentContext()))))
            assertTrue(flow.evolve(busy, request(busy)).commands.isEmpty())
    }
    @Test fun compositionIsDeterministicAndHostBoundaryExplicitlyFails() {
        assertEquals(flow.evolve(state(), request()), flow.evolve(state(), request()))
        val fragment = groupTitleFlow(env)
        val described = fragment.evolve(state(), request())
        assertEquals(described, flow.evolve(state(), request()))
        for (outcome in GroupTitleOutcome.entries) {
            val receipt = GraphPositionAction.GroupTitleCompleted(intent(), outcome)
            assertEquals(fragment.evolve(described.state, receipt), flow.evolve(described.state, receipt))
        }
        val receipt = unsupportedGroupTitleCommand(GraphPositionCommand.PersistGroupTitle(intent()))
        assertEquals(GroupTitleOutcome.DefiniteFailure, receipt.outcome)
        assertNull(flow.evolve(pending(), receipt).state.pendingGroupTitle)
    }
}
