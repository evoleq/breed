package org.evoleq.breed.lab

internal data class GraphConnection<N, E>(
    val id: E, val from: N, val to: N, val label: String, val possible: Boolean = false,
    val showEndpoints: Boolean = true
)

internal data class GraphRoute(val lane: Float, val fromPort: Float, val toPort: Float)

internal fun <N> graphRoutes(edges: List<GraphConnection<N, *>>): List<GraphRoute> {
    val endpointCounts = mutableMapOf<N, Int>()
    for (edge in edges) {
        endpointCounts.merge(edge.from, 1, Int::plus)
        endpointCounts.merge(edge.to, 1, Int::plus)
    }
    val assigned = mutableMapOf<N, Int>()
    fun port(node: N): Float =
        assigned.merge(node, 1, Int::plus)!! / (endpointCounts.getValue(node) + 1f) - .5f

    return edges.mapIndexed { index, edge ->
        GraphRoute((index + 1f) / (edges.size + 1f), port(edge.from), port(edge.to))
    }
}
