package org.evoleq.breed.lab.ui

import evoleq.toolkit.graph.*
import kotlin.test.*

class PreviewValidationOrderTest {
    @Test fun laterBadKeyPrecedesEarlierForeignScopeAndDomainDefect() {
        val rows = syntheticRows()
        val foreign = PreviewKey("foreign", PreviewKind.Node, "isolated").encoded()
        val mixed = rows.map { if (it.id == previewId(PreviewKind.Edge, "rules")) it.copy(refs = emptyList()) else it } +
            rows.first().copy(id = foreign) + rows.first().copy(id = "malformed")
        var calls = 0
        val policy: SnapshotPolicy<String> = { calls++; GraphDecision.Accepted }
        assertEquals(PreviewCandidate.InvalidKey(PreviewKeyFailure.Malformed("malformed")),
            projectPreview(mixed, emptyMap(), policy))
        assertEquals(PreviewEdgeRead.InvalidIdentity(PreviewIdentityFailure.Key(PreviewKeyFailure.Malformed("malformed"))),
            readPreviewEdge(mixed, PreviewKey.decode(previewId(PreviewKind.Edge, "rules"))))
        assertEquals(0, calls)
        assertIs<PreviewCandidate.Invalid>(projectPreview(mixed + rows.first(), emptyMap(), policy))
        assertEquals(0, calls)
        assertIs<PreviewCandidate.Accepted>(projectPreview(rows, syntheticGeometry, policy))
        assertEquals(1, calls)
    }

    @Test fun selectedEdgeShapePrecedesMissingLabelAndPayload() {
        val key = PreviewKey.decode(previewId(PreviewKind.Edge, "rules"))
        val rows = syntheticRows().filterNot { it.id == key.copy(kind = PreviewKind.Label).encoded() }
            .map { if (it.id == key.encoded()) it.copy(refs = emptyList(), value = evoleq.toolkit.types.Option.None) else it }
        assertEquals(PreviewEdgeRead.InvalidReferences(key), readPreviewEdge(rows, key))
    }
}
