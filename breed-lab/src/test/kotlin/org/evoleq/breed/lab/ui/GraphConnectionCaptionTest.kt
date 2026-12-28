package org.evoleq.breed.lab.ui

import kotlin.test.*

class GraphConnectionCaptionTest {
    @Test fun captionsAreTypedCommandFreeIsolatedAndGuarded() {
        val a=ConnectionEndpoint.Node("gallery","a")
        val b=ConnectionEndpoint.Node("gallery","b")
        val first=ConnectionDraft("one",a,b)
        val second=ConnectionDraft("two",b,a)
        val flow=graphConnectionFlow()
        var state=ConnectionSession(listOf(first,second))
        assertEquals(ConnectionCaption.Anchor,first.caption)
        for(caption in listOf(ConnectionCaption.Hidden,ConnectionCaption.Text("Wasser"),ConnectionCaption.Anchor)) {
            val result=flow.evolve(state,ConnectionAction.Caption("one",caption,true))
            assertTrue(result.commands.isEmpty())
            state=result.state
            assertEquals(caption,state.drafts.first().caption)
            assertEquals(second,state.drafts.last())
            assertEquals(first.copy(caption=caption),state.drafts.first())
        }
        assertEquals(state,flow.evolve(state,ConnectionAction.Caption("one",ConnectionCaption.Hidden,false)).state)
        assertEquals(state,flow.evolve(state,ConnectionAction.Caption("missing",ConnectionCaption.Hidden,true)).state)
        assertEquals(state,flow.evolve(state,ConnectionAction.Caption("one",ConnectionCaption.Text("  "),true)).state)
        val active=state.copy(gesture=ConnectionGesture(9,a,LayoutPoint(0f,0f),LayoutPoint(1f,1f)))
        assertEquals(active,flow.evolve(active,ConnectionAction.Caption("one",ConnectionCaption.Hidden,true)).state)
        val reset=flow.evolve(state,ConnectionAction.Reset).state
        assertEquals(reset,flow.evolve(reset,ConnectionAction.Caption("one",ConnectionCaption.Text("stale"),true)).state)
    }

    @Test fun textReplacesAnchorAndStaysOnShaftInBothDirectionsAtEveryZoom() {
        val routes=listOf(LayoutPoint(0f,0f) to LayoutPoint(240f,0f),
            LayoutPoint(0f,0f) to LayoutPoint(0f,240f),
            LayoutPoint(0f,0f) to LayoutPoint(240f,180f))
        for(zoom in listOf(.5f,1f,2f)) for(route in routes.flatMap { listOf(it,it.second to it.first) }) {
            val geometry=draftCaptionGeometry(ConnectionCaption.Text("A"),route,30f/zoom,16f/zoom,emptyList(),zoom)
            assertNull(geometry.anchor,"text must have no invisible anchor")
            val label=assertNotNull(geometry.label)
            val middle=LayoutPoint((route.first.x+route.second.x)/2,(route.first.y+route.second.y)/2)
            assertEquals(middle.x,label.x+label.width/2,.001f)
            assertEquals(middle.y,label.y+label.height/2,.001f)
            assertEquals(36f/zoom,label.width)
            val id="connection:own"
            val scene=GraphHitScene(emptyMap(),emptyMap(),mapOf(id to listOf(route.first,route.second)),mapOf(id to label))
            for(point in listOf(LayoutPoint(label.x+1f/zoom,middle.y),
                LayoutPoint(label.x+label.width-1f/zoom,middle.y),
                LayoutPoint(middle.x,label.y+1f/zoom),LayoutPoint(middle.x,label.y+label.height-1f/zoom))) {
                assertEquals(GraphHit.Label(id,id),graphHitsAt(scene,point,0f).first())
                assertNull(connectionTarget("gallery",graphHitsAt(scene,point,0f).first()))
                assertEquals(GraphTarget.Edge(id),graphTargetAt(scene,point,0f))
            }
            val moved=route.let { (a,b) -> LayoutPoint(a.x+10,a.y+20) to LayoutPoint(b.x+10,b.y+20) }
            val shifted=assertNotNull(draftCaptionGeometry(ConnectionCaption.Text("A"),moved,
                30f/zoom,16f/zoom,emptyList(),zoom).label)
            assertEquals(label.x+10,shifted.x,.001f); assertEquals(label.y+20,shifted.y,.001f)
            val anchor=draftCaptionGeometry(ConnectionCaption.Anchor,route,0f,0f,emptyList(),zoom)
            assertNotNull(anchor.anchor); assertNull(anchor.label)
            val hidden=draftCaptionGeometry(ConnectionCaption.Hidden,route,0f,0f,emptyList(),zoom)
            assertNull(hidden.anchor); assertNull(hidden.label)
            val hiddenScene=scene.copy(labels=emptyMap())
            assertEquals(GraphTarget.Edge(id),graphTargetAt(hiddenScene,middle,0f))
            assertEquals(GraphTarget.Background,graphTargetAt(hiddenScene,LayoutPoint(label.x+1,label.y+1),0f))
        }
    }

