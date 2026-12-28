package org.evoleq.breed.lab.ui

import kotlin.test.*

/** Operator-run regressions: no fixture, workflow or runtime authority changes. */
class GraphConnectionVisualRegressionTest {
    @Test fun nestedDirectionsStayInExposedGapBeforeAndAfterMovementIncludingCoincidentCentres() {
        val group=GraphBounds(20f,20f,300f,220f)
        val source=ConnectionEndpoint.Group("irrigation-gallery-v1","WATER")
        val target=ConnectionEndpoint.Node(source.scope,"tank")
        val drafts=listOf(ConnectionDraft("outward",target,source),ConnectionDraft("inward",source,target))
        val session=ConnectionSession(drafts)
        for (node in listOf(GraphBounds(60f,90f,180f,66f), GraphBounds(80f,97f,180f,66f),
            GraphBounds(45f,65f,180f,66f))) {
            val scene=GraphHitScene(mapOf("tank" to node),mapOf("WATER" to group),emptyMap())
            val routes=drafts.map { draft ->
                val a=endpointBounds(draft.source,scene)!!
                val b=endpointBounds(draft.target,scene)!!
                val route=draftConnectionRoute(a,b)
                assertEquals(route,connectionRoute(a,b),"nested preview and final share direction")
                assertNotEquals(route.first,route.second)
                for (step in 1..9) {
                    val t=step/10f
                    val point=LayoutPoint(route.first.x+(route.second.x-route.first.x)*t,
                        route.first.y+(route.second.y-route.first.y)*t)
                    assertTrue(group.contains(point))
                    assertFalse(node.contains(point),"shaft and arrow approach must remain outside member")
                }
                assertTrue(a.contains(route.first)); assertTrue(b.contains(route.second))
                val middle=LayoutPoint((route.first.x+route.second.x)/2,(route.first.y+route.second.y)/2)
                val painted=scene.copy(edges=mapOf(draft.id to listOf(route.first,route.second)))
                assertEquals(GraphHit.Edge(draft.id),graphHitsAt(painted,middle,.1f).first(),"visible gap remains pickable")
                assertEquals(GraphHit.Node("tank"),graphHitsAt(scene,LayoutPoint(node.x+10,node.y+10),0f).first())
                route
            }
            assertNotEquals(routes[0].first,routes[1].second,"opposite directions use distinct lanes")
            assertEquals(drafts,session.drafts,"movement derives routes without replacing draft identities")
        }
    }

    @Test fun allFourPaintedPaddingStripsBlockAdmissionAndReleaseAtMultipleZooms() {
        val flow=graphConnectionFlow()
        for (zoom in listOf(.5f,1f,2f)) {
            val route=LayoutPoint(0f,0f) to LayoutPoint(200f,0f)
            val label=draftConnectionLabel(route,100f/zoom,20f/zoom,emptyList(),zoom)
            assertEquals(106f/zoom,label.width)
            assertEquals(24f/zoom,label.height)
            val points=listOf(LayoutPoint(label.x+1f/zoom,label.y+label.height/2),
                LayoutPoint(label.x+label.width-1f/zoom,label.y+label.height/2),
                LayoutPoint(label.x+label.width/2,label.y+1f/zoom),
                LayoutPoint(label.x+label.width/2,label.y+label.height-1f/zoom))
            val scene=GraphHitScene(mapOf("source" to GraphBounds(-100f,-100f,20f,20f)),
                mapOf("under" to GraphBounds(-500f,-500f,1000f,1000f)),emptyMap(),mapOf("draft" to label))
            val source=ConnectionEndpoint.Node("gallery","source")
            for (point in points) {
                val hit=graphHitsAt(scene,point,0f).first()
                assertIs<GraphHit.Label>(hit)
                assertNull(connectionTarget("gallery",hit))
                // Same raw-hit admission as pressGesture: labels cannot issue Begin.
                val endpoint=connectionTarget("gallery",hit)
                val admitted=endpoint?.let {
                    flow.evolve(ConnectionSession(),ConnectionAction.Begin(1,it,point,scene,"gallery",true)).state
                } ?: ConnectionSession()
                assertNull(admitted.gesture)
                val begun=flow.evolve(ConnectionSession(),ConnectionAction.Begin(2,source,LayoutPoint(-90f,-90f),scene,"gallery",true)).state
                val released=flow.evolve(begun,ConnectionAction.Release(2,"no",point,scene,"gallery",true,0f))
                assertTrue(released.state.drafts.isEmpty()); assertNull(released.state.gesture)
                assertTrue(released.commands.isEmpty())
            }
            // A blocker touching only the padding must participate in label placement.
            val strip=GraphBounds(label.x,label.y,1f/zoom,label.height)
            assertNotEquals(label,draftConnectionLabel(route,100f/zoom,20f/zoom,listOf(strip),zoom))
        }
    }
}
