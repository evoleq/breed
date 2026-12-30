package org.evoleq.breed.lab.ui

import androidx.compose.ui.geometry.Offset
import kotlin.test.*

/** Characterization at the extracted pure boundary; no pixel or focus claim. */
class GraphSharedGeometryTest {
    @Test fun genericRoutingIsIndependentOfGalleryIdentityAndRequiresBothEndpoints() {
        val positions=mapOf("a" to Offset(0f,0f),"b" to Offset(310f,240f))
        val edge=DraftEdge("source1","a","b","label")
        val generic=graphRoute(edge,positions)
        assertEquals(generic,graphRoute(edge.copy(id="unrelated"),positions))
        assertEquals(31,generic.points.size)
        assertEquals(Offset(180f,33f),generic.points.first())
        assertEquals(Offset(310f,273f),generic.points.last())
        assertEquals(4,route(edge,positions).points.size)
        assertFailsWith<NoSuchElementException> { graphRoute(edge,positions-"b") }
    }

    @Test fun overlappingHitsRetainDescendingLayerOrderAndExplicitLabelOwnership() {
        val bounds=GraphBounds(0f,0f,180f,66f)
        val scene=GraphHitScene(
            linkedMapOf("first" to bounds,"last" to bounds),
            mapOf("group" to bounds),
            mapOf("edge" to listOf(LayoutPoint(0f,10f),LayoutPoint(180f,10f))),
            linkedMapOf("fallback" to bounds,"caption" to bounds),
            mapOf("caption" to "edge"),
        )
        val point=LayoutPoint(10f,10f)
        assertEquals(listOf(GraphHit.Node("last"),GraphHit.Node("first"),
            GraphHit.Label("caption","edge"),GraphHit.Label("fallback","fallback"),
            GraphHit.Edge("edge"),GraphHit.Group("group")),graphHitsAt(scene,point,0f))
        assertEquals(GraphTarget.Edge("edge"),graphTargetAt(scene.copy(nodes=emptyMap()),point,0f))
        assertEquals(GraphTarget.Background,graphTargetAt(scene,LayoutPoint(-1f,-1f),0f))
    }
}
