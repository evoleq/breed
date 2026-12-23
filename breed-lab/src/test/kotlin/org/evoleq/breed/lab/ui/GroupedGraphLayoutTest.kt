package org.evoleq.breed.lab.ui

import kotlin.test.*

class GroupedGraphLayoutTest {
    private val groups = listOf(
        LayoutGroupSpec("roles","Rollen",listOf("review","owner","impl1","impl2","verify")),
        LayoutGroupSpec("services","Services",listOf("mcp","test")),
        LayoutGroupSpec("resources","Ressourcen",listOf("repo","manifest","report")),
    )
    private val links = listOf(LayoutLink("review","owner"),LayoutLink("owner","impl1"),
        LayoutLink("owner","impl2"),LayoutLink("impl1","mcp"),LayoutLink("mcp","repo"))

    @Test fun regionsContainTheirNodesAndInitiallyRemainSeparate() {
        val positions=groupedGraphLayout(groups,links)
        assertEquals(groups.flatMap { it.nodeIds }.toSet(),positions.keys)
        val regions=graphGroupRegions(groups,positions)
        assertEquals(groups.size,regions.size)
        regions.forEach { region ->
            region.group.nodeIds.forEach { id ->
                val point=positions.getValue(id)
                assertTrue(point.x>=region.x && point.y>=region.y+32)
                assertTrue(point.x+180<=region.x+region.width && point.y+66<=region.y+region.height)
            }
        }
        regions.forEachIndexed { index,a ->
            regions.drop(index+1).forEach { b ->
                assertTrue(a.x+a.width<=b.x || b.x+b.width<=a.x || a.y+a.height<=b.y || b.y+b.height<=a.y)
            }
        }
    }

    @Test fun savedPositionsKeepPriorityAndBoundsFollowThem() {
        val pinned=mapOf("owner" to LayoutPoint(-120f,800f))
        val positions=groupedGraphLayout(groups,links,pinned)
        assertEquals(pinned.getValue("owner"),positions.getValue("owner"))
        val region=graphGroupRegions(groups,positions).first { it.group.id=="roles" }
        assertTrue(region.x<=-120 && region.y+region.height>=866)
    }

    @Test fun cyclesAdditionalGroupsAndInputOrderAreDeterministic() {
        val all=groups+LayoutGroupSpec("extra","Weitere",listOf("x","y"))
        val cyclic=links+listOf(LayoutLink("impl1","review"),LayoutLink("x","x"))
        assertEquals(groupedGraphLayout(all,cyclic),
            groupedGraphLayout(all.map { it.copy(nodeIds=it.nodeIds.reversed()) },cyclic.reversed()))
        assertEquals(all.flatMap { it.nodeIds }.toSet(),groupedGraphLayout(all,cyclic).keys)
        assertTrue(groupedGraphLayout(emptyList(),emptyList()).isEmpty())
    }

    @Test fun conflictingMembershipIsRejectedAtBoundary() {
        assertFailsWith<IllegalArgumentException> {
            groupedGraphLayout(groups+LayoutGroupSpec("other","Other",listOf("owner")),links)
        }
    }
}