    @Test fun collisionSlidesAlongShaftAndExhaustionNeverDropsText() {
        for(route in listOf(LayoutPoint(0f,0f) to LayoutPoint(300f,0f),
            LayoutPoint(0f,0f) to LayoutPoint(0f,300f),
            LayoutPoint(0f,0f) to LayoutPoint(300f,300f))) {
            val initial=assertNotNull(draftCaptionGeometry(ConnectionCaption.Text("A"),route,30f,16f,emptyList(),1f).label)
            val shifted=assertNotNull(draftCaptionGeometry(ConnectionCaption.Text("B"),route,30f,16f,listOf(initial),1f).label)
            assertNotEquals(initial,shifted)
            val cx=shifted.x+shifted.width/2; val cy=shifted.y+shifted.height/2
            val dx=route.second.x-route.first.x; val dy=route.second.y-route.first.y
            assertEquals(0f,(cx-route.first.x)*dy-(cy-route.first.y)*dx,.01f)
            assertFalse(shifted.contains(route.first)); assertFalse(shifted.contains(route.second))
            assertNotNull(draftCaptionGeometry(ConnectionCaption.Text("A"),route,30f,16f,
                listOf(GraphBounds(-1000f,-1000f,2000f,2000f)),1f).label)
        }
    }

    @Test fun nodeOverMidpointSlidesInlineCaptionToClearShaftWithOwnedPaddingHits() {
        val node=GraphBounds(260f,-30f,80f,60f)
        val route=LayoutPoint(0f,0f) to LayoutPoint(600f,0f)
        for(zoom in listOf(.5f,1f,2f)) for(r in listOf(route,route.second to route.first)) {
            val label=assertNotNull(draftCaptionGeometry(ConnectionCaption.Text("own"),r,
                40f/zoom,16f/zoom,listOf(node),zoom).label)
            assertTrue(label.x+label.width<=node.x || label.x>=node.x+node.width)
            assertEquals(0f,label.y+label.height/2,.001f,"caption stays inline")
            val id="connection:own"
            val scene=GraphHitScene(mapOf("blocker" to node),
                mapOf("under" to GraphBounds(-100f,-100f,800f,200f)),
                mapOf(id to listOf(r.first,r.second)),mapOf(id to label))
            for(point in listOf(LayoutPoint(label.x+1f/zoom,0f),
                LayoutPoint(label.x+label.width-1f/zoom,0f),
                LayoutPoint(label.x+label.width/2,label.y+1f/zoom),
                LayoutPoint(label.x+label.width/2,label.y+label.height-1f/zoom))) {
                assertEquals(GraphHit.Label(id,id),graphHitsAt(scene,point,0f).first())
                assertEquals(GraphTarget.Edge(id),graphTargetAt(scene,point,0f))
            }
        }
    }

    @Test fun nestedShortLabelsRemainInlineAfterMovementWithOwnIdentity() {
        val group=GraphBounds(20f,20f,300f,220f)
        for(node in listOf(GraphBounds(60f,90f,180f,66f),GraphBounds(80f,97f,180f,66f))) {
            for(route in listOf(draftConnectionRoute(group,node),draftConnectionRoute(node,group))) {
                val geometry=draftCaptionGeometry(ConnectionCaption.Text("A"),route,10f,12f,emptyList(),1f)
                assertNull(geometry.anchor)
                val label=assertNotNull(geometry.label)
                assertEquals((route.first.x+route.second.x)/2,label.x+label.width/2,.001f)
                assertEquals((route.first.y+route.second.y)/2,label.y+label.height/2,.001f)
                assertFalse(label.contains(route.first)); assertFalse(label.contains(route.second))
                val id="connection:own"
                val scene=GraphHitScene(emptyMap(),emptyMap(),mapOf(id to listOf(route.first,route.second)),mapOf(id to label))
                assertEquals(GraphTarget.Edge(id),graphTargetAt(scene,LayoutPoint(label.x+label.width/2,label.y+label.height/2),0f))
            }
        }
    }
}
