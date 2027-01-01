package org.evoleq.breed.lab.ui

import evoleq.toolkit.graph.TypedElement
import evoleq.toolkit.types.Option
import kotlin.test.*

class PreviewEdgeReadTest {
    private val key = PreviewKey.decode(previewId(PreviewKind.Edge, "rules"))
    private val edgeId = key.encoded()
    private val labelId = key.copy(kind = PreviewKind.Label).encoded()
    private val nodeId = previewId(PreviewKind.Node, "manifest")
    private fun changed(id: String, edit: (TypedElement<String, PreviewContent>) -> TypedElement<String, PreviewContent>) =
        syntheticRows().map { if (it.id == id) edit(it) else it }
    private fun success(facts: List<TypedElement<String, PreviewContent>>) =
        assertIs<PreviewEdgeRead.Success>(readPreviewEdge(facts, key))

    @Test fun orderedDirectionAndRepeatedEndpointsAreObservedWithoutGeometry() {
        assertEquals(draftEdges.single { it.id == "rules" }, success(syntheticRows()).edge)
        val reversed = success(changed(edgeId) { it.copy(refs = it.refs.reversed()) })
        assertEquals(key, reversed.key)
        assertEquals("review" to "manifest", reversed.edge.from to reversed.edge.to)
        val repeated = success(changed(edgeId) { it.copy(refs = listOf(nodeId, nodeId)) }).edge
        assertEquals("manifest" to "manifest", repeated.from to repeated.to)
    }

    @Test fun selectedEdgeRequiresOrderedNodePairAndNodesWithoutReferences() {
        for (refs in listOf(emptyList(), listOf(nodeId), listOf(nodeId, nodeId, nodeId), listOf(nodeId, labelId))) {
            assertEquals(PreviewEdgeRead.InvalidReferences(key), readPreviewEdge(changed(edgeId) { it.copy(refs = refs) }, key))
        }
        assertEquals(PreviewEdgeRead.InvalidReferences(PreviewKey.decode(nodeId)),
            readPreviewEdge(changed(nodeId) { it.copy(refs = listOf(edgeId)) }, key))
    }

    @Test fun exactSameLocalLabelMustExistAndOwnSelectedEdge() {
        assertEquals(PreviewEdgeRead.Missing(key.copy(kind = PreviewKind.Label)), readPreviewEdge(syntheticRows().filterNot { it.id == labelId }, key))
        for (refs in listOf(emptyList(), listOf(nodeId), listOf(previewId(PreviewKind.Edge, "approval1")), listOf(edgeId, edgeId))) {
            assertEquals(PreviewEdgeRead.InvalidReferences(key.copy(kind = PreviewKind.Label)),
                readPreviewEdge(changed(labelId) { it.copy(refs = refs) }, key))
        }
    }

    @Test fun allSelectedPayloadsAreRequiredAndTyped() {
        val targets = listOf(edgeId, labelId, nodeId, previewId(PreviewKind.Node, "review"))
        for (id in targets) {
            assertEquals(PreviewEdgeRead.InvalidPayload(PreviewBindingFailure.Missing(id)),
                readPreviewEdge(changed(id) { it.copy(value = Option.None) }, key))
            val wrong: PreviewContent = if (id == labelId) PreviewContent.Edge(false, false) else PreviewContent.Label("wrong")
            assertEquals(PreviewEdgeRead.InvalidPayload(PreviewBindingFailure.WrongKind(id, PreviewKey.decode(id).kind)),
                readPreviewEdge(changed(id) { it.copy(value = Option.Some(wrong)) }, key))
        }
    }

    @Test fun disconnectedStructuralDefectsVetoEvenMissingOrForeignSelection() {
        val rows = syntheticRows()
        val duplicate = rows + rows.first()
        val dangling = rows + rows.first().copy(id = previewId(PreviewKind.Node, "unrelated"), refs = listOf("absent"))
        for (facts in listOf(duplicate, dangling)) {
            for (selection in listOf(key, key.copy(local = "absent"), key.copy(graph = "foreign")))
                assertIs<PreviewEdgeRead.InvalidStructure>(readPreviewEdge(facts, selection))
        }
    }

    @Test fun canonicalIdentityAndScopeAreGlobalAndPrecedeLocalDomainChecks() {
        val rows = changed(edgeId) { it.copy(refs = emptyList()) }
        for (id in listOf("malformed", "0${nodeId}")) {
            val result = assertIs<PreviewEdgeRead.InvalidIdentity>(readPreviewEdge(rows + rows.first().copy(id = id), key))
            assertIs<PreviewIdentityFailure.Key>(result.problem)
        }
        val foreign = PreviewKey("another", PreviewKind.Node, "isolated").encoded()
        assertIs<PreviewIdentityFailure.Scope>(assertIs<PreviewEdgeRead.InvalidIdentity>(
            readPreviewEdge(rows + rows.first().copy(id = foreign), key)).problem)
        assertEquals(PreviewEdgeRead.ForeignSelection(key.copy(graph = "foreign"), key.graph),
            readPreviewEdge(syntheticRows(), key.copy(graph = "foreign")))
    }

    @Test fun missingSelectionAndWrongKindAreDistinct() {
        val missing = key.copy(local = "absent")
        assertEquals(PreviewEdgeRead.Missing(missing), readPreviewEdge(syntheticRows(), missing))
        val node = PreviewKey.decode(nodeId)
        assertEquals(PreviewEdgeRead.WrongSelectionKind(node), readPreviewEdge(syntheticRows(), node))
        assertEquals(PreviewEdgeRead.Missing(key), readPreviewEdge(emptyList(), key))
    }

    @Test fun structurallyClosedUnrelatedDomainAndContentDefectsDoNotVetoInspection() {
        val otherEdge = previewId(PreviewKind.Edge, "approval1")
        val otherLabel = previewId(PreviewKind.Label, "approval1")
        val otherNode = previewId(PreviewKind.Node, "impl1")
        val cases = listOf(
            changed(otherEdge) { it.copy(refs = listOf(nodeId)) } to PreviewCandidate.Rejected(otherEdge),
            changed(otherLabel) { it.copy(refs = listOf(nodeId)) } to PreviewCandidate.Rejected(otherLabel),
            changed(otherNode) { it.copy(refs = listOf(otherEdge)) } to PreviewCandidate.Rejected(otherNode),
            changed(otherEdge) { it.copy(value = Option.None) } to PreviewCandidate.Unavailable(otherEdge),
            changed(otherLabel) { it.copy(value = Option.Some(PreviewContent.Edge(false, false))) } to
                PreviewCandidate.Unavailable(otherLabel),
            changed(otherNode) { it.copy(value = Option.None) } to PreviewCandidate.Unavailable(otherNode),
        )
        val flow = previewPublicationFlow()
        val accepted = flow.evolve(PreviewPublication(), PreviewRevision(syntheticRows(), syntheticGeometry))
        assertNotNull(accepted.state.scene)
        assertNull(accepted.state.failure)
        assertTrue(accepted.commands.isEmpty())
        for ((facts, expected) in cases) {
            assertEquals(draftEdges.single { it.id == "rules" }, success(facts).edge)
            assertEquals(expected, projectPreview(facts, syntheticGeometry))
            val rejected = flow.evolve(accepted.state, PreviewRevision(facts, syntheticGeometry))
            assertSame(accepted.state.scene, rejected.state.scene)
            assertEquals(PreviewPublicationFailure.Candidate(expected), rejected.state.failure)
            assertTrue(rejected.commands.isEmpty())
        }
    }
}
