package org.evoleq.breed.lab

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue

class GraphRoutesTest {
    @Test fun opposingParallelAndLoopEdgesHaveIndependentLanesAndPorts() {
        val edges = listOf(
            GraphConnection("offer", "A", "B", "Offer"),
            GraphConnection("reply", "B", "A", "Reply"),
            GraphConnection("evidence", "A", "B", "Evidence"),
            GraphConnection("verify", "A", "A", "Verification")
        )
        val routes = graphRoutes(edges)
        assertEquals(edges.size, routes.map { it.lane }.toSet().size)
        val portsAtA = edges.zip(routes).flatMap { (edge, route) ->
            listOfNotNull(route.fromPort.takeIf { edge.from == "A" },
                route.toPort.takeIf { edge.to == "A" })
        }
        assertEquals(5, portsAtA.toSet().size)
        assertTrue(portsAtA.all { it > -.5f && it < .5f })
        assertEquals(routes, graphRoutes(edges))
    }
}
