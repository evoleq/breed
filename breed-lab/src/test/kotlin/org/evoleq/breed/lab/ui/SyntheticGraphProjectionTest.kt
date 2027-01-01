package org.evoleq.breed.lab.ui

import androidx.compose.ui.geometry.Offset
import evoleq.toolkit.graph.*
import evoleq.toolkit.types.Option
import kotlin.test.*

class SyntheticGraphProjectionTest {
    private fun scopedRows(graph: String, prefix: String = ""): List<TypedElement<String, PreviewContent>> {
        fun scoped(id: String): String = PreviewKey.decode(id).let {
            it.copy(graph = graph, local = prefix + it.local).encoded()
        }
        return syntheticRows().map { it.copy(id = scoped(it.id), refs = it.refs.map(::scoped)) }
    }

    private fun accepted(rows: List<TypedElement<String, PreviewContent>> = syntheticRows()): PreviewProjection =
        assertIs<PreviewCandidate.Accepted>(projectPreview(rows, syntheticGeometry)).projection

    @Test fun projectedFixtureRetainsIndependentCharacterizationAndDirectedLabelIdentity() {
        val scene = accepted()
        assertEquals(draftNodes, scene.nodes)
        assertEquals(draftEdges, scene.edges)
        assertEquals(listOf("manifest", "review"), scene.edges.first { it.id == "rules" }.let { listOf(it.from, it.to) })
        assertEquals(DraftEdge("rules", "manifest", "review", "Vorgaben", false), scene.edges.first { it.id == "rules" })
        assertEquals(listOf("impl1", "impl2", "impl3"), scene.edges.filter { it.label == "Freigabe" }.map { it.to })
        assertTrue(scene.edges.filter { it.label == "Freigabe" }.all { it.from == "owner" && it.pending })
        assertEquals(GraphTarget.Edge("rules"), scene.labelTarget("rules"))
    }

    @Test fun reversalReadsValidatedReferencesRatherThanFixtureEndpoints() {
        val reversed = syntheticRows().map { if (it.id == previewId(PreviewKind.Edge, "rules")) it.copy(refs = it.refs.reversed()) else it }
        val edge = accepted(reversed).edges.first { it.id == "rules" }
        assertEquals("review", edge.from)
        assertEquals("manifest", edge.to)
    }

    @Test fun wrongOwnerCannotBorrowAnotherApprovalAndRetainsLastPublication() {
        val good = accepted()
        val wrong = syntheticRows().map { if (it.id == previewId(PreviewKind.Label, "approval2")) it.copy(refs = listOf(previewId(PreviewKind.Node, "owner"))) else it }
        val candidate = projectPreview(wrong, syntheticGeometry)
        assertIs<PreviewCandidate.Rejected>(candidate)
        assertSame(good, retainPreview(good, candidate))
        assertNull(retainPreview(null, candidate))
    }

    @Test fun structuralFailurePrecedesPolicyAndExceptionsPropagate() {
        val rows = syntheticRows()
        var calls = 0
        val policy: SnapshotPolicy<String> = { calls++; error("policy") }
        assertIs<PreviewCandidate.Invalid>(projectPreview(rows + rows.first(), syntheticGeometry, policy))
        assertIs<PreviewCandidate.Invalid>(projectPreview(rows.mapIndexed { i, row -> if (i == 0) row.copy(refs = listOf("missing")) else row }, syntheticGeometry, policy))
        assertEquals(0, calls)
        assertFailsWith<IllegalStateException> { projectPreview(rows, syntheticGeometry, policy) }
    }

    @Test fun missingContentUnknownAttachmentAndIdentityScopeRemainExplicit() {
        val rows = syntheticRows()
        assertIs<PreviewCandidate.Unavailable>(projectPreview(rows.mapIndexed { i, row -> if (i == 0) row.copy(value = Option.None) else row }, syntheticGeometry))
        val snapshot = assertIs<ValidatedGraphResult.Success>(createValidatedSnapshot(rows.map { Element(it.id, it.refs) }, acceptingSnapshotPolicy<String>())).value
        assertIs<GraphResult.Failure>(snapshot.withPayloads(mapOf("unknown" to PreviewContent.Label("x"))))
        val key = PreviewKey("g:raph", PreviewKind.Label, "id:with:separators")
        assertEquals(key, PreviewKey.decode(key.encoded()))
        assertNotEquals(key.encoded(), key.copy(graph = "another").encoded())
    }

