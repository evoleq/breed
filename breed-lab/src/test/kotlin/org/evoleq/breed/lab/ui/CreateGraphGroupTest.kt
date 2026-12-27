package org.evoleq.breed.lab.ui

import java.nio.file.Files
import kotlin.test.*

class CreateGraphGroupTest {
    // Existing exact-coordinate characterizations now use a noncolliding retained frame.
    private val initial=GraphPositionState(
        positions=mapOf("a" to LayoutPoint(24f,52f),"b" to LayoutPoint(250f,52f),"c" to LayoutPoint(600f,52f)),
        memberships=mapOf("a" to LayoutMembership.Group("roles"),"b" to LayoutMembership.Free,"c" to LayoutMembership.Group("roles")),
        groupBounds=mapOf("roles" to GraphBounds(0f,-200f,804f,142f)),
    )
    private val flow=graphPositionFlow()
    private fun request()=GraphPositionAction.CreateGroup("new"," Architektur ",setOf("a","b"),"r")
    @Test fun realCreateFixtureBalancesBetweenRolesAndResourcesOnlyAfterMatchingSuccess() {
        val fixture=assignmentFixture(AssignmentCase.CREATE)
        val state=GraphPositionState(fixture.positions,fixture.memberships,groupBounds=fixture.groupBounds)
        val request=GraphPositionAction.CreateGroup("new","Gruppe 1",setOf("owner"),"real")
        val result=flow.evolve(state,request)
        val creation=(result.commands.single() as GraphPositionCommand.PersistGroupCreation).creation
        assertEquals(GraphBounds(0f,409f,228f,142f),creation.groupBounds["new"])
        assertEquals(LayoutPoint(24f,461f),creation.positions["owner"])
        assertEquals(state.positions,result.state.positions)
        assertEquals(state.groupBounds,result.state.groupBounds)
        assertEquals(result.state,flow.evolve(result.state,GraphPositionAction.GroupCreationWritten("stale")).state)
        assertEquals(result.state,flow.evolve(result.state,GraphPositionAction.GroupCreationFailed("stale")).state)
        val failed=flow.evolve(result.state,GraphPositionAction.GroupCreationFailed("real")).state
        assertEquals(state.positions,failed.positions)
        assertEquals(state.memberships,failed.memberships)
        assertEquals(state.groupBounds,failed.groupBounds)
        val done=flow.evolve(result.state,GraphPositionAction.GroupCreationWritten("real")).state
        assertEquals(creation.positions,done.positions)
        assertEquals(state.positions-"owner",done.positions-"owner")
        assertEquals(state.groupBounds,done.groupBounds-"new")
        assertEquals(state.memberships-"owner",done.memberships-"owner")
        assertEquals(done,flow.evolve(done,GraphPositionAction.GroupCreationWritten("real")).state)
    }

    @Test fun selectionCreationTranslatesRigidlyAndKeepsSourceFrameAndUnselectedNodesFixed() {
        val state=GraphPositionState(mapOf("a" to LayoutPoint(24f,450f),"b" to LayoutPoint(250f,450f),
            "fixed" to LayoutPoint(800f,450f)),groupBounds=mapOf(
            "source" to GraphBounds(0f,0f,600f,400f),"below" to GraphBounds(0f,560f,620f,220f)))
        val result=flow.evolve(state,request())
        val creation=(result.commands.single() as GraphPositionCommand.PersistGroupCreation).creation
        assertEquals(LayoutPoint(24f,461f),creation.positions["a"])
        assertEquals(LayoutPoint(250f,461f),creation.positions["b"])
        assertEquals(state.positions["fixed"],creation.positions["fixed"])
        assertEquals(state.groupBounds,creation.groupBounds-"new")
    }

    @Test fun blockedLocalCreationHasTypedFailureAndNoPersistenceOrLayoutMutation() {
        val state=initial.copy(groupBounds=mapOf("source" to GraphBounds(-1000f,-1000f,2000f,2000f)))
        val result=flow.evolve(state,request())
        assertTrue(result.commands.isEmpty())
        assertEquals(GroupCreationProblem.NO_LOCAL_SPACE,result.state.groupCreationProblem)
        assertEquals(state.copy(groupCreationProblem=GroupCreationProblem.NO_LOCAL_SPACE),result.state)
    }

    @Test fun unselectedNodeIsAnObstacleAndAxisTiesPreferVertical() {
        val state=GraphPositionState(mapOf("a" to LayoutPoint(24f,52f),"fixed" to LayoutPoint(0f,0f)))
        val result=flow.evolve(state,request().copy(nodeIds=setOf("a")))
        val creation=(result.commands.single() as GraphPositionCommand.PersistGroupCreation).creation
        assertEquals(LayoutPoint(24f,118f),creation.positions["a"])
        assertEquals(state.positions["fixed"],creation.positions["fixed"])
        val tied=state.copy(positions=mapOf("a" to LayoutPoint(24f,52f)),
            groupBounds=mapOf("obstacle" to GraphBounds(0f,0f,66f,66f)))
        val pending=flow.evolve(tied,request().copy(nodeIds=setOf("a"))).state.pendingGroupCreation!!
        assertEquals(LayoutPoint(24f,118f),pending.positions["a"])
    }

