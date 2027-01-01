package org.evoleq.breed.lab.ui

import evoleq.toolkit.graph.*
import evoleq.toolkit.graph.json.*
import evoleq.toolkit.types.Option
import kotlinx.serialization.json.*
import java.util.concurrent.CancellationException
import kotlin.test.*

class PreviewGraphInterchangeTest {
    private fun accepted() = assertIs<PreviewCandidate.Accepted>(projectPreview(syntheticRows(), syntheticGeometry))
    private fun bindings(): Map<String, PreviewContent> = syntheticRows().associate {
        it.id to (it.value as Option.Some<PreviewContent>).value
    }
    private fun wire(elements: List<Element>, version: Int = 1): String = buildJsonObject {
        put("version", version)
        putJsonArray("elements") {
            elements.forEach { row -> add(buildJsonObject {
                put("id", row.id)
                putJsonArray("refs") { row.refs.forEach { add(JsonPrimitive(it)) } }
            }) }
        }
    }.toString()
    private fun imported(wire: String, content: Map<String, PreviewContent> = bindings()) =
        assertIs<PreviewInterchangeResult.Success>(importPreviewGraphJson(wire, content, syntheticGeometry)).projection

    @Test fun roundtripContainsOnlyOrderedStructureAndUsesExternalContentAndGeometry() {
        val original = accepted()
        val encoded = original.encodePreviewGraphJson()
        assertEquals(Json.parseToJsonElement(wire(original.projection.snapshot.elements())), Json.parseToJsonElement(encoded))
        val changed = bindings() + (previewId(PreviewKind.Label, "rules") to PreviewContent.Label("external message credential payload"))
        val scene = assertIs<PreviewInterchangeResult.Success>(importPreviewGraphJson(encoded, changed, syntheticGeometry)).projection
        assertEquals(original.projection.snapshot.elements(), scene.snapshot.elements())
        assertEquals(original.projection.nodes, scene.nodes)
        assertEquals("external message credential payload", scene.edges.single { it.id == "rules" }.label)
        val document = Json.parseToJsonElement(encoded).jsonObject
        assertEquals(setOf("version", "elements"), document.keys)
        document.getValue("elements").jsonArray.forEach { assertEquals(setOf("id", "refs"), it.jsonObject.keys) }
        for (excluded in listOf("Vorgaben", "Freigabe", "position", "geometry", "payload", "credentials", "message", "layout", "schema"))
            assertFalse(encoded.contains(excluded))
        val moved = syntheticGeometry.mapValues { (_, point) -> point + androidx.compose.ui.geometry.Offset(1f, 2f) }
        val other = assertIs<PreviewInterchangeResult.Success>(importPreviewGraphJson(encoded, changed, moved)).projection
        assertEquals(scene.snapshot, other.snapshot)
        assertNotEquals(scene.nodes, other.nodes)
    }

    @Test fun changedWireDirectionIsNotReconstructedFromFixtureOrBindings() {
        val rows = accepted().projection.snapshot.elements().map {
            if (it.id == previewId(PreviewKind.Edge, "rules")) it.copy(refs = it.refs.reversed()) else it
        }
        val scene = imported(wire(rows))
        assertEquals(rows, scene.snapshot.elements())
        assertEquals(listOf("review", "manifest"), scene.edges.single { it.id == "rules" }.let { listOf(it.from, it.to) })
    }

    @Test fun malformedVersionAndStructureFailBeforeHostOrBindings() {
        val rows = accepted().projection.snapshot.elements()
        var calls = 0
        val policy: SnapshotPolicy<String> = { calls++; error("must not run") }
        for (input in listOf("{", wire(rows, 2), wire(rows + rows.first()), wire(rows.mapIndexed { i, row ->
            if (i == 0) row.copy(refs = listOf("missing")) else row
        }))) assertIs<PreviewInterchangeResult.DocumentFailure>(importPreviewGraphJson(input, emptyMap(), emptyMap(), policy))
        assertEquals(0, calls)
        assertEquals(GraphJsonProblem.MalformedDocument, assertIs<PreviewInterchangeResult.DocumentFailure>(importPreviewGraphJson("{", bindings(), syntheticGeometry)).problem)
        assertEquals(GraphJsonProblem.UnsupportedVersion(2), assertIs<PreviewInterchangeResult.DocumentFailure>(importPreviewGraphJson(wire(rows, 2), bindings(), syntheticGeometry)).problem)
    }

    @Test fun mandatoryKeysScopeAndOwnerCannotBeBypassedAndHostRunsBeforeBinding() {
        val rows = accepted().projection.snapshot.elements()
        var calls = 0
        val policy: SnapshotPolicy<String> = { calls++; GraphDecision.Accepted }
        val invalids = listOf(
            rows + Element("bad-key"),
            rows + Element(PreviewKey("foreign", PreviewKind.Node, "other").encoded()),
            rows.map { if (it.id == previewId(PreviewKind.Label, "rules")) it.copy(refs = listOf(previewId(PreviewKind.Node, "owner"))) else it }
        )
        invalids.forEach { assertIs<PreviewInterchangeResult.ProjectionFailure>(importPreviewGraphJson(wire(it), emptyMap(), emptyMap(), policy)) }
        assertEquals(0, calls)
        val result = assertIs<PreviewInterchangeResult.ProjectionFailure>(importPreviewGraphJson(wire(rows), emptyMap(), emptyMap()) { calls++; GraphDecision.Rejected("current host") })
        assertEquals(PreviewCandidate.Rejected("current host"), result.candidate)
        assertEquals(1, calls)
    }

