package org.evoleq.breed.lab.ui

import java.nio.file.Files
import kotlin.test.*

class DetachNodeTest {
    private val point = LayoutPoint(120f, 90f)
    private val initial = GraphPositionState(mapOf("owner" to point),
        mapOf("owner" to LayoutMembership.Group("roles")))
    private val flow = graphPositionFlow()

    @Test fun detachCommitsOnlyAfterWriteAndKeepsWorldPosition() {
        val requested = flow.evolve(initial, GraphPositionAction.Detach("owner", "request-1"))
        assertEquals(initial.memberships, requested.state.memberships)
        assertEquals(initial.positions, requested.state.positions)
        assertEquals("request-1", requested.state.pendingDetaches["owner"]?.requestId)
        assertEquals(listOf(GraphPositionCommand.PersistDetach("owner",point,"request-1")),requested.commands)
        val written = flow.evolve(requested.state,GraphPositionAction.DetachWritten("owner","request-1"))
        assertEquals(LayoutMembership.Free,written.state.memberships["owner"])
        assertEquals(initial.positions,written.state.positions)
        assertTrue(written.state.pendingDetaches.isEmpty())
        assertTrue(written.commands.isEmpty())
    }

    @Test fun duplicateRequestAndStaleAcknowledgementHaveNoEffects() {
        val pending = flow.evolve(initial,GraphPositionAction.Detach("owner","new")).state
        assertEquals("new",pending.pendingDetaches["owner"]?.requestId)
        val duplicate = flow.evolve(pending,GraphPositionAction.Detach("owner","other"))
        assertEquals(pending,duplicate.state)
        assertTrue(duplicate.commands.isEmpty())
        assertEquals(pending,flow.evolve(pending,GraphPositionAction.DetachWritten("owner","old")).state)
        assertTrue(flow.evolve(initial,GraphPositionAction.Detach("absent","x")).commands.isEmpty())
        val free = initial.copy(memberships=mapOf("owner" to LayoutMembership.Free))
        assertEquals(free,flow.evolve(free,GraphPositionAction.Detach("owner","x")).state)
    }

    @Test fun failedWriteKeepsMembershipAllowsRetryAndLateMoveSurvivesSuccess() {
        val pending=flow.evolve(initial,GraphPositionAction.Detach("owner","r1")).state
        val failed=flow.evolve(pending,GraphPositionAction.DetachFailed("owner","r1")).state
        assertEquals(initial,failed)
        val retry=flow.evolve(failed,GraphPositionAction.Detach("owner","r2"))
        assertEquals(1,retry.commands.size)
        val moved=flow.evolve(retry.state,GraphPositionAction.Move("owner",LayoutPoint(20f,-5f))).state
        val done=flow.evolve(moved,GraphPositionAction.DetachWritten("owner","r2")).state
        assertEquals(LayoutPoint(140f,85f),done.positions["owner"])
        assertEquals(LayoutMembership.Free,done.memberships["owner"])
    }

    @Test fun versionOneMigratesOnSuccessfulDetachAndPositionDropPreservesMembership() {
        val path=Files.createTempDirectory("detach-layout").resolve("view.json")
        Files.writeString(path,"""{"schemaVersion":1,"viewId":"v","coordinateSpace":"dp","positions":{"owner":{"x":120,"y":90},"other":{"x":4,"y":5}}}""")
        val store=JsonGraphLayoutStore(path,"v")
        assertTrue(assertIs<LayoutRead.Loaded>(store.read()).layout.memberships.isEmpty())
        assertEquals(LayoutWrite.Saved,store.saveMembership("owner",point,LayoutMembership.Free))
        val layout=assertIs<LayoutRead.Loaded>(JsonGraphLayoutStore(path,"v").read()).layout
        assertEquals(LayoutMembership.Free,layout.memberships["owner"])
        assertEquals(point,layout.positions["owner"])
        assertTrue("other" in layout.positions)
        assertTrue(Files.readString(path).contains("\"schemaVersion\": 3"))
        assertEquals(LayoutWrite.Saved,store.saveNode("owner",LayoutPoint(200f,100f)))
        assertEquals(LayoutMembership.Free,assertIs<LayoutRead.Loaded>(store.read()).layout.memberships["owner"])
    }

    @Test fun malformedMetadataIsPreservedAndUnknownGroupRoundTrips() {
        val path=Files.createTempDirectory("detach-invalid").resolve("view.json")
        val store=JsonGraphLayoutStore(path,"v")
        val invalid="""{"schemaVersion":2,"viewId":"v","coordinateSpace":"dp","positions":{},"memberships":{"owner":{"kind":"free"}}}"""
        Files.writeString(path,invalid)
        assertIs<LayoutRead.Failed>(store.read())
        assertIs<LayoutWrite.Failed>(store.saveMembership("owner",point,LayoutMembership.Free))
        assertEquals(invalid,Files.readString(path))
        Files.delete(path)
        assertEquals(LayoutWrite.Saved,store.saveMembership("owner",point,LayoutMembership.Group("custom-group")))
        assertEquals(LayoutMembership.Group("custom-group"),assertIs<LayoutRead.Loaded>(store.read()).layout.memberships["owner"])
    }

    @Test fun restoredFreeNodeKeepsItsPointAndIsExcludedFromGroupBounds() {
        val groups=listOf(LayoutGroupSpec("roles","Rollen",listOf("owner","review")))
        val defaults=mapOf("owner" to LayoutPoint(0f,0f),"review" to LayoutPoint(200f,0f))
        val saved=GraphLayout("v",mapOf("owner" to point),mapOf("owner" to LayoutMembership.Free))
        val restored=restoreMembershipLayout(groups,emptyList(),defaults,saved)
        assertEquals(point,restored.positions["owner"])
        assertEquals(LayoutMembership.Free,restored.memberships["owner"])
        val active=activeLayoutGroups(groups,restored.memberships)
        assertEquals(listOf("review"),active.single().nodeIds)
        assertFalse(graphGroupRegions(active,restored.positions).single().group.nodeIds.contains("owner"))
    }

    @Test fun allDetachedOrUnavailableGroupsKeepEveryNodeVisible() {
        val groups=listOf(LayoutGroupSpec("roles","Rollen",listOf("owner")))
        val defaults=mapOf("owner" to point)
        for (membership in listOf(LayoutMembership.Free,LayoutMembership.Group("temporarily-unavailable"))) {
            val restored=restoreMembershipLayout(groups,emptyList(),defaults,
                GraphLayout("v",mapOf("owner" to point),mapOf("owner" to membership)))
            assertEquals(defaults,restored.positions)
            assertTrue(graphGroupRegions(activeLayoutGroups(groups,restored.memberships),restored.positions).isEmpty())
            assertEquals(membership,restored.memberships["owner"])
        }
    }
}
