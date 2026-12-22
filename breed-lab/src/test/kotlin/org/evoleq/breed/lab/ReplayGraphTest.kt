package org.evoleq.breed.lab

import org.evoleq.breed.core.Command
import org.evoleq.breed.core.Cooperation
import org.evoleq.breed.core.Event
import org.evoleq.breed.core.Participant
import org.evoleq.breed.core.Role
import org.evoleq.breed.runner.Snapshot
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlin.test.assertTrue

class ReplayGraphTest {
    private val human = Participant("result", Role.HUMAN)
    private val reviewer = Participant("unknown", Role.REVIEWER)
    private val implementor = Participant("isolated", Role.IMPLEMENTOR)
    private val humanNode = GraphEndpoint.Role(human.id)
    private val reviewerNode = GraphEndpoint.Role(reviewer.id)
    private val implementorNode = GraphEndpoint.Role(implementor.id)

    @Test fun resultAndUnknownHaveSeparateEndpointsAndEvidence() {
        val replay = replay(
            "missing-destination" to ReplayTransfer(Role.HUMAN, null, TransferKind.INFORMATION),
            "missing-participant" to ReplayTransfer(Role.HUMAN, Role.VERIFIER, TransferKind.INFORMATION),
            "terminal" to ReplayTransfer(Role.HUMAN, null, TransferKind.RESULT)
        )
        val graph = replay.graphThrough(3)

        assertEquals(
            listOf(
                GraphEdgeId(humanNode, GraphEndpoint.Unknown, TransferKind.INFORMATION),
                GraphEdgeId(humanNode, GraphEndpoint.Result, TransferKind.RESULT)
            ),
            graph.edges.map { it.id }
        )
        assertEquals(listOf(listOf("missing-destination", "missing-participant"), listOf("terminal")),
            graph.edges.map { it.eventIds })
        assertEquals(5, graph.nodes.map { it.id }.toSet().size)
        assertTrue(graph.nodes.any { it.id == humanNode })
    }

    @Test fun labelsDoNotDefineIdentityAndDirectedEdgesKeepOrderedPrefixEvidence() {
        val forward = ReplayTransfer(Role.HUMAN, Role.REVIEWER, TransferKind.INFORMATION)
        val replay = replay(
            "z-first" to forward,
            "a-reverse" to ReplayTransfer(Role.REVIEWER, Role.HUMAN, TransferKind.INFORMATION),
            "m-repeat" to forward,
            "b-parallel" to forward.copy(kind = TransferKind.APPROVAL),
            "c-loop" to ReplayTransfer(Role.HUMAN, Role.HUMAN, TransferKind.INFORMATION),
            "later" to forward
        )
        val shared = "Result"
        val labels = mapOf<GraphEndpoint, String>(humanNode to shared, reviewerNode to shared)
        val original = replay.graphThrough(5, labels)
        val longLabel = "Renamed reviewer ".repeat(30)
        val renamed = replay.graphThrough(5, labels + (reviewerNode to longLabel))

        assertEquals(listOf(shared, shared),
            listOf(humanNode, reviewerNode).map { id -> original.nodes.single { it.id == id }.label })
        assertEquals(longLabel, renamed.nodes.single { it.id == reviewerNode }.label)
        assertEquals(original.nodes.map { it.id }, renamed.nodes.map { it.id })
        assertEquals(original.edges.map { it.id }, renamed.edges.map { it.id })
        assertEquals(
            listOf(
                GraphEdgeId(humanNode, reviewerNode, TransferKind.INFORMATION),
                GraphEdgeId(reviewerNode, humanNode, TransferKind.INFORMATION),
                GraphEdgeId(humanNode, reviewerNode, TransferKind.APPROVAL),
                GraphEdgeId(humanNode, humanNode, TransferKind.INFORMATION)
            ),
            original.edges.map { it.id }
        )
        assertEquals(listOf(listOf("z-first", "m-repeat"), listOf("a-reverse"),
            listOf("b-parallel"), listOf("c-loop")), original.edges.map { it.eventIds })
        assertEquals(original.edges.map { it.eventIds }, renamed.edges.map { it.eventIds })
        assertTrue(original.nodes.any { it.id == implementorNode })
        assertTrue(original.edges.none { it.id.from == implementorNode || it.id.to == implementorNode })
        val latest = replay.graphThrough(6, labels)
        assertEquals(original.edges.first().id, latest.edges.first().id)
        assertEquals(listOf("z-first", "m-repeat", "later"), latest.edges.first().eventIds)
        assertEquals(original, replay.graphThrough(5, labels))
    }

    @Test fun originHasNoEdgesAndOutOfRangeRevisionsAreRejected() {
        val empty = replay()
        assertTrue(empty.graphThrough(0).edges.isEmpty())
        assertFailsWith<IllegalArgumentException> { empty.graphThrough(-1) }
        assertFailsWith<IllegalArgumentException> { empty.graphThrough(1) }
    }

    // Exercise the graph over compact observations after capture, including incomplete endpoint evidence.
    private fun replay(vararg evidence: Pair<String, ReplayTransfer>): ReplayProjection {
        val genesis = Cooperation.start("graph", listOf(human, reviewer, implementor))
        val origin = ReplayRevision(0, genesis.phase, null, null, emptyList(), emptyList(), null)
        val frames = evidence.mapIndexed { index, (id, transfer) ->
            val actor = genesis.participants.getValue(transfer.from)
            val event = Event("graph", id, index.toLong(), actor, Command.Ask("Synthetic graph evidence"))
            origin.copy(revision = index + 1L, event = event, transfers = listOf(transfer))
        }
        return ReplayProjection(genesis.participants, listOf(origin) + frames, Snapshot(genesis))
    }
}
