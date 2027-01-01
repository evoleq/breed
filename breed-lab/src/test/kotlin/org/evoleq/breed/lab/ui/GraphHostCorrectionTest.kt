package org.evoleq.breed.lab.ui

import kotlin.test.*

class GraphHostCorrectionTest {
    private val state = GraphPositionState(emptyMap(), assignmentReady = true)
    @Test fun acceptedRemovedAndEmptyGroupsLoseSelectionAndContext() {
        for (visible in listOf(emptySet<String>(), setOf("other"))) {
            assertNull(selectionAfterGroupInstall(GraphTarget.Group("custom"), state, visible))
            assertEquals(GraphTarget.Background, visibleGroupContext(GraphTarget.Group("custom"), visible))
        }
    }
    @Test fun failedOrOmittedInstallRetainsSelection() {
        assertEquals(GraphTarget.Group("custom"), selectionAfterGroupInstall(GraphTarget.Group("custom"), null, emptySet()))
        assertEquals(GraphTarget.Group("custom"), selectionAfterGroupInstall(GraphTarget.Group("custom"), state, setOf("custom")))
    }
    @Test fun completedRenameYieldsToFailedMovementSave() {
        val message = renameFeedbackAfterAction("Gruppentitel gespeichert", state, state, GraphPositionAction.Drop("node"))
        assertEquals("Layout nicht gespeichert: failure", hostGraphFeedback(state, null, "Layout nicht gespeichert: failure", message))
    }
    @Test fun completedRenameYieldsToRejectedAssignment() {
        val after = state.copy(assignmentProblem = AssignmentProblem.NO_ROOM)
        val message = renameFeedbackAfterAction("Gruppentitel gespeichert", state, after,
            GraphPositionAction.Assign("node", "group", "r", state.assignmentContext()))
        assertEquals(graphFeedbackText(after, null, "old"), hostGraphFeedback(after, null, "old", message))
    }
    @Test fun completedRenameYieldsToInvalidDrag() {
        assertEquals(graphFeedbackText(state, NodeDropProblem.OUTSIDE_GROUP, "old"),
            hostGraphFeedback(state, NodeDropProblem.OUTSIDE_GROUP, "old", "Gruppentitel gespeichert"))
    }

    private val target = GroupTitleTarget("view", "custom", "Old")
    private fun pending(uncertain: Boolean = false): GraphPositionState {
        val base = state.copy(groupTitles = mapOf("custom" to "Old"))
        val intent = GroupTitleIntent(GroupTitleRequestId("owner"), GroupTitleChange(target, "New"), base.assignmentContext())
        return base.copy(pendingGroupTitle = PendingGroupTitle(intent, uncertain))
    }
    @Test fun matchingReceiptsAdmitFeedbackOnlyAfterActualTransition() {
        for (outcome in GroupTitleOutcome.entries) {
            val before = pending()
            val receipt = GraphPositionAction.GroupTitleCompleted(before.pendingGroupTitle!!.intent, outcome)
            assertNull(admittedGroupTitleReceipt(before, before, receipt), "omitted dispatch")
            val after = graphPositionFlow().evolve(before, receipt).state
            assertEquals(AdmittedGroupTitleReceipt(receipt.intent, outcome), admittedGroupTitleReceipt(before, after, receipt))
            if (outcome == GroupTitleOutcome.Saved) assertEquals("New", after.groupTitles["custom"])
            assertNull(admittedGroupTitleReceipt(after, graphPositionFlow().evolve(after, receipt).state, receipt), "duplicate")
        }
    }
    @Test fun wrongAndStaleReceiptsCannotConsumeSuccessorOrChangeFeedback() {
        val before = pending()
        val intent = before.pendingGroupTitle!!.intent
        val wrongIntents = listOf(intent.copy(requestId = GroupTitleRequestId("old")),
            intent.copy(change = intent.change.copy(title = "Wrong")),
            intent.copy(change = intent.change.copy(target = target.copy(groupId = "missing"))),
            intent.copy(context = intent.context.copy(titles = emptyMap())))
        for (wrong in wrongIntents) for (outcome in GroupTitleOutcome.entries) {
            val receipt = GraphPositionAction.GroupTitleCompleted(wrong, outcome)
            val after = graphPositionFlow().evolve(before, receipt).state
            assertEquals(before, after)
            assertNull(admittedGroupTitleReceipt(before, after, receipt))
            assertEquals("current feedback", renameFeedbackAfterAction("current feedback", before, after, receipt))
        }
    }
    @Test fun pendingAndUncertainRenameKeepPrecedenceOverOtherErrors() {
        for (uncertain in listOf(false, true)) {
            val before = pending(uncertain).copy(assignmentProblem = AssignmentProblem.NO_ROOM)
            val message = renameFeedbackAfterAction("old terminal", before, before, GraphPositionAction.Drop("node"))
            assertEquals("old terminal", message)
            assertEquals(if (uncertain) "Speicherstatus unklar · explizit Reload verwenden" else "Gruppentitel wird gespeichert …",
                hostGraphFeedback(before, NodeDropProblem.OUTSIDE_GROUP, "failure", message))
            if (uncertain) {
                val receipt = GraphPositionAction.GroupTitleCompleted(before.pendingGroupTitle!!.intent, GroupTitleOutcome.Saved)
                val after = graphPositionFlow().evolve(before, receipt).state
                assertEquals(before, after)
                assertNull(admittedGroupTitleReceipt(before, after, receipt))
            }
        }
    }
    @Test fun nonGroupSelectionAndContextArePreserved() {
        for (target in listOf(GraphTarget.Node("node"), GraphTarget.Background, GraphTarget.Edge("edge"))) {
            assertEquals(target, selectionAfterGroupInstall(target, state, emptySet()))
            assertEquals(target, visibleGroupContext(target, emptySet()))
        }
    }
    private data class Menu(val target: GraphTarget)
    @Test fun obsoleteAssignmentChoiceCannotBorrowSuccessor() {
        for (visible in listOf(emptySet<String>(), setOf("other"))) {
            for (successorTarget in listOf(GraphTarget.Node("otherNode"), GraphTarget.Group("other"))) {
                val origin = Menu(GraphTarget.Group("custom"))
                val successor = Menu(successorTarget)
                var expectedReads = 0
                var commands = 0
                var dismissals = 0
                var focus = 0
                var current: Menu? = successor
                val memberships: Map<String, LayoutMembership> = mapOf("node" to LayoutMembership.Free)
                var after = memberships
                if (assignmentMenuAdmitted(origin, current, origin.target, visible)) {
                    expectedReads++
                    commands++
                    after = mapOf("node" to LayoutMembership.Group("custom"))
                    current = null
                    dismissals++
                    focus++
                }
                assertEquals(0, expectedReads)
                assertEquals(0, commands)
                assertEquals(0, dismissals)
                assertEquals(0, focus)
                assertEquals(memberships, after)
                assertSame(successor, current)
            }
        }
    }
    @Test fun newerTerminalRenameFailureSupersedesHistoricalProblems() {
        for (old in listOf(state.copy(assignmentProblem = AssignmentProblem.NO_ROOM),
            state.copy(dropProblem = NodeDropProblem.OUTSIDE_GROUP))) {
            val failure = "Gruppentitel nicht gespeichert"
            assertEquals(failure, hostGraphFeedback(old, null, "old storage", failure))
            val retired = renameFeedbackAfterAction(failure, old, old, GraphPositionAction.Drop("node"))
            assertNull(retired)
            assertEquals(graphFeedbackText(old, null, "new movement failure"),
                hostGraphFeedback(old, null, "new movement failure", retired))
        }
    }

