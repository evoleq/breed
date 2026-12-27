package org.evoleq.breed.lab.ui

import kotlin.test.*
import java.nio.file.Files

class GraphAssignmentTest {
    @Test fun slotSearchIsRowMajorAndBoundedIncludingTallNarrowFrames() {
        assertEquals(listOf(LayoutPoint(24f,52f),LayoutPoint(248f,52f),
            LayoutPoint(24f,162f),LayoutPoint(248f,162f),
            LayoutPoint(24f,272f),LayoutPoint(248f,272f)),
            assignmentSlots(GraphBounds(0f,0f,600f,400f)).toList())
        assertEquals(emptyList(),assignmentSlots(GraphBounds(0f,0f,203f,Float.MAX_VALUE)).toList())
        assertEquals(256,assignmentSlots(GraphBounds(0f,0f,Float.MAX_VALUE,Float.MAX_VALUE)).count())
        assertEquals(listOf(LayoutPoint(24f,52f)),assignmentSlots(GraphBounds(0f,0f,204f,118f)).toList())
    }

    private val flow=graphPositionFlow()
    private fun fixture(): GraphPositionState {
        val layout=assignmentFixture()
        return flow.evolve(GraphPositionState(emptyMap()),GraphPositionAction.Install(
            layout.positions,layout.memberships,layout.groupBounds,layout.groupTitles)).state
    }
    private fun assign(state: GraphPositionState, node: String="owner", target: String="SERVICES", request: String="request-1") =
        GraphPositionAction.Assign(node,target,request,state.assignmentContext())
    private fun rejected(state: GraphPositionState, action: GraphPositionAction.Assign, problem: AssignmentProblem) {
        val result=flow.evolve(state,action)
        assertEquals(problem,result.state.assignmentProblem)
        assertEquals(state.positions,result.state.positions)
        assertEquals(state.memberships,result.state.memberships)
        assertEquals(state.groupBounds,result.state.groupBounds)
        assertTrue(result.commands.isEmpty())
    }

    @Test fun freeAssignmentPublishesPointAndMembershipOnlyOnMatchingReceipt() {
        val initial=fixture()
        val submitted=flow.evolve(initial,assign(initial))
        assertEquals(initial.positions,submitted.state.positions)
        assertEquals(initial.memberships,submitted.state.memberships)
        val pending=assertNotNull(submitted.state.pendingAssignment)
        assertEquals(LayoutPoint(644f,52f),pending.point)
        assertEquals(listOf(GraphPositionCommand.PersistAssignment(pending)),submitted.commands)
        assertEquals(submitted.state,flow.evolve(submitted.state,GraphPositionAction.AssignmentWritten("stale")).state)
        val accepted=flow.evolve(submitted.state,GraphPositionAction.AssignmentWritten(pending.requestId))
        assertNull(accepted.state.pendingAssignment)
        assertTrue(accepted.commands.isEmpty())
        val layout=GraphLayout(assignmentFixture().viewId,accepted.state.positions,accepted.state.memberships,
            accepted.state.groupBounds,accepted.state.groupTitles)
        AssignmentRoute.entries.forEach { verifyAssignment(layout,AssignmentScenario(it)) }
        assertEquals(accepted.state,flow.evolve(accepted.state,GraphPositionAction.AssignmentWritten(pending.requestId)).state)
    }

