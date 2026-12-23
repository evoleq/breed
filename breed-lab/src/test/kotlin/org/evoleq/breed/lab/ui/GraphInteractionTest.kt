package org.evoleq.breed.lab.ui

import kotlin.test.*
import java.nio.file.Files

class GraphInteractionTest {
    private val initial = GraphPositionState(
        mapOf("a" to LayoutPoint(10f,20f), "b" to LayoutPoint(230f,20f), "free" to LayoutPoint(500f,20f)),
        mapOf("a" to LayoutMembership.Group("roles"), "b" to LayoutMembership.Group("roles"), "free" to LayoutMembership.Free),
    )
    @Test fun groupTranslationPreservesMembershipAndRelativeCoordinatesUntilOneAtomicDrop() {
        val flow=graphPositionFlow()
        val origins=dragOrigins(GraphTarget.Group("roles"),initial)
        assertEquals(setOf("a","b"),origins.keys)
        val moved=flow.evolve(initial,GraphPositionAction.Translate(origins,LayoutPoint(-30f,40f)))
        assertTrue(moved.commands.isEmpty())
        assertEquals(initial.memberships,moved.state.memberships)
        assertEquals(LayoutPoint(-20f,60f),moved.state.positions["a"])
        assertEquals(LayoutPoint(200f,60f),moved.state.positions["b"])
        assertEquals(initial.positions["free"],moved.state.positions["free"])
        val drop=flow.evolve(moved.state,GraphPositionAction.DropSet(origins.keys))
        assertEquals(listOf(GraphPositionCommand.PersistNodes(moved.state.positions.filterKeys { it in origins })),drop.commands)
        assertEquals(initial,flow.evolve(moved.state,GraphPositionAction.Translate(origins,LayoutPoint(0f,0f))).state)
    }
    @Test fun invalidBatchAndUnknownTargetsCannotMoveOrWriteAnything() {
        val flow=graphPositionFlow()
        assertEquals(initial,flow.evolve(initial,GraphPositionAction.Translate(initial.positions,LayoutPoint(Float.NaN,0f))).state)
        assertEquals(initial,flow.evolve(initial,GraphPositionAction.Translate(mapOf("absent" to LayoutPoint(0f,0f)),LayoutPoint(1f,0f))).state)
        assertTrue(flow.evolve(initial,GraphPositionAction.DropSet(setOf("a","absent"))).commands.isEmpty())
        assertTrue(dragOrigins(GraphTarget.Edge("x"),initial).isEmpty())
        assertTrue(dragOrigins(GraphTarget.Background,initial).isEmpty())
        val pending=initial.copy(pendingDetaches=mapOf("a" to PendingDetach("r",LayoutMembership.Group("roles"))))
        assertTrue(dragOrigins(GraphTarget.Group("roles"),pending).isEmpty())
    }
    @Test fun hitPriorityAndEdgeToleranceAreDeterministic() {
        val scene=GraphHitScene(
            nodes=mapOf("a" to GraphBounds(10f,20f,180f,66f)),
            groups=mapOf("roles" to GraphBounds(0f,0f,500f,300f)),
            edges=mapOf("link" to listOf(LayoutPoint(0f,50f),LayoutPoint(400f,50f))),
        )
        assertEquals(GraphTarget.Node("a"),graphTargetAt(scene,LayoutPoint(20f,50f),6f))
        assertEquals(GraphTarget.Edge("link"),graphTargetAt(scene,LayoutPoint(220f,55f),6f))
        assertEquals(GraphTarget.Group("roles"),graphTargetAt(scene,LayoutPoint(220f,57f),6f))
        assertEquals(GraphTarget.Background,graphTargetAt(scene,LayoutPoint(600f,57f),6f))
    }
    @Test fun batchStoragePreservesOtherNodesAndMembershipAndRejectsWholeInvalidUpdate() {
        val path=Files.createTempDirectory("graph-batch").resolve("layout.json")
        val store=JsonGraphLayoutStore(path,"view")
        assertEquals(LayoutWrite.Saved,store.saveMembership("free",LayoutPoint(500f,20f),LayoutMembership.Free))
        assertEquals(LayoutWrite.Saved,store.saveNodes(initial.positions.filterKeys { it != "free" }))
        val saved=(store.read() as LayoutRead.Loaded).layout
        assertEquals(initial.positions,saved.positions)
        assertEquals(mapOf("free" to LayoutMembership.Free),saved.memberships)
        val before=Files.readString(path)
        assertIs<LayoutWrite.Failed>(store.saveNodes(mapOf("a" to LayoutPoint(99f,99f),"b" to LayoutPoint(Float.POSITIVE_INFINITY,0f))))
        assertEquals(before,Files.readString(path))
        Files.writeString(path,"broken")
        assertIs<LayoutWrite.Failed>(store.saveNodes(initial.positions))
        assertEquals("broken",Files.readString(path))
    }
}