    @Test fun textEditsKeepKeysGeometryAndTopology() {
        val first = accepted()
        val changed = accepted(syntheticRows().map { if (it.id == previewId(PreviewKind.Label, "rules")) it.copy(value = Option.Some(PreviewContent.Label("Changed"))) else it })
        assertEquals(first.snapshot, changed.snapshot)
        assertEquals(first.nodes, changed.nodes)
        assertEquals(first.labelTarget("rules"), changed.labelTarget("rules"))
        assertEquals("Changed", changed.edges.first { it.id == "rules" }.label)
    }

    @Test fun separateHomogeneousGraphsReuseLocalIdsWithIndependentGeometryAndLabels() {
        val first = accepted()
        val geometry = syntheticGeometry + ("review" to Offset(17f, 29f))
        val rows = scopedRows("another:graph").map {
            if (PreviewKey.decode(it.id).let { key -> key.kind == PreviewKind.Label && key.local == "rules" })
                it.copy(value = Option.Some(PreviewContent.Label("Other rules"))) else it
        }
        val second = assertIs<PreviewCandidate.Accepted>(projectPreview(rows, geometry)).projection

        assertEquals(first.nodes.map { it.id }, second.nodes.map { it.id })
        assertEquals(first.edges.map { it.id }, second.edges.map { it.id })
        assertEquals(Offset(17f, 29f), second.nodes.single { it.id == "review" }.position)
        assertEquals(syntheticGeometry.getValue("review"), first.nodes.single { it.id == "review" }.position)
        assertEquals("Other rules", second.edges.single { it.id == "rules" }.label)
        assertEquals("Vorgaben", first.edges.single { it.id == "rules" }.label)
        assertEquals(GraphTarget.Edge("rules"), second.labelTarget("rules"))
        assertNotEquals(first.snapshot, second.snapshot)
    }

    @Test fun nonDefaultScopePreservesAsymmetricLabelsAndDirectedOwners() {
        val rows = scopedRows("non-default").map { row ->
            val key = PreviewKey.decode(row.id)
            when {
                key.kind == PreviewKind.Edge && key.local == "rules" -> row.copy(refs = row.refs.reversed())
                key.kind == PreviewKind.Label && key.local == "approval2" -> row.copy(value = Option.Some(PreviewContent.Label("Only second")))
                else -> row
            }
        }
        val scene = assertIs<PreviewCandidate.Accepted>(projectPreview(rows, syntheticGeometry)).projection
        val rules = scene.edges.single { it.id == "rules" }
        assertEquals(listOf("review", "manifest", "Vorgaben"), listOf(rules.from, rules.to, rules.label))
        assertEquals("Only second", scene.edges.single { it.id == "approval2" }.label)
        assertEquals("Freigabe", scene.edges.single { it.id == "approval1" }.label)
        assertEquals(GraphTarget.Edge("approval2"), scene.labelTarget("approval2"))
        assertEquals(GraphTarget.Edge("rules"), scene.labelTarget("rules"))
    }

    @Test fun mixedScopesRejectBeforeGeometryEvenWithDisjointIdsAndAcceptingPolicy() {
        val mixed = syntheticRows() + scopedRows("foreign", "foreign-")
        var calls = 0
        val policy: SnapshotPolicy<String> = { calls++; GraphDecision.Accepted }
        assertIs<PreviewCandidate.Rejected>(projectPreview(mixed, emptyMap()))
        assertIs<PreviewCandidate.Rejected>(projectPreview(mixed, emptyMap(), policy))
        assertIs<PreviewCandidate.Rejected>(projectPreview(syntheticRows() + scopedRows("foreign"), syntheticGeometry, policy))
        assertIs<PreviewCandidate.Invalid>(projectPreview(mixed + mixed.first(), emptyMap(), policy))
        assertEquals(0, calls)
    }

