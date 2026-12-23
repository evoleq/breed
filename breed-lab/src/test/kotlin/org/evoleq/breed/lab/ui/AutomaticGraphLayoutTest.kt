package org.evoleq.breed.lab.ui

import kotlin.test.*

class AutomaticGraphLayoutTest {
    private fun noOverlap(points: Map<String, LayoutPoint>, exceptPinned: Set<String> = emptySet()) {
        val entries = points.entries.toList()
        for (i in entries.indices) for (j in i+1 until entries.size) {
            val a = entries[i]; val b = entries[j]
            if (a.key in exceptPinned && b.key in exceptPinned) continue
            assertTrue(kotlin.math.abs(a.value.x-b.value.x) >= 210f || kotlin.math.abs(a.value.y-b.value.y) >= 96f, "$a overlaps $b")
        }
    }

    @Test fun connectedProcessIsDeterministicRegardlessOfInputOrder() {
        val nodes = listOf("reviewer","owner","impl1","impl2","mcp","resource","verifier")
        val links = listOf(LayoutLink("reviewer","owner"),LayoutLink("owner","impl1"),
            LayoutLink("owner","impl2"),LayoutLink("impl1","mcp"),LayoutLink("mcp","resource"),
            LayoutLink("resource","verifier"),LayoutLink("impl2","verifier"))
        val result = automaticGraphLayout(nodes,links)
        assertEquals(nodes.toSet(),result.keys)
        assertEquals(result,automaticGraphLayout(nodes.reversed(),links.reversed()))
        assertNotEquals(automaticGraphLayout(nodes,emptyList()),result)
        assertTrue(result.values.all { it.x.isFinite() && it.y.isFinite() })
        noOverlap(result)
    }

    @Test fun cyclesSelfLinksUnknownEndpointsAndDisconnectedNodesRemainUsable() {
        val nodes = listOf("a","b","c","isolated","standalone")
        val result = automaticGraphLayout(nodes,listOf(LayoutLink("a","b"),LayoutLink("b","c"),
            LayoutLink("c","a"),LayoutLink("a","a"),LayoutLink("unknown","a")))
        assertEquals(nodes.toSet(),result.keys)
        noOverlap(result)
        assertEquals(emptyMap(),automaticGraphLayout(emptyList(),emptyList()))
        val single = automaticGraphLayout(listOf("alone"),listOf(LayoutLink("alone","alone")))
        assertEquals(setOf("alone"),single.keys)
        assertTrue(single.values.single().x.isFinite() && single.values.single().y.isFinite())
    }

    @Test fun savedNodesStayExactlyFixedWhileNewNodesFindSpace() {
        val pinned = mapOf("owner" to LayoutPoint(-250f,130f),"mcp" to LayoutPoint(0f,0f),"temporarily-absent" to LayoutPoint(10f,10f))
        val result = automaticGraphLayout(listOf("owner","new1","new2","mcp"),
            listOf(LayoutLink("owner","new1"),LayoutLink("new1","mcp")),pinned)
        assertEquals(pinned["owner"],result["owner"])
        assertEquals(pinned["mcp"],result["mcp"])
        assertFalse("temporarily-absent" in result)
        noOverlap(result,pinned.keys)
    }

    @Test fun overlappingManualNodesArePreservedAndGeneratedNodeAvoidsThem() {
        val saved = mapOf("a" to LayoutPoint(0f,0f),"b" to LayoutPoint(0f,0f))
        val result = automaticGraphLayout(listOf("a","b","new"),emptyList(),saved)
        assertEquals(saved,result.filterKeys { it!="new" })
        assertEquals(saved,automaticGraphLayout(listOf("b","a"),emptyList(),saved))
        noOverlap(result,saved.keys)
    }

    @Test fun largerGraphHasFiniteNonOverlappingNodesAndRetainsIdentity() {
        val ids=(1..80).map { "node-$it" }
        val links=ids.zipWithNext { a,b -> LayoutLink(a,b) } + listOf(LayoutLink(ids.last(),ids.first()))
        val start=System.nanoTime()
        val result=automaticGraphLayout(ids,links)
        println("80-node layout elapsed ms="+(System.nanoTime()-start)/1_000_000.0)
        assertEquals(ids.toSet(),result.keys)
        assertTrue(result.values.all { it.x.isFinite() && it.y.isFinite() })
        noOverlap(result)
    }
}
