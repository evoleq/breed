package org.evoleq.breed.lab.ui

import evoleq.toolkit.graph.*
import evoleq.toolkit.graph.json.*
import evoleq.toolkit.types.Option
import kotlinx.serialization.json.Json
import kotlin.test.*

/** Generic published consumer evidence; PreviewContent deliberately remains non-null. */
class NullablePublishedPayloadTest {
    @Test fun presentNullAbsentAndNonNullSurviveExplicitStructuralRebinding() {
        val rows = listOf(Element("present-null"), Element("absent"), Element("control"))
        val snapshot = assertIs<ValidatedGraphResult.Success>(
            createValidatedSnapshot(rows, { GraphDecision.Accepted })
        ).value
        val bindings: Map<String, String?> = mapOf("present-null" to null, "control" to "visible")
        assertTrue(bindings.containsKey("present-null"))
        assertFalse(bindings.containsKey("absent"))
        fun attach(structure: Snapshot, values: Map<String, String?>) =
            assertIs<GraphResult.Success<PayloadSnapshot<String?>>>(structure.withPayloads(values)).value
        val attached = attach(snapshot, bindings)
        assertTrue(attached.payloads().containsKey("present-null"))
        assertFalse(attached.payloads().containsKey("absent"))
        assertEquals(listOf(Option.Some<String?>(null), Option.None, Option.Some<String?>("visible")),
            attached.elements().map { it.value })
        val wire = snapshot.encodeGraphJson()
        assertEquals(Json.parseToJsonElement("""{"version":1,"elements":[{"id":"present-null","refs":[]},{"id":"absent","refs":[]},{"id":"control","refs":[]}]}"""),
            Json.parseToJsonElement(wire))
        val decoded = assertIs<ValidatedGraphJsonResult.Success>(
            decodeValidatedGraphJson(wire, { GraphDecision.Accepted })
        ).value
        assertEquals(rows, decoded.elements())
        assertTrue(attach(decoded, emptyMap()).elements().all { it.value == Option.None })
        assertEquals(attached.elements(), attach(decoded, bindings).elements())
    }
}