    @Test fun acceptingPolicyCannotBypassMandatoryOwnerOrEndpointSafety() {
        val rows = syntheticRows()
        val policy = acceptingSnapshotPolicy<String>()
        val wrongOwner = rows.map {
            if (it.id == previewId(PreviewKind.Label, "approval2"))
                it.copy(refs = listOf(previewId(PreviewKind.Edge, "approval1"))) else it
        }
        val wrongEndpoint = rows.map {
            if (it.id == previewId(PreviewKind.Edge, "rules"))
                it.copy(refs = listOf(previewId(PreviewKind.Edge, "approval1"), previewId(PreviewKind.Node, "review"))) else it
        }
        assertIs<PreviewCandidate.Rejected>(projectPreview(wrongOwner, syntheticGeometry, policy))
        assertIs<PreviewCandidate.Rejected>(projectPreview(wrongEndpoint, syntheticGeometry, policy))
    }

    @Test fun noncanonicalAliasesHaveTypedFailuresBeforeOptionalPolicyAndGeometry() {
        val first = syntheticRows().first()
        var calls = 0
        val policy: SnapshotPolicy<String> = { calls++; GraphDecision.Accepted }
        for (id in listOf("0" + first.id, "+" + first.id)) {
            val result = assertIs<PreviewCandidate.InvalidKey>(
                projectPreview(syntheticRows() + first.copy(id = id), emptyMap(), policy)
            )
            assertEquals(PreviewKeyFailure.Noncanonical(id), result.problem)
            assertEquals(PreviewKeyResult.Failure(result.problem), PreviewKey.parse(id))
        }
        assertEquals(0, calls)
    }

    @Test fun malformedKeysHaveTypedFailuresWithoutExceptions() {
        val first = syntheticRows().first()
        val good = accepted()
        for (id in listOf("malformed", "2147483647:xNode:review", "1:xUnknown:review",
            "99999999999999999999:xNode:review", "1:xNode", "-1:xNode:review", ":xNode:review")) {
            val result = assertIs<PreviewCandidate.InvalidKey>(
                projectPreview(syntheticRows() + first.copy(id = id), emptyMap())
            )
            assertEquals(PreviewKeyFailure.Malformed(id), result.problem)
            assertSame(good, retainPreview(good, result))
            assertNull(retainPreview(null, result))
            assertFailsWith<IllegalStateException> { PreviewKey.decode(id) }
        }
    }

    @Test fun structuralDefectsPrecedeTypedKeyFailures() {
        val bad = syntheticRows().first().copy(id = "malformed")
        var calls = 0
        val policy: SnapshotPolicy<String> = { calls++; error("must not run") }
        assertIs<PreviewCandidate.Invalid>(projectPreview(listOf(bad, bad), emptyMap(), policy))
        assertIs<PreviewCandidate.Invalid>(projectPreview(listOf(bad.copy(refs = listOf("missing"))), emptyMap(), policy))
        assertEquals(0, calls)
    }

    @Test fun canonicalKeysRoundTripSeparatorsUnicodeAndEmptyComponents() {
        for (graph in listOf("", "g:raph", "图:🌱")) {
            for (local in listOf("", "id:with:separators", "节点:🌱")) {
                for (kind in PreviewKind.entries) {
                    val key = PreviewKey(graph, kind, local)
                    assertEquals(PreviewKeyResult.Parsed(key), PreviewKey.parse(key.encoded()))
                    assertEquals(key.encoded(), PreviewKey.decode(key.encoded()).encoded())
                }
            }
        }
        val graph = "图:🌱"
        val prefix = "节点:🌱:"
        val geometry = syntheticGeometry.mapKeys { (id, _) -> prefix + id }
        val scene = assertIs<PreviewCandidate.Accepted>(projectPreview(scopedRows(graph, prefix), geometry)).projection
        assertEquals(GraphTarget.Edge(prefix + "rules"), scene.labelTarget(prefix + "rules"))
    }

}
