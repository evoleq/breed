package org.evoleq.breed.lab.ui

import kotlin.test.*

/** Characterization and new contracts; operator executes these before/after implementation. */
class GraphConnectionTest {
    @Test fun desktopPointerConvertsPhysicalContentPixelsBeforeAddingDecoratedOrigin() {
        // Same endpoint on an undecorated display, decorated desktop, and 2x desktop.
        val pixel = androidx.compose.ui.geometry.Offset(240f, 160f)
        assertEquals(pixel, connectionWindowPoint(pixel, androidx.compose.ui.geometry.Offset.Zero, 1f, 1f))
        val origin = androidx.compose.ui.geometry.Offset(8f, 31f)
        assertEquals(androidx.compose.ui.geometry.Offset(248f, 191f), connectionWindowPoint(pixel, origin, 1f, 1f))
        assertEquals(androidx.compose.ui.geometry.Offset(128f, 111f), connectionWindowPoint(pixel, origin, 2f, 2f))
        assertFailsWith<IllegalArgumentException> { connectionWindowPoint(pixel, origin, 0f, 1f) }
    }

    @Test fun gateTwoCoversAllKindsAndObservedParallelWithSafeHeaderTargets() {
        val cases=connectionResultScenes
        assertEquals(listOf("node:review" to "group:SERVICES", "node:review" to "node:owner",
            "group:SERVICES" to "node:owner", "group:ROLES" to "group:SERVICES"),
            cases.take(4).map { it.source to it.target })
        val group=androidx.compose.ui.geometry.Rect(100f,20f,700f,420f)
        val point=connectionMeasuredPoint("group:SERVICES",group)
        assertTrue(group.contains(point))
        assertTrue(point.x>group.center.x) // blank header, away from title at the left
        assertTrue(point.y<group.top+30f)
    }

    @Test fun acceptedDraftLaneDiffersFromObservedAndRemainsOnEndpointBounds() {
        val a=GraphBounds(0f,0f,180f,66f)
        val b=GraphBounds(400f,0f,180f,66f)
        val observed=connectionRoute(a,b)
        val draft=draftConnectionRoute(a,b)
        assertNotEquals(observed,draft)
        assertEquals(180f,draft.first.x)
        assertEquals(400f,draft.second.x)
        assertTrue(draft.first.y in 0f..66f && draft.second.y in 0f..66f)
        assertEquals(draft, draftConnectionRoute(a,b))
    }

    @Test fun draftLabelAvoidsObservedLabelAndNodeWithoutMovingObservedGeometry() {
        val route=LayoutPoint(0f,40f) to LayoutPoint(600f,40f)
        val blocked=listOf(GraphBounds(280f,40f,160f,40f))
        val before=blocked.toList()
        val label=assertNotNull(draftCaptionGeometry(ConnectionCaption.Text("own"),route,100f,20f,blocked,1f).label)
        assertTrue(label.x+label.width<=280f || label.x>=440f || label.y+label.height<=40f || label.y>=80f)
        assertEquals(before,blocked)
    }

    private val scene = GraphHitScene(
        linkedMapOf("review" to GraphBounds(10f, 10f, 20f, 20f)),
        linkedMapOf("SERVICES" to GraphBounds(60f, 0f, 100f, 100f)),
        mapOf("handoff" to listOf(LayoutPoint(60f, 50f), LayoutPoint(160f, 50f))),
        mapOf("handoff" to GraphBounds(70f, 40f, 20f, 20f)))
    private val source = ConnectionEndpoint.Node("gallery", "review")
    private val target = ConnectionEndpoint.Group("gallery", "SERVICES")
    private fun begin(state: ConnectionSession = ConnectionSession(), id: Long = 1) =
        graphConnectionFlow().evolve(state, ConnectionAction.Begin(id, source, LayoutPoint(20f,20f), scene, "gallery", true)).state