    @Test fun groupedTransferRequiresMatchingConfirmationAndRevalidatesWithoutEffects() {
        val free=fixture()
        val initial=free.copy(positions=free.positions+("owner" to LayoutPoint(248f,272f)),
            memberships=free.memberships+("owner" to LayoutMembership.Group("ROLES")))
        val proposed=flow.evolve(initial,assign(initial))
        assertTrue(proposed.commands.isEmpty())
        assertEquals(initial.positions,proposed.state.positions)
        assertEquals(initial.memberships,proposed.state.memberships)
        assertNotNull(proposed.state.assignmentConfirmation)
        assertEquals(proposed.state,flow.evolve(proposed.state,GraphPositionAction.ConfirmAssignment("wrong")).state)
        val cancelled=flow.evolve(proposed.state,GraphPositionAction.CancelAssignment("request-1"))
        assertTrue(cancelled.commands.isEmpty())
        assertNull(cancelled.state.assignmentConfirmation)
        assertEquals(initial.positions,cancelled.state.positions)
        assertEquals(initial.memberships,cancelled.state.memberships)
        assertEquals(cancelled.state,flow.evolve(cancelled.state,GraphPositionAction.ConfirmAssignment("request-1")).state)
        rejected(cancelled.state,assign(initial),AssignmentProblem.DUPLICATE_REQUEST)
        val submitted=flow.evolve(proposed.state,GraphPositionAction.ConfirmAssignment("request-1"))
        assertEquals(1,submitted.commands.size)
        assertEquals(LayoutPoint(644f,52f),submitted.state.pendingAssignment?.point)
        assertTrue(flow.evolve(submitted.state,GraphPositionAction.ConfirmAssignment("request-1")).commands.isEmpty())
        val accepted=flow.evolve(submitted.state,GraphPositionAction.AssignmentWritten("request-1")).state
        val layout=GraphLayout(assignmentFixture().viewId,accepted.positions,accepted.memberships,accepted.groupBounds,accepted.groupTitles)
        AssignmentRoute.entries.forEach { verifyAssignment(layout,AssignmentScenario(it,case=AssignmentCase.MOVE)) }
        assertEquals(accepted,flow.evolve(accepted,GraphPositionAction.ConfirmAssignment("request-1")).state)
        assertEquals(accepted,flow.evolve(accepted,GraphPositionAction.AssignmentWritten("request-1")).state)
        val changed=proposed.state.copy(positions=initial.positions+("github" to LayoutPoint(650f,162f)))
        val stale=flow.evolve(changed,GraphPositionAction.ConfirmAssignment("request-1"))
        assertEquals(AssignmentProblem.STALE,stale.state.assignmentProblem)
        assertTrue(stale.commands.isEmpty())
        assertEquals(changed.positions,stale.state.positions)
        val full=initial.copy(groupBounds=initial.groupBounds+("SERVICES" to GraphBounds(620f,0f,204f,118f)),
            positions=initial.positions+("github" to LayoutPoint(644f,52f)))
        rejected(full,assign(full),AssignmentProblem.NO_ROOM)
        rejected(initial,assign(initial,target="ROLES"),AssignmentProblem.SAME_GROUP)
    }

    @Test fun existingMembershipWriterPreservesPinnedFrameAndReloadsBothChanges() {
        val directory=Files.createTempDirectory("breed-assignment-test-")
        val path=directory.resolve("layout.json")
        val initial=assignmentFixture()
        try {
            Files.writeString(path,encodeGraphLayout(initial))
            val state=fixture()
            val submitted=flow.evolve(state,assign(state))
            val pending=assertNotNull(submitted.state.pendingAssignment)
            val store=JsonGraphLayoutStore(path,initial.viewId)
            assertEquals(LayoutWrite.Saved,store.saveMembership(pending.node,pending.point,
                LayoutMembership.Group(pending.target),pending.context.positions,pending.context.bounds))
            val reopened=assertIs<LayoutRead.Loaded>(JsonGraphLayoutStore(path,initial.viewId).read()).layout
            verifyAssignment(reopened,AssignmentScenario(AssignmentRoute.A))
            assertEquals(encodeGraphLayout(reopened),Files.readString(path))
            val declared=initial.groupBounds.keys.map { id -> LayoutGroupSpec(id,id,
                initial.memberships.filterValues { it==LayoutMembership.Group(id) }.keys.toList()+
                    if(id=="ROLES") listOf("owner") else emptyList()) }
            val restored=restoreMembershipLayout(declared,emptyList(),initial.positions,reopened)
            assertEquals(reopened.positions,restored.positions)
            assertEquals(reopened.memberships,restored.memberships)
            assertEquals(reopened.groupBounds,restored.groupBounds)
        } finally {
            Files.deleteIfExists(path)
            Files.deleteIfExists(path.resolveSibling("layout.json.lock"))
            Files.deleteIfExists(directory)
        }
    }

