package org.evoleq.breed.lab.ui

import androidx.compose.ui.geometry.Offset
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotEquals

/** Characterizes the actual synthetic preview without starting Compose or reading a layout. */
class GraphDesignPreviewTest {
    @Test fun orderedNodesRetainIdentityMetadataAndInitialGeometry() {
        assertEquals(listOf(
            DraftNode("review", "Reviewer", DraftKind.ROLE, "Vorschlag eingereicht", Offset(35f, 65f)),
            DraftNode("owner", "Mission Owner", DraftKind.HUMAN, "Deine Freigabe", Offset(345f, 65f)),
            DraftNode("impl1", "Implementor 1", DraftKind.ROLE, "Wartet", Offset(655f, 65f)),
            DraftNode("github", "GitHub", DraftKind.MCP, "Verfügbar", Offset(965f, 65f)),
            DraftNode("manifest", "Coding Manifest", DraftKind.RESOURCE, "Verfügbar", Offset(35f, 305f)),
            DraftNode("tests", "Test-Service", DraftKind.SERVICE, "Wartet", Offset(345f, 305f)),
            DraftNode("impl2", "Implementor 2", DraftKind.ROLE, "Wartet", Offset(655f, 305f)),
            DraftNode("ide", "IDE", DraftKind.MCP, "Verfügbar", Offset(965f, 305f)),
            DraftNode("report", "Testbericht", DraftKind.RESOURCE, "Ausstehend", Offset(35f, 545f)),
            DraftNode("verify", "Verifier", DraftKind.ROLE, "Wartet", Offset(345f, 545f)),
            DraftNode("impl3", "Implementor 3", DraftKind.ROLE, "Wartet", Offset(655f, 545f)),
            DraftNode("repo", "Repository", DraftKind.RESOURCE, "Verfügbar", Offset(965f, 545f)),
        ), draftNodes)
        assertEquals(listOf("Rolle", "Human Gate", "MCP", "Ressource", "Service"),
            DraftKind.entries.map { it.label })
    }

    @Test fun orderedEdgesRetainDirectedEndpointsLabelsPendingStateAndRoutingHints() {
        // All flags are explicit: changing a constructor default must not change this oracle.
        assertEquals(listOf(
            DraftEdge("proposal", "review", "owner", "Vorschlag", false, false),
            DraftEdge("approval1", "owner", "impl1", "Freigabe", true, false),
            DraftEdge("approval2", "owner", "impl2", "Freigabe", true, false),
            DraftEdge("approval3", "owner", "impl3", "Freigabe", true, false),
            DraftEdge("tool1", "impl1", "github", "nutzt", true, false),
            DraftEdge("tool2", "impl2", "ide", "nutzt", true, false),
            DraftEdge("source1", "github", "repo", "Zugriff", true, false),
            DraftEdge("source2", "ide", "repo", "Zugriff", true, false),
            DraftEdge("rules", "manifest", "review", "Vorgaben", false, false),
            DraftEdge("write", "impl3", "repo", "schreibt", true, false),
            DraftEdge("check", "repo", "verify", "Prüfung", true, true),
            DraftEdge("run", "verify", "tests", "Testauftrag", true, false),
            DraftEdge("result", "tests", "report", "Ergebnis", true, false),
        ), draftEdges)
    }

    @Test fun initialRoutesRetainDirectedAnchorsLabelPositionsAndSampling() {
        val positions = draftNodes.associate { it.id to it.position }
        // Independent expected coordinates, in fixture order; ordinary curves use 31 samples.
        val anchors = listOf(
            Triple(Offset(215f, 98f), Offset(345f, 98f), Offset(280f, 98f)),
            Triple(Offset(525f, 98f), Offset(655f, 98f), Offset(590f, 98f)),
            Triple(Offset(525f, 98f), Offset(655f, 338f), Offset(590f, 218f)),
            Triple(Offset(435f, 131f), Offset(745f, 545f), Offset(590f, 338f)),
            Triple(Offset(835f, 98f), Offset(965f, 98f), Offset(900f, 98f)),
            Triple(Offset(835f, 338f), Offset(965f, 338f), Offset(900f, 338f)),
            Triple(Offset(1145f, 98f), Offset(1145f, 578f), Offset(1200f, 338f)),
            Triple(Offset(1055f, 371f), Offset(1055f, 545f), Offset(1055f, 458f)),
            Triple(Offset(125f, 305f), Offset(125f, 131f), Offset(125f, 218f)),
            Triple(Offset(835f, 578f), Offset(965f, 578f), Offset(900f, 578f)),
            Triple(Offset(1055f, 611f), Offset(435f, 611f), Offset(745f, 676f)),
            Triple(Offset(435f, 545f), Offset(435f, 371f), Offset(435f, 458f)),
            Triple(Offset(345f, 338f), Offset(215f, 578f), Offset(280f, 458f)),
        )
        assertEquals(anchors.size, draftEdges.size)
        draftEdges.zip(anchors).forEach { (edge, expected) ->
            val actual = route(edge, positions)
            assertEquals(expected.first, actual.points.first(), "${edge.id} source anchor")
            assertEquals(expected.second, actual.points.last(), "${edge.id} target anchor")
            assertEquals(expected.third, actual.label, "${edge.id} label")
            val polyline = edge.id == "source1" || edge.id == "check"
            assertEquals(if (polyline) 4 else 31, actual.points.size, edge.id)
            if (!polyline) assertEquals(expected.third, actual.points[15], edge.id)
        }
        assertEquals(listOf(Offset(1145f, 98f), Offset(1200f, 98f),
            Offset(1200f, 578f), Offset(1145f, 578f)),
            route(draftEdges.single { it.id == "source1" }, positions).points)
        assertEquals(listOf(Offset(1055f, 611f), Offset(1055f, 676f),
            Offset(435f, 676f), Offset(435f, 611f)),
            route(draftEdges.single { it.id == "check" }, positions).points)
    }

    @Test fun reversingRulesReversesItsRouteWithoutSubstitutingAnotherEdge() {
        val rules = draftEdges.single { it.id == "rules" }
        val positions = draftNodes.associate { it.id to it.position }
        val original = route(rules, positions)
        val reversed = route(rules.copy(from = rules.to, to = rules.from), positions)
        assertNotEquals(original.points.first(), reversed.points.first())
        assertEquals(original.points.first(), reversed.points.last())
        assertEquals(original.points.last(), reversed.points.first())
        assertEquals(original.label, reversed.label)
    }
}