    @Test fun characterizationLabelClickStillResolvesToOwningEdge() {
        assertEquals(GraphTarget.Edge("handoff"), graphTargetAt(scene, LayoutPoint(80f,50f), 1f))
        assertEquals(GraphTarget.Group("SERVICES"), graphTargetAt(scene, LayoutPoint(100f,80f), 1f))
    }
    @Test fun rawHitsKeepLabelIdentityAndPaintOrderWithoutExposingUnderlyingGroup() {
        val hits = graphHitsAt(scene, LayoutPoint(80f,50f), 1f)
        assertEquals(listOf(GraphHit.Label("handoff", "handoff"), GraphHit.Edge("handoff"), GraphHit.Group("SERVICES")), hits)
        assertNull(connectionTarget("gallery", hits.first()))
    }
    @Test fun labelIdentityIsIndependentOfItsMenuOwner() {
        val distinct=scene.copy(labels=mapOf("caption" to GraphBounds(70f,40f,20f,20f)),
            labelOwners=mapOf("caption" to "handoff"))
        assertEquals(GraphHit.Label("caption","handoff"),graphHitsAt(distinct,LayoutPoint(80f,50f),1f).first())
        assertEquals(GraphTarget.Edge("handoff"),graphTargetAt(distinct,LayoutPoint(80f,50f),1f))
    }
    @Test fun releaseCommitsOnceWithoutCommandsAndCancellationPreservesAcceptedDrafts() {
        val flow = graphConnectionFlow()
        val action = ConnectionAction.Release(1, "draft-1", LayoutPoint(100f,80f), scene, "gallery", true, 1f)
        val result = flow.evolve(begin(), action)
        assertEquals(listOf(ConnectionDraft("draft-1", source, target)), result.state.drafts)
        assertNull(result.state.gesture)
        assertTrue(result.commands.isEmpty())
        assertEquals(result.state, flow.evolve(result.state, action).state)
        val cancelled = flow.evolve(begin(result.state, 2), ConnectionAction.Cancel(2))
        assertEquals(result.state, cancelled.state)
        assertTrue(cancelled.commands.isEmpty())
    }
    @Test fun releaseUsesLiveFinalSampleAndRejectsRemovedGroupAndUnsupportedTopHits() {
        val flow = graphConnectionFlow()
        for (live in listOf(scene.copy(groups=emptyMap()), scene)) {
            val point = if (live.groups.isEmpty()) LayoutPoint(100f,80f) else LayoutPoint(80f,50f)
            val result = flow.evolve(begin(), ConnectionAction.Release(1,"x",point,live,"gallery",true,1f))
            assertTrue(result.state.drafts.isEmpty())
            assertNull(result.state.gesture)
        }
        val hover = flow.evolve(begin(), ConnectionAction.Move(1,LayoutPoint(100f,80f))).state
        assertTrue(flow.evolve(hover,ConnectionAction.Release(1,"x",LayoutPoint(200f,200f),scene,"gallery",true,1f)).state.drafts.isEmpty())
    }
    @Test fun fourEndpointKindsReversePairsDuplicatesScopeBusyAndLateCallbacks() {
        val endpoints = listOf(source, target)
        val both = scene.copy(nodes=scene.nodes+("other" to GraphBounds(180f,0f,20f,20f)),
            groups=scene.groups+("OTHER" to GraphBounds(220f,0f,20f,20f)))
        val destinations = listOf(ConnectionEndpoint.Node("gallery","other"), ConnectionEndpoint.Group("gallery","OTHER"))
        for (a in endpoints) for (b in destinations) {
            assertEquals(b, eligibleConnection(a,b,both,"gallery",emptyList(),true))
            val draft = ConnectionDraft("d",a,b)
            assertNull(eligibleConnection(a,b,both,"gallery",listOf(draft),true))
            assertEquals(a,eligibleConnection(b,a,both,"gallery",listOf(draft),true))
            assertNull(eligibleConnection(a,b,both,"other-scope",emptyList(),true))
            assertNull(eligibleConnection(a,b,both,"gallery",emptyList(),false))
            assertNull(eligibleConnection(a,a,both,"gallery",emptyList(),true))
        }
        val newer=begin(id=2)
        assertEquals(newer,graphConnectionFlow().evolve(newer,ConnectionAction.Cancel(1)).state)
        assertEquals(newer,graphConnectionFlow().evolve(newer,ConnectionAction.Release(1,"late",LayoutPoint(100f,80f),scene,"gallery",true,1f)).state)
        assertEquals(ConnectionSession(),graphConnectionFlow().evolve(newer,ConnectionAction.Reset).state)
    }
    @Test fun showcaseOptInIsExplicitAndRejectsUnknownModes() {
        assertNull(connectionShowcaseMode(null))
        assertEquals(ConnectionShowcaseMode.GUIDED,connectionShowcaseMode("guided"))
        assertEquals(ConnectionShowcaseMode.UNATTENDED,connectionShowcaseMode("unattended"))
        assertFailsWith<IllegalArgumentException> { connectionShowcaseMode("auto") }
    }
}
