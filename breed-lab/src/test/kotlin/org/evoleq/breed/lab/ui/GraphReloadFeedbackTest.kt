package org.evoleq.breed.lab.ui

import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.createTempDirectory
import kotlin.io.path.deleteRecursively
import kotlin.io.path.ExperimentalPathApi
import kotlin.test.*

/** What a host shows after a Reload receipt. Uses the host's receipt owner, publication and display rules. */
class GraphReloadFeedbackTest {
    private val scope = "ui004-synthetic-process-v1"
    private val layout = GraphLayout(scope, mapOf("n" to LayoutPoint(1f, 2f)), mapOf("n" to LayoutMembership.Free))
    private val state = GraphPositionState(layout.positions, layout.memberships, assignmentReady = true)
    private val titles = observeTitleSource(TitleOwner(), Any(), PreviewRevision(syntheticRows(), syntheticGeometry), scope)
    private val dir: Path = createTempDirectory("breed-reload-feedback")

    @OptIn(ExperimentalPathApi::class)
    @AfterTest fun cleanup() = dir.deleteRecursively()

    /** Local stand-in for the host's state holders; every decision below is the host's own function. */
    private inner class Host(var positions: GraphPositionState = state, val connectionEnabled: Boolean = false,
        var storage: String = "Layout gespeichert", var rename: String? = null) {
        var reload = GraphReloadState()
        fun shown(boundary: NodeDropProblem? = null) = hostGraphFeedback(positions, boundary, storage, rename)
        fun publish(receipt: GraphReloadState, installed: Boolean) =
            publishReloadFeedback(receipt, positions, installed, connectionEnabled) { s, r -> storage = s; rename = r }
        fun reload(completion: GraphReloadCompletion) {
            val request = graphReloadFlow().evolve(reload, GraphReloadAction.Request(7, GraphReloadAdmission.Ready))
            assertEquals(listOf(GraphReloadCommand.Read(7)), request.commands)
            completeTitleReload(request.state, 7, completion, titles, scope) { receipt, _, emitted ->
                val installed = emitted?.let { installGraphPositionLayout(positions, GraphPositionAction.Install(
                    it.positions, it.memberships, it.groupBounds, it.groupTitles)) }
                if (installed != null) positions = installed
                publish(receipt, installed != null)
                reload = receipt
            }
        }
    }

    // Regressions: failed on the unchanged publication rule.

    @Test fun failedReadIsShownInsteadOfEarlierStatusAndKeepsLastGoodState() {
        val store = JsonGraphLayoutStore(dir.resolve("layout.json"), scope)
        Files.writeString(store.path, "{bad")
        assertIs<LayoutRead.Failed>(readOrdinaryHostReload(null, store))
        for (earlier in listOf(null, "Gruppentitel gespeichert", "Gruppentitel nicht gespeichert")) {
            val host = Host(rename = earlier)
            host.reload(GraphReloadCompletion.Failure)
            assertSame(state, host.positions)
            assertEquals("Reload fehlgeschlagen", host.shown(), "earlier status: $earlier")
        }
    }
    @Test fun cancelledReloadIsShownInsteadOfEarlierStatus() {
        val host = Host(rename = "Gruppentitel gespeichert")
        host.reload(GraphReloadCompletion.Cancelled)
        assertSame(state, host.positions)
        assertEquals("Reload abgebrochen", host.shown())
    }
    @Test fun refusedInstallIsShown() {
        val host = Host()
        host.publish(GraphReloadState(problem = "Reload-Abgleich fehlgeschlagen"), installed = false)
        assertEquals("Reload-Abgleich fehlgeschlagen", host.shown())
    }
    @Test fun newerReloadFailureSupersedesHistoricalProblems() {
        for (old in listOf(state.copy(assignmentProblem = AssignmentProblem.NO_ROOM),
            state.copy(dropProblem = NodeDropProblem.OUTSIDE_GROUP))) {
            val host = Host(old)
            host.reload(GraphReloadCompletion.Failure)
            assertEquals("Reload fehlgeschlagen", host.shown())
        }
    }
    @Test fun laterOperationTakesFeedbackOwnershipFromReloadFailure() {
        val host = Host()
        host.reload(GraphReloadCompletion.Failure)
        assertEquals("Reload fehlgeschlagen", host.shown())
        val drop = GraphPositionAction.Drop("n")
        val after = graphPositionFlow().evolve(host.positions, drop).state
        host.rename = renameFeedbackAfterAction(host.rename, host.positions, after, drop)
        host.positions = after
        host.storage = "Layout nicht gespeichert: disk"
        assertEquals("Reload fehlgeschlagen", host.reload.problem, "Reload state keeps its own lifetime")
        assertEquals("Layout nicht gespeichert: disk", host.shown())
        host.positions = after.copy(assignmentProblem = AssignmentProblem.NO_ROOM)
        assertEquals(graphFeedbackText(host.positions, null, "unused"), host.shown())
    }
    @Test fun successfulReloadRetiresShownFailure() {
        val host = Host()
        host.reload(GraphReloadCompletion.Failure)
        assertEquals("Reload fehlgeschlagen", host.shown())
        host.reload(GraphReloadCompletion.Success(layout))
        assertNull(host.reload.problem)
        assertEquals("Layout abgeglichen", host.shown())
    }

    // Characterizations: hold before and after the correction.

    @Test fun savingAndUncertainRenameKeepTheirPrompt() {
        val intent = GroupTitleIntent(GroupTitleRequestId("r"),
            GroupTitleChange(GroupTitleTarget(scope, "custom", "Old"), "New"), state.assignmentContext())
        for (uncertain in listOf(false, true)) {
            val host = Host(state.copy(pendingGroupTitle = PendingGroupTitle(intent, uncertain)), storage = "s", rename = "r")
            val prompt = host.shown()
            for (completion in listOf(GraphReloadCompletion.Failure, GraphReloadCompletion.Cancelled)) {
                host.reload(completion)
                assertEquals(prompt, host.shown())
                assertEquals("s" to "r", host.storage to host.rename)
            }
        }
    }
    @Test fun liveBoundaryProblemKeepsPriority() {
        val host = Host()
        host.reload(GraphReloadCompletion.Failure)
        assertEquals(graphFeedbackText(state, NodeDropProblem.OUTSIDE_GROUP, "unused"), host.shown(NodeDropProblem.OUTSIDE_GROUP))
    }
    @Test fun connectionPresentationKeepsItsOwnProblemRowAndFooter() {
        for (mode in ConnectionShowcaseMode.entries) for (completion in listOf(GraphReloadCompletion.Failure, GraphReloadCompletion.Cancelled)) {
            val host = Host(connectionEnabled = connectionInputEnabled(mode), rename = "Gruppentitel gespeichert")
            host.reload(completion)
            assertNotNull(host.reload.problem)
            assertEquals("Layout gespeichert" to "Gruppentitel gespeichert", host.storage to host.rename)
            host.reload(GraphReloadCompletion.Success(layout))
            assertEquals("Layout abgeglichen", host.shown())
        }
    }
    @Test fun receiptWithoutProblemOrInstallPublishesNothing() {
        val host = Host(rename = "Gruppentitel gespeichert")
        host.publish(GraphReloadState(), installed = false)
        assertEquals("Layout gespeichert" to "Gruppentitel gespeichert", host.storage to host.rename)
    }
}
