package org.evoleq.breed.lab.ui

import kotlin.test.*

class GraphReloadTest {
    private val flow = graphReloadFlow()
    private val layout = GraphLayout("scope", mapOf("n" to LayoutPoint(1f, 2f)), mapOf("n" to LayoutMembership.Free))
    @Test fun delayedReadExcludesConnectionDetachAndResetUntilReceipt() {
        val admitted = flow.evolve(GraphReloadState(), GraphReloadAction.Request(1, GraphReloadAdmission.Ready))
        assertEquals(listOf(GraphReloadCommand.Read(1)), admitted.commands)
        assertFalse(graphEditingAllowed(admitted.state))
        assertEquals(admitted.state, flow.evolve(admitted.state, GraphReloadAction.Request(2, GraphReloadAdmission.Ready)).state)
        val receipt = flow.evolve(admitted.state, GraphReloadAction.Finished(1, GraphReloadCompletion.Success(layout)))
        assertEquals(listOf(GraphReloadCommand.Install(1, layout)), receipt.commands)
        assertTrue(graphEditingAllowed(receipt.state))
    }
    @Test fun explicitAdmissionReasonsDenyReadWithoutChangingExistingError() {
        for (reason in GraphReloadAdmission.entries.filter { it != GraphReloadAdmission.Ready }) {
            val state = GraphReloadState(problem="previous failure")
            val denied = flow.evolve(state, GraphReloadAction.Request(1, reason))
            assertEquals(state, denied.state, reason.name)
            assertTrue(denied.commands.isEmpty(), reason.name)
        }
    }
    @Test fun staleReceiptCannotInstallOrFreeNewOwner() {
        val old = flow.evolve(GraphReloadState(), GraphReloadAction.Request(1, GraphReloadAdmission.Ready)).state
        val cancelled = flow.evolve(old, GraphReloadAction.Finished(1, GraphReloadCompletion.Cancelled)).state
        val newer = flow.evolve(cancelled, GraphReloadAction.Request(2, GraphReloadAdmission.Ready)).state
        val stale = flow.evolve(newer, GraphReloadAction.Finished(1, GraphReloadCompletion.Success(layout)))
        assertEquals(newer, stale.state)
        assertTrue(stale.commands.isEmpty())
    }
    @Test fun failureAndCancellationKeepLayoutAndPermitRetry() {
        for (completion in listOf(GraphReloadCompletion.Failure, GraphReloadCompletion.Cancelled)) {
            val pending = flow.evolve(GraphReloadState(), GraphReloadAction.Request(1, GraphReloadAdmission.Ready)).state
            val failed = flow.evolve(pending, GraphReloadAction.Finished(1, completion))
            assertEquals(if (completion == GraphReloadCompletion.Failure) "Reload fehlgeschlagen" else "Reload abgebrochen", failed.state.problem)
            assertTrue(failed.commands.isEmpty())
            assertTrue(graphEditingAllowed(failed.state))
            val retry = flow.evolve(failed.state, GraphReloadAction.Request(2, GraphReloadAdmission.Ready))
            assertEquals(listOf(GraphReloadCommand.Read(2)), retry.commands)
            assertNull(retry.state.problem)
            assertEquals(listOf(GraphReloadCommand.Install(2, layout)),
                flow.evolve(retry.state, GraphReloadAction.Finished(2, GraphReloadCompletion.Success(layout))).commands)
        }
    }
    @Test fun cancelImmediatelyReleasesOwnershipAndLateReceiptsCannotInstallOrClearNewError() {
        val pending = flow.evolve(GraphReloadState(), GraphReloadAction.Request(1, GraphReloadAdmission.Ready)).state
        val cancelled = flow.evolve(pending, GraphReloadAction.Finished(1, GraphReloadCompletion.Cancelled)).state
        assertTrue(graphEditingAllowed(cancelled))
        val newerFailure = flow.evolve(GraphReloadState(pending=2),
            GraphReloadAction.Finished(2, GraphReloadCompletion.Failure)).state
        // The host clears drafts only in response to Install, never on a terminal receipt alone.
        for (current in listOf(cancelled, newerFailure, GraphReloadState(pending=3))) {
            for (completion in listOf(GraphReloadCompletion.Success(layout), GraphReloadCompletion.Failure, GraphReloadCompletion.Cancelled)) {
                val stale = flow.evolve(current, GraphReloadAction.Finished(1, completion))
                assertEquals(current, stale.state)
                assertTrue(stale.commands.isEmpty())
            }
        }
    }
    @Test fun validatesLoadedIdentitiesMembershipAndGeometry() {
        assertTrue(validReloadLayout(layout, "scope", setOf("n"), emptySet()))
        assertFalse(validReloadLayout(layout.copy(positions=emptyMap()), "scope", setOf("n"), emptySet()))
        assertFalse(validReloadLayout(layout.copy(memberships=mapOf("n" to LayoutMembership.Group("missing"))), "scope", setOf("n"), emptySet()))
        assertFalse(validReloadLayout(layout.copy(positions=mapOf("n" to LayoutPoint(Float.NaN, 0f))), "scope", setOf("n"), emptySet()))
    }
    @Test fun installCannotDiscardPendingDetach() {
        val state = GraphPositionState(layout.positions, mapOf("n" to LayoutMembership.Group("g")),
            pendingDetaches=mapOf("n" to PendingDetach("save", LayoutMembership.Group("g"))))
        assertEquals(state, graphPositionFlow().evolve(state, GraphPositionAction.Install(layout.positions)).state)
    }
    @Test fun releaseOnlyThresholdCrossingDeliversFinalSampleBeforeCommit() {
        val down=androidx.compose.ui.geometry.Offset.Zero
        val release=androidx.compose.ui.geometry.Offset(20f, 4f)
        assertFalse(graphCrossedSlop(false, down, androidx.compose.ui.geometry.Offset(10f,0f),10f))
        assertTrue(graphCrossedSlop(false, down, release,10f))
        assertTrue(graphCrossedSlop(true, down, down,10f))
        assertFalse(graphSampleAccepted(true))
        assertTrue(graphSampleAccepted(false))
        val scene=GraphHitScene(mapOf("a" to GraphBounds(0f,0f,5f,5f),
            "b" to GraphBounds(18f,0f,5f,8f)), emptyMap(), emptyMap(), emptyMap())
        val connections=graphConnectionFlow()
        val begun=connections.evolve(ConnectionSession(),ConnectionAction.Begin(1,
            ConnectionEndpoint.Node("scope","a"),LayoutPoint(0f,0f),scene,"scope",true)).state
        val finalSample=connections.evolve(begun,ConnectionAction.Move(1,LayoutPoint(release.x,release.y))).state
        val committed=connections.evolve(finalSample,ConnectionAction.Release(1,"draft",finalSample.gesture!!.current,
            scene,"scope",true,0f))
        assertEquals(1,committed.state.drafts.size)
        assertTrue(committed.commands.isEmpty())
    }
    @Test fun consumedPressAndMoveAndInterruptionCannotAuthorizeCompletion() {
        assertFalse(graphPressAccepted(true))
        assertTrue(graphPressAccepted(false))
        assertFalse(graphReleaseAccepted(false, true, false))
        assertFalse(graphReleaseAccepted(true, true, true))
        assertFalse(graphReleaseAccepted(true, false, false))
        assertTrue(graphReleaseAccepted(true, true, false))
    }
}