    @Test fun placementKeepsClearAndTouchingFramesExactAndChoosesNearestAxis() {
        val frame=GraphBounds(0f,0f,228f,142f)
        assertEquals(LayoutPoint(0f,0f),localGroupCreationTranslation(frame,emptyList()))
        assertEquals(LayoutPoint(0f,0f),localGroupCreationTranslation(frame,
            listOf(GraphBounds(0f,142f,228f,142f))))
        assertEquals(LayoutPoint(10f,0f),localGroupCreationTranslation(frame,
            listOf(GraphBounds(0f,0f,10f,140f))))
        val obstacles=listOf(GraphBounds(0f,-10f,228f,11f),GraphBounds(0f,1000f,228f,100f))
        assertEquals(LayoutPoint(0f,1f),localGroupCreationTranslation(frame,obstacles))
        assertEquals(localGroupCreationTranslation(frame,obstacles),localGroupCreationTranslation(frame,obstacles.reversed()))
        assertNull(localGroupCreationTranslation(frame,listOf(GraphBounds(-224f,-224f,676f,590f))))
    }

    @Test fun singletonCreationPreservesGeometryAndOldFrameUntilMatchingReceipt() {
        for (node in listOf("a","b")) {
            val result=flow.evolve(initial,request().copy(nodeIds=setOf(node)))
            assertEquals(initial.memberships,result.state.memberships)
            assertEquals(initial.positions,result.state.positions)
            assertEquals(setOf(node),(result.commands.single() as GraphPositionCommand.PersistGroupCreation).creation.nodeIds)
            val done=flow.evolve(result.state,GraphPositionAction.GroupCreationWritten("r")).state
            assertEquals(initial.positions,done.positions)
            assertEquals(initial.groupBounds.getValue("roles"),done.groupBounds["roles"])
            assertEquals(initial.memberships-node,done.memberships-node)
            assertEquals(LayoutMembership.Group("new"),done.memberships[node])
        }
    }

