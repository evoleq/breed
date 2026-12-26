package org.evoleq.breed.lab.ui

import androidx.compose.ui.geometry.Offset

internal enum class DraftKind(val label: String) { ROLE("Rolle"), HUMAN("Human Gate"), MCP("MCP"), RESOURCE("Ressource"), SERVICE("Service") }
internal data class DraftNode(val id: String, val title: String, val kind: DraftKind, val status: String, val position: Offset)
internal data class DraftEdge(val id: String, val from: String, val to: String, val label: String, val pending: Boolean = true, val bottom: Boolean = false)
internal val draftNodes = listOf(
    DraftNode("review", "Reviewer", DraftKind.ROLE, "Vorschlag eingereicht", Offset(35f,65f)),
    DraftNode("owner", "Mission Owner", DraftKind.HUMAN, "Deine Freigabe", Offset(345f,65f)),
    DraftNode("impl1", "Implementor 1", DraftKind.ROLE, "Wartet", Offset(655f,65f)),
    DraftNode("github", "GitHub", DraftKind.MCP, "Verfügbar", Offset(965f,65f)),
    DraftNode("manifest", "Coding Manifest", DraftKind.RESOURCE, "Verfügbar", Offset(35f,305f)),
    DraftNode("tests", "Test-Service", DraftKind.SERVICE, "Wartet", Offset(345f,305f)),
    DraftNode("impl2", "Implementor 2", DraftKind.ROLE, "Wartet", Offset(655f,305f)),
    DraftNode("ide", "IDE", DraftKind.MCP, "Verfügbar", Offset(965f,305f)),
    DraftNode("report", "Testbericht", DraftKind.RESOURCE, "Ausstehend", Offset(35f,545f)),
    DraftNode("verify", "Verifier", DraftKind.ROLE, "Wartet", Offset(345f,545f)),
    DraftNode("impl3", "Implementor 3", DraftKind.ROLE, "Wartet", Offset(655f,545f)),
    DraftNode("repo", "Repository", DraftKind.RESOURCE, "Verfügbar", Offset(965f,545f)),
)
internal val draftEdges = listOf(
    DraftEdge("proposal","review","owner","Vorschlag",false),
    DraftEdge("approval1","owner","impl1","Freigabe"),
    DraftEdge("approval2","owner","impl2","Freigabe"),
    DraftEdge("approval3","owner","impl3","Freigabe"),
    DraftEdge("tool1","impl1","github","nutzt"),
    DraftEdge("tool2","impl2","ide","nutzt"),
    DraftEdge("source1","github","repo","Zugriff"),
    DraftEdge("source2","ide","repo","Zugriff"),
    DraftEdge("rules","manifest","review","Vorgaben",false),
    DraftEdge("write","impl3","repo","schreibt"),
    DraftEdge("check","repo","verify","Prüfung",bottom=true),
    DraftEdge("run","verify","tests","Testauftrag"),
    DraftEdge("result","tests","report","Ergebnis"),
)
