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
}