    @Test fun creationCommitsOnlyAfterAtomicWriteWithoutMovingNodesOrTakingUnselectedMembers() {
        val pending=flow.evolve(initial,request())
        assertEquals(initial.memberships,pending.state.memberships)
        assertTrue(pending.state.groupTitles.isEmpty())
        val command=pending.commands.single() as GraphPositionCommand.PersistGroupCreation
        assertEquals("Architektur",command.creation.title)
        assertEquals(initial.positions,command.creation.positions)
        assertEquals(GraphBounds(0f,0f,454f,142f),command.creation.groupBounds["new"])
        val done=flow.evolve(pending.state,GraphPositionAction.GroupCreationWritten("r"))
        assertEquals(initial.positions,done.state.positions)
        assertEquals(LayoutMembership.Group("new"),done.state.memberships["a"])
        assertEquals(LayoutMembership.Group("new"),done.state.memberships["b"])
        assertEquals(initial.memberships["c"],done.state.memberships["c"])
        assertEquals(mapOf("new" to "Architektur"),done.state.groupTitles)
        assertEquals(initial.groupBounds["roles"],done.state.groupBounds["roles"])
        assertTrue(done.state.groupBounds.getValue("new").contains(LayoutPoint(430f,118f)))
        assertNull(done.state.pendingGroupCreation)
        assertTrue(done.commands.isEmpty())
    }
    @Test fun failureAllowsRetryAndStaleOrDuplicateReceiptsCannotCommit() {
        val pending=flow.evolve(initial,request()).state
        assertEquals(pending,flow.evolve(pending,request()).state)
        assertEquals(pending,flow.evolve(pending,GraphPositionAction.GroupCreationWritten("old")).state)
        val failed=flow.evolve(pending,GraphPositionAction.GroupCreationFailed("r")).state
        assertEquals(initial.memberships,failed.memberships)
        assertEquals(initial.groupBounds,failed.groupBounds)
        assertTrue(failed.groupTitles.isEmpty())
        assertEquals(GroupCreationProblem.STORAGE_FAILURE,failed.groupCreationProblem)
        assertEquals(1,flow.evolve(failed,request()).commands.size)
    }
    @Test fun invalidSelectionNameIdentityAndPendingDetachHaveNoWrite() {
        for(action in listOf(request().copy(nodeIds=emptySet()),request().copy(nodeIds=setOf("missing")),
            request().copy(title="  "),request().copy(id="roles"),request().copy(requestId=""))) {
            val result=flow.evolve(initial,action)
            assertTrue(result.commands.isEmpty())
            assertEquals(initial.memberships,result.state.memberships)
            assertTrue(result.state.groupTitles.isEmpty())
        }
        val busy=initial.copy(pendingDetaches=mapOf("a" to PendingDetach("d",LayoutMembership.Group("roles"))))
        assertTrue(flow.evolve(busy,request()).commands.isEmpty())
    }
    @Test fun metadataMembershipAndGeometrySurviveReloadAndLaterMovement() {
        val pending=flow.evolve(initial,request()).state.pendingGroupCreation!!
        val path=Files.createTempDirectory("created-group").resolve("layout.json")
        val store=JsonGraphLayoutStore(path,"v")
        assertEquals(LayoutWrite.Saved,store.saveCreatedGroup(pending))
        val saved=(JsonGraphLayoutStore(path,"v").read() as LayoutRead.Loaded).layout
        assertEquals("Architektur",saved.groupTitles["new"])
        val declared=listOf(LayoutGroupSpec("roles","Roles",listOf("a","b","c")))
        val restored=restoreMembershipLayout(declared,emptyList(),initial.positions,saved)
        val groups=activeLayoutGroups(declared,restored.memberships,restored.groupTitles)
        assertEquals(listOf("a","b"),groups.first { it.id=="new" }.nodeIds)
        assertEquals(listOf("c"),groups.first { it.id=="roles" }.nodeIds)
        assertEquals(initial.positions,restored.positions)
        val moved=flow.evolve(restored,GraphPositionAction.Translate(dragOrigins(GraphTarget.Group("new"),restored),LayoutPoint(20f,30f),
            mapOf("new" to restored.groupBounds.getValue("new")))).state
        assertEquals(LayoutWrite.Saved,store.saveNodes(moved.positions,moved.groupBounds))
        assertEquals(saved.groupTitles,(store.read() as LayoutRead.Loaded).layout.groupTitles)
    }
    @Test fun corruptFileCannotPartiallyCreateAGroupAndLegacyV3ReadsWithoutRewrite() {
        val path=Files.createTempDirectory("group-failure").resolve("layout.json")
        val legacy="""{"schemaVersion":3,"viewId":"v","coordinateSpace":"dp","positions":{},"memberships":{},"groupBounds":{}}"""
        Files.writeString(path,legacy)
        val store=JsonGraphLayoutStore(path,"v")
        assertTrue((store.read() as LayoutRead.Loaded).layout.groupTitles.isEmpty())
        assertEquals(legacy,Files.readString(path))
        Files.writeString(path,"broken")
        val creation=flow.evolve(initial,request()).state.pendingGroupCreation!!
        assertIs<LayoutWrite.Failed>(store.saveCreatedGroup(creation))
        assertEquals("broken",Files.readString(path))
    }
    @Test fun duplicateStoredIdentityCannotOverwriteAnExistingGroup() {
        val creation=flow.evolve(initial,request()).state.pendingGroupCreation!!
        val path=Files.createTempDirectory("duplicate-group").resolve("layout.json")
        val store=JsonGraphLayoutStore(path,"v")
        assertEquals(LayoutWrite.Saved,store.saveCreatedGroup(creation))
        val before=Files.readString(path)
        assertIs<LayoutWrite.Failed>(store.saveCreatedGroup(creation.copy(title="Other")))
        assertEquals(before,Files.readString(path))
    }
    @Test fun emptyCustomDefinitionRetainsItsFrameWhenReloadedAndRemainsHidden() {
        val creation=flow.evolve(initial,request()).state.pendingGroupCreation!!
        val saved=GraphLayout("v",initial.positions,
            mapOf("a" to LayoutMembership.Free,"b" to LayoutMembership.Free),creation.groupBounds,mapOf("new" to "Architektur"))
        val declared=listOf(LayoutGroupSpec("roles","Roles",listOf("a","b","c")))
        val restored=restoreMembershipLayout(declared,emptyList(),initial.positions,saved)
        assertEquals(creation.groupBounds["new"],restored.groupBounds["new"])
        assertEquals(saved.groupTitles,restored.groupTitles)
        val active=activeLayoutGroups(declared,restored.memberships,restored.groupTitles)
        assertTrue(active.first { it.id=="new" }.nodeIds.isEmpty())
        assertTrue(graphGroupRegions(active,restored.positions).none { it.group.id=="new" })
    }

    @Test fun overlappingFramesHaveStablePaintAndHitOrderAcrossDefinitionOrdering() {
        val groups=listOf(LayoutGroupSpec("outer","Outer",listOf("a","c")),LayoutGroupSpec("inner","Inner",listOf("b")))
        val bounds=mapOf("outer" to GraphBounds(0f,0f,804f,142f),"inner" to GraphBounds(220f,0f,250f,142f))
        val projected=projectGroupRegions(groups,initial.positions,bounds)
        assertEquals(listOf("outer","inner"),projected.map { it.group.id })
        assertEquals(projected,projectGroupRegions(groups.reversed(),initial.positions,bounds))
        val scene=GraphHitScene(emptyMap(),projected.associate { it.group.id to bounds.getValue(it.group.id) },emptyMap())
        assertEquals(GraphTarget.Group("inner"),graphTargetAt(scene,LayoutPoint(240f,20f),6f))
    }

}
