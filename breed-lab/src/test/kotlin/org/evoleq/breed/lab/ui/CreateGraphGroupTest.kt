package org.evoleq.breed.lab.ui

import java.nio.file.Files
import kotlin.test.*

class CreateGraphGroupTest {
    private val initial=GraphPositionState(
        positions=mapOf("a" to LayoutPoint(24f,52f),"b" to LayoutPoint(250f,52f),"c" to LayoutPoint(600f,52f)),
        memberships=mapOf("a" to LayoutMembership.Group("roles"),"b" to LayoutMembership.Free,"c" to LayoutMembership.Group("roles")),
        groupBounds=mapOf("roles" to GraphBounds(0f,0f,804f,142f)),
    )
    private val flow=graphPositionFlow()
    private fun request()=GraphPositionAction.CreateGroup("new"," Architektur ",setOf("a","b"),"r")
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
