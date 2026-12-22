package org.evoleq.breed.lab

internal data class GraphConnection(
    val id: String, val from: String, val to: String, val label: String, val possible: Boolean = false,
    val showEndpoints: Boolean = true
)

internal data class GraphRoute(val lane: Float, val fromPort: Float, val toPort: Float)

internal fun graphRoutes(edges: List<GraphConnection>): List<GraphRoute> {
    val endpointCounts = mutableMapOf<String, Int>()
    for (edge in edges) {
        endpointCounts.merge(edge.from, 1, Int::plus)
        endpointCounts.merge(edge.to, 1, Int::plus)
    }
    val assigned = mutableMapOf<String, Int>()
    fun port(node: String): Float =
        assigned.merge(node, 1, Int::plus)!! / (endpointCounts.getValue(node) + 1f) - .5f

    return edges.mapIndexed { index, edge ->
        GraphRoute((index + 1f) / (edges.size + 1f), port(edge.from), port(edge.to))
    }
}
