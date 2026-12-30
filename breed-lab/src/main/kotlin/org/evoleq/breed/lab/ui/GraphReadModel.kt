package org.evoleq.breed.lab.ui

import androidx.compose.ui.geometry.Offset

internal enum class DraftKind(val label: String) { ROLE("Rolle"), HUMAN("Human Gate"), MCP("MCP"), RESOURCE("Ressource"), SERVICE("Service") }
internal data class DraftNode(val id: String, val title: String, val kind: DraftKind, val status: String, val position: Offset)
internal data class DraftEdge(val id: String, val from: String, val to: String, val label: String, val pending: Boolean = true, val bottom: Boolean = false)

internal sealed interface GraphTarget {
    data class Node(val id: String) : GraphTarget
    data class Group(val id: String) : GraphTarget
    data class Edge(val id: String) : GraphTarget
    data object Area : GraphTarget
    data object Background : GraphTarget
}
