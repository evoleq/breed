package org.evoleq.breed.lab

import evoleq.toolkit.graph.Element
import evoleq.toolkit.graph.GraphDecision
import evoleq.toolkit.graph.GraphResult
import evoleq.toolkit.graph.PayloadSnapshot
import evoleq.toolkit.graph.SnapshotPolicy
import evoleq.toolkit.graph.ValidatedGraphResult
import evoleq.toolkit.graph.createValidatedSnapshot
import evoleq.toolkit.graph.withPayloads
import evoleq.toolkit.graph.json.ValidatedGraphJsonResult
import evoleq.toolkit.graph.json.decodeValidatedGraphJson
import evoleq.toolkit.graph.json.encodeGraphJson
import evoleq.toolkit.types.Option
import kotlinx.serialization.json.Json
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertIs
import kotlin.test.assertTrue

/** Published API proof only; this fixture has no preview or execution capabilities. */
class PublishedGraphConsumerTest {
    private enum class Role { Node, Edge, Label }
    private data class InvalidLabelOwner(val label: String, val owner: String?)

    private val rows = listOf(
        Element("manifest"),
        Element("review"),
        Element("rules", listOf("manifest", "review")),
        Element("rules-label", listOf("rules"))
    )
    private val roles = mapOf(
        "manifest" to Role.Node, "review" to Role.Node,
        "rules" to Role.Edge, "rules-label" to Role.Label
    )
    private val labelOwnersAreEdges: SnapshotPolicy<InvalidLabelOwner> = { snapshot ->
        val invalid = snapshot.elements().firstOrNull { row ->
            roles[row.id] == Role.Label && roles[row.refs.singleOrNull()] != Role.Edge
        }
        if (invalid == null) GraphDecision.Accepted
        else GraphDecision.Rejected(InvalidLabelOwner(invalid.id, invalid.refs.singleOrNull()))
    }

    @Test fun orderedDirectedStructureRoundTripsWithCurrentHostValidationAndExplicitRebinding() {
        val snapshot = assertIs<ValidatedGraphResult.Success>(
            createValidatedSnapshot(rows, labelOwnersAreEdges)
        ).value
        val payloads = mapOf("rules-label" to "Vorgaben")
        val attached = assertIs<GraphResult.Success<PayloadSnapshot<String>>>(
            snapshot.withPayloads(payloads)
        ).value
        assertEquals(rows, attached.snapshot.elements())
        assertEquals(listOf("manifest", "review"), attached.snapshot["rules"])
        assertEquals(Option.Some("Vorgaben"), attached.elements().last().value)

        val wire = attached.snapshot.encodeGraphJson()
        // Exact vocabulary excludes payloads, roles and layout data; array order is significant.
        assertEquals(
            Json.parseToJsonElement("""{"version":1,"elements":[
                {"id":"manifest","refs":[]},
                {"id":"review","refs":[]},
                {"id":"rules","refs":["manifest","review"]},
                {"id":"rules-label","refs":["rules"]}
            ]}"""),
            Json.parseToJsonElement(wire)
        )
        val decoded = assertIs<ValidatedGraphJsonResult.Success>(
            decodeValidatedGraphJson(wire, labelOwnersAreEdges)
        ).value
        assertEquals(rows, decoded.elements())
        val withoutPayloads = assertIs<GraphResult.Success<PayloadSnapshot<String>>>(
            decoded.withPayloads(emptyMap<String, String>())
        ).value
        assertTrue(withoutPayloads.elements().all { it.value == Option.None })
        val rebound = assertIs<GraphResult.Success<PayloadSnapshot<String>>>(
            decoded.withPayloads(payloads)
        ).value
        assertEquals(attached.elements(), rebound.elements())
    }

    @Test fun existingNodeIsStructurallyValidButRejectedAsLabelOwner() {
        val invalid = rows.map { row ->
            if (row.id == "rules-label") row.copy(refs = listOf("manifest")) else row
        }
        assertEquals(
            ValidatedGraphResult.Rejected(InvalidLabelOwner("rules-label", "manifest")),
            createValidatedSnapshot(invalid, labelOwnersAreEdges)
        )
    }
}
