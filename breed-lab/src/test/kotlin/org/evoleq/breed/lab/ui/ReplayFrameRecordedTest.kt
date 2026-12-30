package org.evoleq.breed.lab.ui

import androidx.compose.ui.geometry.Offset
import org.evoleq.breed.core.*
import org.evoleq.breed.lab.*
import org.evoleq.breed.runner.*
import java.nio.file.Files
import kotlin.test.*

class ReplayFrameRecordedTest {
    private val human = Participant("owner", Role.HUMAN)
    private val reviewer = Participant("reviewer", Role.REVIEWER)
    private val genesis = Cooperation.start("recorded", listOf(human, reviewer,
        Participant("implementor", Role.IMPLEMENTOR)), turnLimit = 64)
    private val acquisition = ReplayAcquisition("local", "synthetic", "recorded", "capture", 1, 1)
    private fun recorded(snapshot: Snapshot): ReplayProjection {
        val folder = Files.createTempDirectory("breed-frame-recorded")
        try {
            FileMissionStore(folder, genesis).transact { Update(snapshot, Unit) }
            return Files.newInputStream(folder.resolve("mission.bin")).use { projectReplay(it, genesis) }
        } finally {
            Files.walk(folder).use { paths -> paths.sorted(Comparator.reverseOrder()).forEach { Files.deleteIfExists(it) } }
        }
    }
    private fun project(replay: ReplayProjection, selection: ReplaySelection = ReplaySelection.Latest): ReplayFrameResult {
        val resolved = assertIs<ReplayFrameResolution.Resolved>(resolveReplayFrame(replay, selection, acquisition))
        val geometry = replay.graphThrough(0).nodes.mapIndexed { i, node -> node.id to Offset(i * 400f, 0f) }.toMap()
        return projectReplayFrame(resolved, geometry)
    }
    @Test fun recordedQuestionPrefixExcludesLaterAnswerAndPreservesChronology() {
        var state = genesis
        fun accept(id: String, actor: Participant, command: Command) {
            state = assertIs<Transition.Applied>(evolve(state, Event("recorded", id, state.revision, actor, command))).state
        }
        repeat(28) { i ->
            accept("ask-$i", reviewer, Command.Ask("Question $i"))
            accept("answer-$i", human, Command.Resolve("Answer $i"))
        }
        val question = "Which observations justify this decision? ".repeat(100)
        accept("long-question", reviewer, Command.Ask(question))
        val independentPrefix = recorded(Snapshot(state))
        accept("later-answer", human, Command.Resolve("Later evidence"))
        val replay = recorded(Snapshot(state))
        val prefix = assertIs<ReplayFrameResult.Accepted>(project(replay, ReplaySelection.AcceptedEvent("long-question")))
        val independent = assertIs<ReplayFrameResult.Accepted>(project(independentPrefix))
        assertEquals(57L, prefix.key.revision)
        assertEquals(question, prefix.evidence.frame.question?.text)
        assertEquals(independent.evidence.copy(effects = null), prefix.evidence)
        assertNull(prefix.evidence.effects) // historical dispatch facts remain unknown
        assertFalse(prefix.evidence.timeline.any { it.event?.id == "later-answer" })
        val edge = prefix.projection.edges.single { it.label.startsWith("REVIEWER") }
        val scope = PreviewKey.decode(prefix.projection.snapshot.elements().first().id).graph
        val inspection = assertIs<ReplayInspection.Present>(inspectReplayTarget(prefix, PreviewKey(scope, PreviewKind.Label, edge.id)))
        assertEquals((0..27).map { "ask-$it" } + "long-question", inspection.events.map { it.event?.id })
        val latest = assertIs<ReplayFrameResult.Accepted>(project(replay))
        assertEquals(58L, latest.key.revision)
        assertNull(latest.evidence.frame.question)
    }
    @Test fun recordedTerminalAndMissingCurrentParticipantRemainDistinct() {
        val stop = Event("recorded", "stop", 0, human, Command.Stop("Operator stop"))
        val halted = assertIs<Transition.Applied>(evolve(genesis, stop)).state
        val terminal = assertIs<ReplayFrameResult.Accepted>(project(recorded(Snapshot(halted))))
        assertEquals(GraphEndpoint.Result, terminal.evidence.current)
        assertEquals("Operator stop", terminal.evidence.frame.terminalReason)
        assertEquals(listOf("stop"), terminal.evidence.graph.edges.single().eventIds)
        val replay = recorded(Snapshot(genesis)).let { it.copy(participants = it.participants - Role.REVIEWER) }
        val missing = assertIs<ReplayFrameResult.Accepted>(project(replay))
        assertEquals(GraphEndpoint.Unknown, missing.evidence.current)
        assertTrue(missing.projection.nodes.single { it.title == "Unknown" }.status == "Current")
        assertTrue(missing.projection.nodes.single { it.title == "Result" }.status != "Current")
    }
    @Test fun currentEffectsPreserveStartedAndUncertainWithoutInventingHistory() {
        for (outcome in listOf(DispatchOutcome.STARTED, DispatchOutcome.UNCERTAIN)) {
            val claim = Claim("dispatch", 0, reviewer, "synthetic-runner")
            val attempt = UsageRecord(claim.id, 0, reviewer.role, claim.runnerId, outcome)
            val pair = assertIs<ReplayFrameResult.Accepted>(project(recorded(Snapshot(genesis, claim, listOf(attempt)))))
            assertEquals(claim, pair.evidence.effects?.claim)
            assertEquals(attempt, pair.evidence.effects?.attempt)
            assertEquals(UsageCoverage.UNKNOWN, pair.evidence.effects?.attempt?.report?.coverage)
        }
    }
    @Test fun parallelReverseAndLoopAggregatesKeepTheirOwnLabels() {
        val origin = ReplayRevision(0, genesis.phase, null, null, emptyList(), emptyList(), null)
        val transfers = listOf(
            ReplayTransfer(Role.REVIEWER, Role.HUMAN, TransferKind.INFORMATION),
            ReplayTransfer(Role.REVIEWER, Role.HUMAN, TransferKind.HANDOFF),
            ReplayTransfer(Role.HUMAN, Role.REVIEWER, TransferKind.INFORMATION),
            ReplayTransfer(Role.REVIEWER, Role.REVIEWER, TransferKind.INFORMATION))
        val frames = transfers.mapIndexed { i, transfer -> origin.copy(revision = i + 1L,
            event = Event("recorded", "observed-$i", i.toLong(), reviewer, Command.Ask("Observation $i")),
            transfers = listOf(transfer, transfer)) }
        val pair = assertIs<ReplayFrameResult.Accepted>(project(ReplayProjection(genesis.participants,
            listOf(origin) + frames, Snapshot(genesis))))
        assertEquals(4, pair.projection.edges.map { it.id }.toSet().size)
        val scope = PreviewKey.decode(pair.projection.snapshot.elements().first().id).graph
        pair.projection.edges.forEachIndexed { i, edge ->
            val read = assertIs<ReplayInspection.Present>(inspectReplayTarget(pair, PreviewKey(scope, PreviewKind.Label, edge.id)))
            assertEquals(GraphTarget.Edge(edge.id), read.target)
            assertEquals(listOf("observed-$i"), read.events.map { it.event?.id })
        }
    }
    @Test fun malformedFrameAndSourceReturnTypedFailureAndForeignEvidenceIsAbsent() {
        val replay = recorded(Snapshot(genesis))
        val geometry = replay.graphThrough(0).nodes.associate { it.id to Offset.Zero }
        assertIs<ReplayFrameResult.Unavailable>(projectReplayFrame(ReplayFrameResolution.Resolved(replay,
            ReplayPosition.Frame(-1), acquisition), geometry))
        assertIs<ReplayFrameResult.Unavailable>(projectReplayFrame(ReplayFrameResolution.Resolved(replay,
            ReplayPosition.Frame(0), acquisition.copy(mission = "foreign")), geometry))
        val malformed = replay.copy(revisions = replay.revisions.map { it.copy(revision = -1) })
        assertIs<ReplayFrameResult.Unavailable>(projectReplayFrame(ReplayFrameResolution.Resolved(malformed,
            ReplayPosition.Frame(0), acquisition), geometry))
        val pair = assertIs<ReplayFrameResult.Accepted>(project(replay))
        assertEquals(ReplayInspection.Absent, inspectReplayTarget(pair, PreviewKey("foreign", PreviewKind.Label, "missing")))
    }
}
