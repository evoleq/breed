package org.evoleq.breed.lab.ui

import kotlin.test.*

class GraphPositionEvolutionTest {
    private val initial=GraphPositionState(mapOf("owner" to LayoutPoint(10f,20f)))
    private val flow=graphPositionFlow()

    @Test fun moveIsPureAndDropDescribesExactlyOneWrite() {
        val moved=flow.evolve(initial,GraphPositionAction.Move("owner",LayoutPoint(5f,-2f)))
        assertEquals(LayoutPoint(15f,18f),moved.state.positions["owner"])
        assertEquals(LayoutPoint(10f,20f),initial.positions["owner"])
        assertTrue(moved.commands.isEmpty())
        val dropped=flow.evolve(moved.state,GraphPositionAction.Drop("owner"))
        assertEquals(moved.state,dropped.state)
        assertEquals(listOf(GraphPositionCommand.PersistNode("owner",LayoutPoint(15f,18f))),dropped.commands)
    }

    @Test fun cancelRestoresOriginAndUnknownNodeHasNoEffects() {
        val moved=flow.evolve(initial,GraphPositionAction.Move("owner",LayoutPoint(20f,20f))).state
        assertNotEquals(initial,moved)
        val cancelled=flow.evolve(moved,GraphPositionAction.Cancel("owner",LayoutPoint(10f,20f)))
        assertEquals(initial,cancelled.state)
        assertTrue(cancelled.commands.isEmpty())
        assertEquals(initial,flow.evolve(initial,GraphPositionAction.Move("absent",LayoutPoint(1f,2f))).state)
        assertTrue(flow.evolve(initial,GraphPositionAction.Drop("absent")).commands.isEmpty())
    }

    @Test fun installOwnsItsSnapshotAndInvalidMovementIsIdentity() {
        val source=mutableMapOf("new" to LayoutPoint(1f,2f))
        val installed=flow.evolve(initial,GraphPositionAction.Install(source))
        source.clear()
        assertEquals(mapOf("new" to LayoutPoint(1f,2f)),installed.state.positions)
        val bad=flow.evolve(initial,GraphPositionAction.Move("owner",LayoutPoint(Float.NaN,0f)))
        assertEquals(initial,bad.state)
        assertTrue(bad.commands.isEmpty())
    }
}