    @Test fun fullIdentityBindingsRejectUnknownMissingAndWrongKind() {
        val encoded = accepted().encodePreviewGraphJson()
        val id = previewId(PreviewKind.Node, "owner")
        assertEquals(PreviewBindingFailure.Missing(id), assertIs<PreviewInterchangeResult.BindingFailure>(importPreviewGraphJson(encoded, bindings() - id, syntheticGeometry)).problem)
        assertEquals(PreviewBindingFailure.WrongKind(id, PreviewKind.Node), assertIs<PreviewInterchangeResult.BindingFailure>(importPreviewGraphJson(encoded, bindings() + (id to PreviewContent.Label("wrong")), syntheticGeometry)).problem)
        val foreign = PreviewKey("another", PreviewKind.Node, "owner").encoded()
        assertEquals(PreviewBindingFailure.Unknown(foreign), assertIs<PreviewInterchangeResult.BindingFailure>(importPreviewGraphJson(encoded, bindings() + (foreign to PreviewContent.Label("foreign")), syntheticGeometry)).problem)
    }

    @Test fun orderRepeatedEndpointsAndParallelEdgesRemainWireFacts() {
        val rows = accepted().projection.snapshot.elements().reversed().map {
            if (it.id == previewId(PreviewKind.Edge, "rules"))
                it.copy(refs = listOf(previewId(PreviewKind.Node, "owner"), previewId(PreviewKind.Node, "impl1")))
            else if (it.id == previewId(PreviewKind.Edge, "approval2"))
                it.copy(refs = listOf(previewId(PreviewKind.Node, "owner"), previewId(PreviewKind.Node, "owner")))
            else it
        }
        var calls = 0
        val result = assertIs<PreviewInterchangeResult.Success>(importPreviewGraphJson(wire(rows), bindings(), syntheticGeometry) {
            calls++
            assertEquals(rows, it.elements())
            GraphDecision.Accepted
        }).projection
        assertEquals(1, calls)
        assertEquals(rows, result.snapshot.elements())
        assertEquals(listOf("owner", "owner"), result.edges.single { it.id == "approval2" }.let { listOf(it.from, it.to) })
        assertEquals(result.edges.single { it.id == "approval1" }.let { it.from to it.to }, result.edges.single { it.id == "rules" }.let { it.from to it.to })
        assertEquals(rows.filter { PreviewKey.decode(it.id).kind == PreviewKind.Edge }.map { PreviewKey.decode(it.id).local }, result.edges.map { it.id })
    }

    @Test fun foreignHomogeneousGraphRequiresItsOwnFullIdentityBindings() {
        fun scoped(id: String) = PreviewKey.decode(id).copy(graph = "external:图").encoded()
        val rows = accepted().projection.snapshot.elements().map { it.copy(id = scoped(it.id), refs = it.refs.map(::scoped)) }
        val encoded = wire(rows)
        assertIs<PreviewInterchangeResult.BindingFailure>(importPreviewGraphJson(encoded, bindings(), syntheticGeometry))
        val scene = imported(encoded, bindings().mapKeys { scoped(it.key) })
        assertEquals(rows, scene.snapshot.elements())
        assertEquals(GraphTarget.Edge("rules"), scene.labelTarget("rules"))
    }

    @Test fun currentHostPolicyIsReevaluatedAndMissingGeometryIsSeparate() {
        val encoded = accepted().encodePreviewGraphJson()
        assertIs<PreviewInterchangeResult.Success>(importPreviewGraphJson(encoded, bindings(), syntheticGeometry) { GraphDecision.Accepted })
        assertEquals(PreviewCandidate.Rejected("revoked"), assertIs<PreviewInterchangeResult.ProjectionFailure>(
            importPreviewGraphJson(encoded, bindings(), syntheticGeometry) { GraphDecision.Rejected("revoked") }
        ).candidate)
        val failure = assertIs<PreviewInterchangeResult.ProjectionFailure>(importPreviewGraphJson(encoded, bindings(), emptyMap()))
        assertIs<PreviewCandidate.Unavailable>(failure.candidate)
        val previous = accepted().projection
        assertSame(previous, retainPreview(previous, failure.candidate))
    }

    @Test fun policyExceptionsAndCancellationPropagateUnchanged() {
        val encoded = accepted().encodePreviewGraphJson()
        val exception = IllegalStateException("host")
        assertSame(exception, assertFailsWith<IllegalStateException> { importPreviewGraphJson(encoded, bindings(), syntheticGeometry) { throw exception } })
        val cancelled = CancellationException("cancelled")
        assertSame(cancelled, assertFailsWith<CancellationException> { importPreviewGraphJson(encoded, bindings(), syntheticGeometry) { throw cancelled } })
    }
}
