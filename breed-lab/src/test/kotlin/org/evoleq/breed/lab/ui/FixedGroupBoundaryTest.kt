package org.evoleq.breed.lab.ui

import java.nio.file.Files
import kotlin.test.*

class FixedGroupBoundaryTest {
    private val bounds=GraphBounds(0f,0f,500f,300f)
    private val initial=GraphPositionState(
        positions=mapOf("a" to LayoutPoint(10f,70f),"b" to LayoutPoint(230f,80f),"free" to LayoutPoint(700f,400f)),
        memberships=mapOf("a" to LayoutMembership.Group("roles"),"b" to LayoutMembership.Group("roles"),"free" to LayoutMembership.Free),
        groupBounds=mapOf("roles" to bounds),
    )
    private val flow=graphPositionFlow()
    private fun snapshot(id: String="a")=captureNodeDrag(id,initial,GraphBounds(initial.positions.getValue(id).x,initial.positions.getValue(id).y,180f,66f))
    @Test fun droppingOutsideAnySideRestoresOriginWithoutAnyWrite() {
        val drag=snapshot()
        for(point in listOf(LayoutPoint(-1f,70f),LayoutPoint(10f,-1f),LayoutPoint(321f,70f),LayoutPoint(10f,235f))) {
            assertEquals(NodeDropProblem.OUTSIDE_GROUP,nodeDropProblem(drag,point))
            val provisional=initial.copy(positions=initial.positions+("a" to point))
            val result=flow.evolve(provisional,GraphPositionAction.FinishNode(drag))
            assertEquals(initial.positions,result.state.positions)
            assertEquals(initial.groupBounds,result.state.groupBounds)
            assertEquals(NodeDropProblem.OUTSIDE_GROUP,result.state.dropProblem)
            assertEquals(initial.memberships,result.state.memberships)
            assertTrue(result.commands.isEmpty())
        }
    }
    @Test fun exactBoundaryAndInsideDropKeepFixedGeometryAndDescribeOneAtomicSnapshot() {
        for(point in listOf(LayoutPoint(0f,0f),LayoutPoint(320f,234f),LayoutPoint(60f,90f))) {
            assertNull(nodeDropProblem(snapshot(),point))
            val provisional=initial.copy(positions=initial.positions+("a" to point))
            val result=flow.evolve(provisional,GraphPositionAction.FinishNode(snapshot()))
            assertEquals(initial.groupBounds,result.state.groupBounds)
            assertEquals(listOf(GraphPositionCommand.PersistNodes(provisional.positions,initial.groupBounds)),result.commands)
        }
    }
    @Test fun freeNodesCanLeaveAndMissingGroupCannotSilentlyBecomeFree() {
        val point=LayoutPoint(-900f,600f)
        assertNull(nodeDropProblem(snapshot("free"),point))
        val moved=initial.copy(positions=initial.positions+("free" to point))
        assertEquals(1,flow.evolve(moved,GraphPositionAction.FinishNode(snapshot("free"))).commands.size)
        val missing=initial.copy(groupBounds=emptyMap())
        val drag=captureNodeDrag("a",missing,GraphBounds(10f,70f,180f,66f))
        assertEquals(NodeDropProblem.GROUP_UNAVAILABLE,nodeDropProblem(drag,point))
    }
    @Test fun groupTranslationAndCancellationMoveMembersAndBoundaryTogether() {
        val origins=dragOrigins(GraphTarget.Group("roles"),initial)
        val shifted=flow.evolve(initial,GraphPositionAction.Translate(origins,LayoutPoint(30f,-20f),initial.groupBounds)).state
        assertEquals(GraphBounds(30f,-20f,500f,300f),shifted.groupBounds["roles"])
        assertEquals(LayoutPoint(40f,50f),shifted.positions["a"])
        assertEquals(initial.positions["free"],shifted.positions["free"])
        val cancelled=flow.evolve(shifted,GraphPositionAction.Translate(origins,LayoutPoint(0f,0f),initial.groupBounds))
        assertEquals(initial,cancelled.state)
        assertTrue(cancelled.commands.isEmpty())
        assertEquals(listOf(GraphPositionCommand.PersistNodes(shifted.positions,shifted.groupBounds)),flow.evolve(shifted,GraphPositionAction.DropSet(origins.keys)).commands)
    }
    @Test fun geometrySurvivesFreshStoreAndLegacyDocumentsMigrateOnlyOnWrite() {
        val path=Files.createTempDirectory("fixed-boundary").resolve("layout.json")
        val legacy="""{"schemaVersion":2,"viewId":"v","coordinateSpace":"dp","positions":{"a":{"x":10,"y":70},"b":{"x":230,"y":80}},"memberships":{}}"""
        Files.writeString(path,legacy)
        val store=JsonGraphLayoutStore(path,"v")
        assertTrue((store.read() as LayoutRead.Loaded).layout.groupBounds.isEmpty())
        assertEquals(legacy,Files.readString(path))
        assertEquals(LayoutWrite.Saved,store.saveNodes(initial.positions,initial.groupBounds))
        val saved=(JsonGraphLayoutStore(path,"v").read() as LayoutRead.Loaded).layout
        assertEquals(initial.groupBounds,saved.groupBounds)
        assertTrue(Files.readString(path).contains("\"schemaVersion\": 3"))
        val before=Files.readString(path)
        assertIs<LayoutWrite.Failed>(store.saveNodes(initial.positions,mapOf("roles" to bounds.copy(width=Float.NaN))))
        assertEquals(before,Files.readString(path))
        val groups=listOf(LayoutGroupSpec("roles","Roles",listOf("a","b")),LayoutGroupSpec("loose","Loose",listOf("free")))
        val restored=restoreMembershipLayout(groups,emptyList(),initial.positions,saved.copy(memberships=initial.memberships))
        assertEquals(bounds,restored.groupBounds["roles"])
        assertEquals(initial.positions,restored.positions)
    }
    @Test fun detachCarriesTheBoundarySnapshotAndNeverShrinksTheGroup() {
        val requested=flow.evolve(initial,GraphPositionAction.Detach("a","r"))
        val command=requested.commands.single() as GraphPositionCommand.PersistDetach
        assertEquals(initial.groupBounds,command.groupBounds)
        assertEquals(initial.positions,command.positions)
        val done=flow.evolve(requested.state,GraphPositionAction.DetachWritten("a","r")).state
        assertEquals(initial.groupBounds,done.groupBounds)
        assertEquals(LayoutMembership.Free,done.memberships["a"])
    }
    @Test fun rollbackPreservesOtherChangesInsteadOfRestoringTheWholeLayout() {
        val changed=initial.copy(positions=initial.positions+("a" to LayoutPoint(-20f,70f))+("b" to LayoutPoint(240f,90f)))
        val result=flow.evolve(changed,GraphPositionAction.FinishNode(snapshot()))
        assertEquals(initial.positions["a"],result.state.positions["a"])
        assertEquals(LayoutPoint(240f,90f),result.state.positions["b"])
        assertTrue(result.commands.isEmpty())
    }
    @Test fun malformedStoredGeometryCannotBeSilentlyReplaced() {
        val path=Files.createTempDirectory("invalid-boundary").resolve("layout.json")
        val store=JsonGraphLayoutStore(path,"v")
        assertEquals(LayoutWrite.Saved,store.saveNodes(initial.positions,initial.groupBounds))
        val bad=Files.readString(path).replace("\"width\": 500.0","\"width\": -1.0")
        assertTrue(bad.contains("\"width\": -1.0"))
        Files.writeString(path,bad)
        assertIs<LayoutRead.Failed>(store.read())
        assertIs<LayoutWrite.Failed>(store.saveNode("a",LayoutPoint(20f,70f)))
        assertEquals(bad,Files.readString(path))
    }

}
