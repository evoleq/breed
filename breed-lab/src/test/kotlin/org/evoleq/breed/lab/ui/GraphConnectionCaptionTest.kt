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

    @Test fun narrowFeasibleIntervalWinsInBothDirectionsAndAfterBlockersReturn() {
        val route=LayoutPoint(0f,0f) to LayoutPoint(600f,0f)
        val blockers=listOf(5f,235f,419f).map { GraphBounds(it,-30f,180f,66f) }
        for(r in listOf(route,route.second to route.first)) {
            fun label(obstacles: List<GraphBounds>)=assertNotNull(draftCaptionGeometry(
                ConnectionCaption.Text("own"),r,40f,16f,obstacles,1f).label)
            val placed=label(blockers)
            assertEquals(46f,placed.width)
            assertEquals(212f,placed.x+placed.width/2,.0001f,"nearest feasible centre in [208,212]")
            assertEquals(0f,placed.y+placed.height/2)
            assertCaptionClear(placed,blockers)
            assertEquals(300f,label(blockers.map { it.copy(y=100f) }).let { it.x+it.width/2 })
            assertEquals(placed,label(blockers),"returning blockers restores derived placement")
            val id="connection:own"
            val scene=GraphHitScene(blockers.mapIndexed { i,b -> "node:$i" to b }.toMap(),
                mapOf("under" to GraphBounds(-100f,-100f,800f,200f)),
                mapOf(id to listOf(r.first,r.second)),mapOf(id to placed))
            for(point in listOf(LayoutPoint(placed.x+1f,0f),LayoutPoint(placed.x+placed.width-1f,0f),
                LayoutPoint(212f,placed.y+1f),LayoutPoint(212f,placed.y+placed.height-1f))) {
                assertEquals(GraphHit.Label(id,id),graphHitsAt(scene,point,0f).first())
                assertEquals(GraphTarget.Edge(id),graphTargetAt(scene,point,0f))
                assertNull(connectionTarget("gallery",graphHitsAt(scene,point,0f).first()))
            }
        }
    }

    @Test fun exactPlacementHandlesVerticalDiagonalTangencyAndFullObstruction() {
        val routes=listOf(LayoutPoint(0f,0f) to LayoutPoint(0f,600f),
            LayoutPoint(0f,0f) to LayoutPoint(600f,600f))
        for(route in routes) for(r in listOf(route,route.second to route.first)) {
            val vertical=route.second.x==0f
            val blocker=if(vertical) GraphBounds(-30f,250f,60f,100f)
                else GraphBounds(250f,250f,100f,100f)
            val label=assertNotNull(draftCaptionGeometry(ConnectionCaption.Text("own"),r,
                40f,16f,listOf(blocker),1f).label)
            assertCaptionClear(label,listOf(blocker))
            val cx=label.x+label.width/2; val cy=label.y+label.height/2
            if(vertical) { assertEquals(0f,cx); assertEquals(60f,kotlin.math.abs(cy-300f),.001f) }
            else { assertEquals(cx,cy,.001f); assertEquals(60f,kotlin.math.abs(cy-300f),.001f) }
            val obstruction=GraphBounds(-1000f,-1000f,3000f,3000f)
            val fallback=assertNotNull(draftCaptionGeometry(ConnectionCaption.Text("own"),r,
                40f,16f,listOf(obstruction),1f).label)
            assertEquals(if(vertical) 0f else 300f,fallback.x+fallback.width/2)
            assertEquals(300f,fallback.y+fallback.height/2)
        }
        val horizontal=LayoutPoint(0f,0f) to LayoutPoint(600f,0f)
        // Both horizontal contacts and a parallel vertical contact are permitted.
        val tangent=listOf(GraphBounds(200f,-10f,77f,20f),GraphBounds(323f,-10f,77f,20f),
            GraphBounds(280f,10f,40f,30f))
        val label=assertNotNull(draftCaptionGeometry(ConnectionCaption.Text("own"),horizontal,
            40f,16f,tangent,1f).label)
        assertEquals(300f,label.x+label.width/2)
        assertCaptionClear(label,tangent)
    }

    @Test fun fractionalBoundaryPlacementChecksActualFloatPaddingAndZeroLengthFallback() {
        val route=LayoutPoint(.1f,.1f) to LayoutPoint(600.1f,.1f)
        val blockers=listOf(5.1f,235.1f,419.1f).map { GraphBounds(it,-29.9f,180f,66f) }
        for(r in listOf(route,route.second to route.first)) {
            val label=assertNotNull(draftCaptionGeometry(ConnectionCaption.Text("own"),r,
                40f,16f,blockers,1f).label)
            assertCaptionClear(label,blockers)
            assertEquals(212.1f,label.x+label.width/2,.0001f)
        }
        val point=LayoutPoint(20f,30f)
        val label=assertNotNull(draftCaptionGeometry(ConnectionCaption.Text("own"),point to point,
            40f,16f,listOf(GraphBounds(0f,0f,100f,100f)),1f).label)
        assertEquals(20f,label.x+label.width/2)
        assertEquals(30f,label.y+label.height/2)
    }

    @Test fun stationaryFloatTangencyPreservesNearestGapAndOwnedPadding() {
        val route=LayoutPoint(0f,120.4f) to LayoutPoint(600f,120.4f)
        for(x in listOf(235f,245f)) for(r in listOf(route,route.second to route.first)) {
            val tangent=GraphBounds(120f,130.4f,180f,66f)
            val blockers=listOf(5f,x,x+184f).map { GraphBounds(it,60f,180f,66f) }+tangent
            val label=assertNotNull(draftCaptionGeometry(ConnectionCaption.Text("own"),r,
                40f,16f,blockers,1f).label)
            assertEquals(tangent.y,label.y+label.height,"painted Float bottom is exactly tangent")
            assertEquals(x-23f,label.x+label.width/2,"nearest clear centre, not midpoint fallback")
            assertCaptionClear(label,blockers)
            val id="connection:own"
            val scene=GraphHitScene(blockers.mapIndexed { i,b -> "node:$i" to b }.toMap(),
                mapOf("under" to GraphBounds(0f,0f,600f,200f)),
                mapOf(id to listOf(r.first,r.second)),mapOf(id to label))
            for(point in listOf(LayoutPoint(label.x+1f,120.4f),
                LayoutPoint(label.x+label.width-1f,120.4f),
                LayoutPoint(x-23f,label.y+1f),LayoutPoint(x-23f,label.y+label.height-1f))) {
                assertEquals(GraphHit.Label(id,id),graphHitsAt(scene,point,0f).first())
                assertEquals(GraphTarget.Edge(id),graphTargetAt(scene,point,0f))
                assertNull(connectionTarget("gallery",graphHitsAt(scene,point,0f).first()))
            }
        }
    }

    @Test fun stationaryFloatContactAndActualOverlapRemainDistinctOnBothAxes() {
        val horizontal=LayoutPoint(0f,120.4f) to LayoutPoint(600f,120.4f)
        val vertical=LayoutPoint(120.4f,0f) to LayoutPoint(120.4f,600f)
        for(route in listOf(horizontal,vertical)) for(r in listOf(route,route.second to route.first)) {
            val midpoint=assertNotNull(draftCaptionGeometry(ConnectionCaption.Text("own"),r,
                40f,16f,emptyList(),1f).label)
            val horizontalAxis=route.first.y==route.second.y
            val edge=if(horizontalAxis) midpoint.y+midpoint.height else midpoint.x+midpoint.width
            fun blocker(lower: Float)=if(horizontalAxis) GraphBounds(120f,lower,180f,66f)
                else GraphBounds(lower,120f,66f,180f)
            val tangent=blocker(edge)
            val touching=assertNotNull(draftCaptionGeometry(ConnectionCaption.Text("own"),r,
                40f,16f,listOf(tangent),1f).label)
            assertEquals(midpoint,touching,"strict contact preserves midpoint preference")
            assertCaptionClear(touching,listOf(tangent))
            val overlapping=blocker(Math.nextDown(edge))
            val shifted=assertNotNull(draftCaptionGeometry(ConnectionCaption.Text("own"),r,
                40f,16f,listOf(overlapping),1f).label)
            assertNotEquals(midpoint,shifted,"one Float step into the mask must not be called clear")
            assertCaptionClear(shifted,listOf(overlapping))
        }
    }

    @Test fun movingAxisFloatContactRetainsClearGapAndOwnedPadding() {
        val route=LayoutPoint(0f,0f) to LayoutPoint(640f,0f)
        val left=Math.nextUp(220f)
        val blockers=listOf(left-180f,266f,450f).map { GraphBounds(it,-30f,180f,66f) }
        for(r in listOf(route,route.second to route.first)) {
            val label=assertNotNull(draftCaptionGeometry(ConnectionCaption.Text("own"),r,
                40f,16f,blockers,1f).label)
            assertEquals(46f,label.width)
            assertEquals(left,label.x,"nearest painted gap must survive ideal Double rejection")
            assertEquals(266f,label.x+label.width,"Float rounding permits strict contact on both sides")
            assertEquals(blockers.first().x+blockers.first().width,label.x)
            assertCaptionClear(label,blockers)
            val id="connection:own"
            val scene=GraphHitScene(blockers.mapIndexed { i,b -> "node:$i" to b }.toMap(),
                mapOf("under" to GraphBounds(0f,-100f,640f,200f)),
                mapOf(id to listOf(r.first,r.second)),mapOf(id to label))
            for(point in listOf(LayoutPoint(label.x+1f,0f),LayoutPoint(label.x+label.width-1f,0f),
                LayoutPoint(label.x+label.width/2,label.y+1f),
                LayoutPoint(label.x+label.width/2,label.y+label.height-1f))) {
                assertEquals(GraphHit.Label(id,id),graphHitsAt(scene,point,0f).first())
                assertEquals(GraphTarget.Edge(id),graphTargetAt(scene,point,0f))
                assertNull(connectionTarget("gallery",graphHitsAt(scene,point,0f).first()))
            }
        }
    }

    private fun assertCaptionClear(label: GraphBounds, blockers: List<GraphBounds>) {
        assertTrue(blockers.none { label.x<it.x+it.width && label.x+label.width>it.x &&
            label.y<it.y+it.height && label.y+label.height>it.y },"real padded bounds must be clear")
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
