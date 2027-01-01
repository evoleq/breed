package org.evoleq.breed.lab.ui

import org.evoleq.breed.core.*
import org.evoleq.breed.lab.*
import org.evoleq.breed.runner.Snapshot
import kotlin.test.*

class MissionGraphContractTest {
    private val human = Participant("owner", Role.HUMAN)
    private val reviewer = Participant("reviewer", Role.REVIEWER)
    private val genesis = Cooperation.start("mission", listOf(human, reviewer, Participant("implementor", Role.IMPLEMENTOR)))
    private val selected = MissionGraphSelection("local", "source", "mission", 2, 10)
    private val acquired = ReplayAcquisition("local", "source", "mission", "capture", 1, 0)
    private val origin = ReplayRevision(0, genesis.phase, null, null, emptyList(), emptyList(), null)
    // Small immutable fixture follows ReplayFrameProjectionTest, with state revision matching Latest.
    private fun replay(revision: Int = 2): ReplayProjection {
        val transfer = ReplayTransfer(Role.REVIEWER, Role.HUMAN, TransferKind.INFORMATION)
        val frames = (1..revision).map { i -> origin.copy(revision = i.toLong(),
            event = Event("mission", "ask-$i", i - 1L, reviewer, Command.Ask("Question $i")),
            transfers = listOf(transfer)) }
        return ReplayProjection(genesis.participants, listOf(origin) + frames,
            Snapshot(genesis.copy(revision = revision.toLong())))
    }
    private fun failure(reason: MissionGraphFailure, replay: ReplayProjection = replay(),
                        acquisition: ReplayAcquisition = acquired) {
        assertEquals(MissionGraphResult.Unavailable(reason), missionGraph(selected, acquisition, replay))
    }
    @Test fun matchingLatestPublishesOnePairWithOrderedEvidenceAndMembershipCheckedLabels() {
        val ready = assertIs<MissionGraphResult.Ready>(missionGraph(selected, acquired, replay()))
        val pair = ready.publication.pair
        assertEquals(selected, ready.selection)
        assertEquals(2L, pair.key.revision)
        assertEquals(acquired, pair.key.acquisition)
        val edge = pair.projection.edges.single()
        val scope = PreviewKey.decode(pair.projection.snapshot.elements().first().id).graph
        val inspection = assertIs<ReplayInspection.Present>(inspectReplayTarget(pair, PreviewKey(scope, PreviewKind.Label, edge.id)))
        assertEquals(listOf("ask-1", "ask-2"), inspection.events.map { it.event?.id })
        assertEquals(ReplayInspection.Absent, inspectReplayTarget(pair, PreviewKey("foreign", PreviewKind.Label, edge.id)))
    }
    @Test fun originOnlyIsValidAndAcquisitionDoesNotDetermineRevisionEquivalence() {
        val first = assertIs<MissionGraphResult.Ready>(missionGraph(selected.copy(cardRevision = 0), acquired, replay(0)))
        assertTrue(first.publication.pair.projection.edges.isEmpty())
        val next = assertIs<MissionGraphResult.Ready>(missionGraph(selected.copy(cardRevision = 0), acquired.copy(captureId = "new", request = 2), replay(0)))
        assertEquals(first.publication.pair.key.revision, next.publication.pair.key.revision)
        assertNotEquals(first.publication.pair.key.acquisition, next.publication.pair.key.acquisition)
    }
    @Test fun bothRevisionDirectionsConflictWithoutPublishingAnyPair() {
        for (card in listOf(1L, 3L)) {
            val selection = selected.copy(cardRevision = card)
            assertEquals(MissionGraphResult.Conflict(selection, 2), missionGraph(selection, acquired, replay()))
        }
    }
    @Test fun conflictSurvivesReopenUntilNewSuccessfulCatalogObservation() {
        val old = selected.copy(cardRevision = 1)
        val conflict = assertIs<MissionGraphResult.Conflict>(missionGraph(old, acquired, replay()))
        assertEquals(MissionGraphResult.Unavailable(MissionGraphFailure.CatalogRefreshRequired),
            missionGraph(selected, acquired.copy(captureId = "retry"), replay(), conflict))
        assertIs<MissionGraphResult.Ready>(missionGraph(selected.copy(catalogObservation = 11), acquired, replay(), conflict))
    }
    @Test fun missingMalformedAndStateInconsistentFramesFailBeforePrefixAccess() {
        failure(MissionGraphFailure.MissingFrame, replay().copy(revisions = emptyList()))
        failure(MissionGraphFailure.InvalidFrame, replay().let { it.copy(revisions = listOf(origin, origin.copy(revision = -1))) })
        failure(MissionGraphFailure.InvalidFrame, replay().let { it.copy(revisions = listOf(origin.copy(revision = 8)) + it.revisions.drop(1)) })
        failure(MissionGraphFailure.StateRevisionMismatch, replay().copy(snapshot = Snapshot(genesis)))
    }
    @Test fun sourceAndMissionBindingAndInvalidCardAreExplicitFailures() {
        failure(MissionGraphFailure.SourceMismatch, acquisition = acquired.copy(sourceId = "other"))
        failure(MissionGraphFailure.SourceMismatch, acquisition = acquired.copy(sourceNamespace = "external"))
        failure(MissionGraphFailure.MissionMismatch, acquisition = acquired.copy(mission = "other"))
        failure(MissionGraphFailure.MissionMismatch, replay().copy(snapshot = Snapshot(genesis.copy(mission = "other"))))
        assertEquals(MissionGraphResult.Unavailable(MissionGraphFailure.InvalidCardRevision),
            missionGraph(selected.copy(cardRevision = -1), acquired, replay()))
    }
}