    @Test fun ownAssignmentMenuRequiresIdentityAndVisibleGroupButAllowsNodeIntoEmptyDefinition() {
        val group = Menu(GraphTarget.Group("custom"))
        assertTrue(assignmentMenuAdmitted(group, group, group.target, setOf("custom")))
        assertFalse(assignmentMenuAdmitted(group, group, group.target, emptySet()))
        assertFalse(assignmentMenuAdmitted(group, group.copy(), group.target, setOf("custom")))
        assertFalse(assignmentMenuAdmitted(group, null, group.target, setOf("custom")))
        val node = Menu(GraphTarget.Node("node"))
        // Destination eligibility belongs to Assign; an empty definition is not a visible menu group.
        assertTrue(assignmentMenuAdmitted(node, node, node.target, emptySet()))
        assertFalse(assignmentMenuAdmitted(node, node.copy(), node.target, emptySet()))
    }
    @Test fun admittedRenameFailureThenMovementAndAssignmentTakeFeedbackOwnership() {
        for (old in listOf(pending().copy(assignmentProblem = AssignmentProblem.NO_ROOM),
            pending().copy(dropProblem = NodeDropProblem.OUTSIDE_GROUP))) {
            val receipt = GraphPositionAction.GroupTitleCompleted(old.pendingGroupTitle!!.intent, GroupTitleOutcome.DefiniteFailure)
            val after = graphPositionFlow().evolve(old, receipt).state
            assertNotNull(admittedGroupTitleReceipt(old, after, receipt))
            val failure = "Gruppentitel nicht gespeichert"
            assertEquals(failure, hostGraphFeedback(after, null, "old", failure))
            assertEquals(graphFeedbackText(after, NodeDropProblem.OUTSIDE_GROUP, "old"),
                hostGraphFeedback(after, NodeDropProblem.OUTSIDE_GROUP, "old", failure))
            val movable = after.copy(positions = mapOf("node" to LayoutPoint(0f, 0f)))
            val movement = graphPositionFlow().evolve(movable, GraphPositionAction.Drop("node")).state
            val retired = renameFeedbackAfterAction(failure, after, movement, GraphPositionAction.Drop("node"))
            assertNull(retired)
            assertEquals("new movement failure", hostGraphFeedback(movement, null, "new movement failure", retired))
            val action = GraphPositionAction.Assign("node", "group", "r", after.assignmentContext())
            val rejected = after.copy(assignmentProblem = AssignmentProblem.STORAGE_FAILURE, dropProblem = null)
            assertEquals(graphFeedbackText(rejected, null, "old"), hostGraphFeedback(rejected, null, "old",
                renameFeedbackAfterAction(failure, after, rejected, action)))
        }
    }

}
