package org.evoleq.breed.lab.ui

import kotlin.test.*

class PreviewLocalReadRegressionTest {
    @Test fun disconnectedWrongOwnerBlocksPublicationButNotReadingRules() {
        val rows = syntheticRows()
        val isolated = previewId(PreviewKind.Node, "isolated")
        val label = rows.single { it.id == previewId(PreviewKind.Label, "rules") }
        val facts = rows + rows.first().copy(id = isolated) +
            label.copy(id = previewId(PreviewKind.Label, "isolated"), refs = listOf(isolated))
        val geometry = syntheticGeometry + ("isolated" to syntheticGeometry.getValue("review"))
        assertIs<PreviewCandidate.Rejected>(projectPreview(facts, geometry))
        val rules = PreviewKey.decode(previewId(PreviewKind.Edge, "rules"))
        val result = assertIs<PreviewEdgeRead.Success>(readPreviewEdge(facts, rules))
        assertEquals(rules, result.key)
        assertEquals(draftEdges.single { it.id == "rules" }, result.edge)
    }
}
