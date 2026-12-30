package org.evoleq.breed.lab.ui

import androidx.compose.ui.geometry.Offset
import org.evoleq.breed.core.*
import org.evoleq.breed.lab.*
import org.evoleq.breed.runner.Snapshot
import kotlin.test.*

class ReplayFrameProjectionTest {
    private val human = Participant("result:4:node", Role.HUMAN)
    private val reviewer = Participant("unknown", Role.REVIEWER)
    private val acquisition = ReplayAcquisition("local", "synthetic", "frame", "capture-1", 7, 9)
    private val h = GraphEndpoint.Role(human.id)
    private fun replay(): ReplayProjection {
        val genesis = Cooperation.start("frame", listOf(human, reviewer, Participant("implementor", Role.IMPLEMENTOR)))
        val origin = ReplayRevision(0, genesis.phase, null, null, emptyList(), emptyList(), null)
        val forward = ReplayTransfer(Role.HUMAN, Role.REVIEWER, TransferKind.INFORMATION)
        val frames = listOf(
            listOf(forward, forward),
            emptyList(), // actor-only evidence must appear when inspecting this node
            listOf(forward),
            listOf(forward.copy(to = null, kind = TransferKind.RESULT))
        ).mapIndexed { i, transfers -> origin.copy(revision = i + 1L,
            event = Event("frame", "event-${i + 1}", i.toLong(), human, Command.Ask("message-${i + 1}")),
            transfers = transfers, terminalReason = if (i == 3) "future reason" else null) }
        return ReplayProjection(genesis.participants, listOf(origin) + frames, Snapshot(genesis))
    }
    private fun geometry(replay: ReplayProjection) = replay.graphThrough(0).nodes.mapIndexed { i, node ->
        node.id to Offset(i * 400f, 20f)
    }.toMap()
    private fun accepted(replay: ReplayProjection, index: Int, moved: Boolean = false): ReplayFrameResult.Accepted {
        val points = geometry(replay).mapValues { (_, p) -> if (moved) p + Offset(10f, 30f) else p }
        return assertIs<ReplayFrameResult.Accepted>(projectReplayFrame(
            ReplayFrameResolution.Resolved(replay, ReplayPosition.Frame(index), acquisition), points))
    }
    @Test fun prefixPairOwnsOnlyObservedCountsMessagesAndInspection() {
        val replay = replay()
        val pair = accepted(replay, 3)
        assertEquals(3L, pair.key.revision)
        assertEquals(listOf("event-1", "event-3"), pair.evidence.graph.edges.single().eventIds)
        assertNull(pair.evidence.effects)
        assertNull(pair.evidence.frame.terminalReason)
        assertEquals(listOf(null, "event-1", "event-2", "event-3"), pair.evidence.timeline.map { it.event?.id })
        val edge = pair.projection.edges.single()
        assertFalse(edge.pending)
        assertTrue(edge.label.contains("2"))
        assertFalse(pair.toString().contains("message-4"))
        assertFalse(pair.toString().contains("future reason"))
        val edgeRead = assertIs<ReplayInspection.Present>(inspectReplayTarget(pair, GraphTarget.Edge(edge.id)))
        assertEquals(listOf("event-1", "event-3"), edgeRead.events.map { it.event?.id })
        val node = pair.projection.nodes.single { it.title.contains(human.id) }
        val nodeRead = assertIs<ReplayInspection.Present>(inspectReplayTarget(pair, GraphTarget.Node(node.id)))
        assertEquals(listOf("event-1", "event-2", "event-3"), nodeRead.events.map { it.event?.id })
        assertEquals(ReplayInspection.Absent, inspectReplayTarget(pair, GraphTarget.Edge("missing")))
        assertEquals(ReplayInspection.Absent, inspectReplayTarget(pair, GraphTarget.Group("missing")))
        val scope = PreviewKey.decode(pair.projection.snapshot.elements().first().id).graph
        assertEquals(edgeRead, inspectReplayTarget(pair, PreviewKey(scope, PreviewKind.Label, edge.id)))
        assertEquals(ReplayInspection.Absent, inspectReplayTarget(pair, PreviewKey("foreign", PreviewKind.Label, edge.id)))
    }
    @Test fun geometryAndRevisionDoNotChangeSemanticIdentityAndInvalidSelectionIsExplicit() {
        val replay = replay()
        val first = accepted(replay, 1)
        val later = accepted(replay, 3, true)
        assertEquals(first.projection.nodes.map { it.id }, later.projection.nodes.map { it.id })
        assertEquals(first.projection.edges.map { it.id }, later.projection.edges.map { it.id })
        assertEquals(accepted(replay, 3).evidence, later.evidence)
        assertEquals(5, later.projection.nodes.map { it.id }.toSet().size)
        val resolved = assertIs<ReplayFrameResolution.Resolved>(resolveReplayFrame(replay,
            ReplaySelection.AcceptedEvent("event-1"), acquisition))
        assertEquals(1L, assertIs<ReplayFrameResult.Accepted>(projectReplayFrame(resolved, geometry(replay))).key.revision)
        assertIs<ReplayFrameResolution.InvalidatedSelection>(resolveReplayFrame(replay,
            ReplaySelection.AcceptedEvent("removed"), acquisition))
        assertTrue(accepted(replay, 0).projection.edges.isEmpty())
    }
    @Test fun missingAndNonfiniteGeometryCannotProduceAcceptedPair() {
        val replay = replay()
        val resolved = ReplayFrameResolution.Resolved(replay, ReplayPosition.Frame(1), acquisition)
        assertFalse(projectReplayFrame(resolved, emptyMap()) is ReplayFrameResult.Accepted)
        assertFalse(projectReplayFrame(resolved, geometry(replay) + (h to Offset(Float.NaN, 0f))) is ReplayFrameResult.Accepted)
    }
}
