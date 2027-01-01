package org.evoleq.breed.lab.ui

import kotlin.test.*

class GraphAreaSelectionTest {
    private val flow=graphAreaFlow()
    private val nodes=mapOf("inside" to GraphBounds(20f,30f,180f,66f),
        "partial" to GraphBounds(230f,30f,180f,66f), "outside" to GraphBounds(600f,30f,180f,66f))
    @Test fun allFourDragDirectionsSelectTheSameFullyContainedNodes() {
        val corners=listOf(LayoutPoint(0f,0f) to LayoutPoint(300f,140f),
            LayoutPoint(300f,140f) to LayoutPoint(0f,0f),
            LayoutPoint(0f,140f) to LayoutPoint(300f,0f),
            LayoutPoint(300f,0f) to LayoutPoint(0f,140f))
        corners.forEach { (start,end) ->
            val begun=flow.evolve(AreaSelection.Inactive,AreaAction.Begin(start)).state
            val dragged=flow.evolve(begun,AreaAction.Extend(end)).state
            assertEquals(GraphBounds(0f,0f,300f,140f),areaBounds(dragged))
            assertEquals(setOf("inside"),areaNodeIds(dragged,nodes))
            val completed=flow.evolve(dragged,AreaAction.Finish(nodes))
            assertEquals(AreaSelection.Ready(GraphBounds(0f,0f,300f,140f),setOf("inside")),completed.state)
            assertTrue(completed.commands.isEmpty())
        }
    }
    @Test fun boundaryIsInclusiveAndMembershipIsNotAnInputToSelection() {
        val area=AreaSelection.Dragging(LayoutPoint(20f,30f),LayoutPoint(200f,96f))
        assertEquals(setOf("inside"),areaNodeIds(area,nodes))
        val ready=flow.evolve(area,AreaAction.Finish(nodes)).state
        assertEquals(setOf("inside"),areaNodeIds(ready,emptyMap()))
    }
    @Test fun dismissCancelsBothDraggingAndReadyWithoutCommands() {
        val dragging=AreaSelection.Dragging(LayoutPoint(0f,0f),LayoutPoint(400f,200f))
        val ready=flow.evolve(dragging,AreaAction.Finish(nodes)).state
        listOf(dragging,ready).forEach { state ->
            val result=flow.evolve(state,AreaAction.Dismiss)
            assertEquals(AreaSelection.Inactive,result.state)
            assertTrue(result.commands.isEmpty())
        }
        assertEquals(AreaSelection.Inactive,flow.evolve(AreaSelection.Inactive,AreaAction.Extend(LayoutPoint(1f,2f))).state)
    }
    @Test fun invalidPointsAndDegenerateAreasCannotProduceAnInvalidFrame() {
        val start=AreaSelection.Inactive
        assertEquals(start,flow.evolve(start,AreaAction.Begin(LayoutPoint(Float.NaN,0f))).state)
        val dragging=flow.evolve(start,AreaAction.Begin(LayoutPoint(1f,2f))).state
        assertEquals(dragging,flow.evolve(dragging,AreaAction.Extend(LayoutPoint(Float.POSITIVE_INFINITY,0f))).state)
        assertEquals(start,flow.evolve(dragging,AreaAction.Finish(nodes)).state)
        val line=AreaSelection.Dragging(LayoutPoint(0f,0f),LayoutPoint(0f,150f))
        assertEquals(start,flow.evolve(line,AreaAction.Finish(nodes)).state)
        val empty=AreaSelection.Dragging(LayoutPoint(700f,200f),LayoutPoint(800f,300f))
        assertEquals(emptySet(),(flow.evolve(empty,AreaAction.Finish(nodes)).state as AreaSelection.Ready).nodeIds)
    }
}