    @Test fun placementUsesGeometryAndStableOrderWithoutFixtureIdentities() {
        val state=GraphPositionState(mapOf("free" to LayoutPoint(-300f,0f),"obstacle" to LayoutPoint(24f,52f)),
            mapOf("free" to LayoutMembership.Free,"obstacle" to LayoutMembership.Free),
            groupBounds=mapOf("target" to GraphBounds(0f,0f,600f,400f)),assignmentReady=true)
        val result=flow.evolve(state,assign(state,"free","target"))
        assertEquals(LayoutPoint(248f,52f),result.state.pendingAssignment?.point)
        val valid=state.copy(positions=state.positions+("free" to LayoutPoint(248f,162f)))
        assertEquals(LayoutPoint(248f,162f),flow.evolve(valid,assign(valid,"free","target")).state.pendingAssignment?.point)
        val exact=state.copy(positions=mapOf("free" to LayoutPoint(-300f,0f)),
            memberships=mapOf("free" to LayoutMembership.Free),groupBounds=mapOf("target" to GraphBounds(0f,0f,204f,118f)))
        assertEquals(LayoutPoint(24f,52f),flow.evolve(exact,assign(exact,"free","target")).state.pendingAssignment?.point)
        rejected(exact.copy(groupBounds=mapOf("target" to GraphBounds(0f,0f,203f,118f))),
            assign(exact.copy(groupBounds=mapOf("target" to GraphBounds(0f,0f,203f,118f))),"free","target"),AssignmentProblem.NO_ROOM)
        val crowded=exact.copy(positions=exact.positions+("obstacle" to LayoutPoint(24f,52f)))
        rejected(crowded,assign(crowded,"free","target"),AssignmentProblem.NO_ROOM)
    }

    @Test fun invalidAndStaleRequestsCannotWrite() {
        val state=fixture()
        rejected(state.copy(assignmentReady=false),assign(state),AssignmentProblem.NOT_READY)
        rejected(state,assign(state,"unknown"),AssignmentProblem.UNKNOWN_NODE)
        rejected(state,assign(state,target="unknown"),AssignmentProblem.UNKNOWN_GROUP)
        rejected(state,assign(state,"github"),AssignmentProblem.SAME_GROUP)
        rejected(state,assign(state,request=""),AssignmentProblem.INVALID_REQUEST)
        val moved=flow.evolve(state,GraphPositionAction.Move("github",LayoutPoint(1f,0f))).state
        rejected(moved,assign(state),AssignmentProblem.STALE)
        val invalid=state.copy(groupBounds=state.groupBounds+("SERVICES" to GraphBounds(Float.NaN,0f,600f,400f)))
        rejected(invalid,assign(invalid),AssignmentProblem.INVALID_GEOMETRY)
        val busy=state.copy(pendingDetaches=mapOf("github" to PendingDetach("detach",LayoutMembership.Group("SERVICES"))))
        rejected(busy,assign(busy),AssignmentProblem.BUSY)
    }

    @Test fun pendingExcludesConflictingEditsAndFailureAllowsRetryWithoutChangingLayout() {
        val state=fixture()
        val pending=flow.evolve(state,assign(state)).state
        val conflicts=listOf<GraphPositionAction>(
            GraphPositionAction.Move("owner",LayoutPoint(1f,0f)),
            GraphPositionAction.Cancel("owner",LayoutPoint(0f,0f)),
            GraphPositionAction.Translate(state.positions,LayoutPoint(1f,0f)),
            GraphPositionAction.Drop("owner"),GraphPositionAction.DropSet(setOf("owner")),
            GraphPositionAction.Detach("github","detach"),
            GraphPositionAction.CreateGroup("new","New",setOf("owner"),"create"),
            GraphPositionAction.Install(emptyMap()))
        conflicts.forEach { action ->
            val result=flow.evolve(pending,action)
            assertEquals(pending,result.state)
            assertTrue(result.commands.isEmpty())
        }
        rejected(pending,assign(state),AssignmentProblem.BUSY)
        assertEquals(pending,flow.evolve(pending,GraphPositionAction.AssignmentFailed("stale")).state)
        val failed=flow.evolve(pending,GraphPositionAction.AssignmentFailed("request-1")).state
        assertNull(failed.pendingAssignment)
        assertEquals(state.positions,failed.positions)
        assertEquals(state.memberships,failed.memberships)
        assertEquals(AssignmentProblem.STORAGE_FAILURE,failed.assignmentProblem)
        rejected(failed,assign(failed),AssignmentProblem.DUPLICATE_REQUEST)
        val retry=flow.evolve(failed,assign(failed,request="retry"))
        assertEquals(1,retry.commands.size)
        assertEquals(retry.state,flow.evolve(retry.state,GraphPositionAction.AssignmentWritten("request-1")).state)
    }
}
