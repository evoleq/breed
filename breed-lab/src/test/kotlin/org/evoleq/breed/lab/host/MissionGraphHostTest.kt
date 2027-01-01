package org.evoleq.breed.lab.host

import org.evoleq.breed.core.*
import org.evoleq.breed.lab.*
import org.evoleq.breed.lab.ui.*
import org.evoleq.breed.runner.Snapshot
import java.nio.file.Path
import kotlin.test.*

class MissionGraphHostTest {
    @Test fun terminalRemovalWithoutDisposerCleansThroughProductionLifetimeQueue() {
        val f = Fixture()
        var detaches = 0
        var cleanups = 0
        val lifetime = ContentLifetime({ f.ui.addLast(it) }, { f.ui.addLast(it) },
            f.host::setActive, f.host::revokeDisposal) {
            detaches++
            cleanups++
            f.host.cleanupDisposed()
        }
        f.host.openAction(f.a)()
        f.work.removeFirst()() // capture completion is already queued before removal
        val loading = f.host.state
        val old = f.host.backAction()
        lifetime.removed() // no disposer follows
        assertFalse(f.host.isActive)
        assertEquals(loading, f.host.state)
        assertEquals(0, f.cancels)
        old(); f.host.setActive(true); f.host.openAction(f.b)()
        f.catalog.refresh() // revoked observer is inert while detach waits
        assertEquals(loading, f.host.state)
        while (f.ui.isNotEmpty()) f.ui.removeFirst()()
        assertEquals(1, f.cancels, "terminal removal must cancel pending capture without disposal")
        assertEquals(1, detaches, "terminal removal must detach listeners")
        assertEquals(MissionGraphState.Cards, f.host.state, "cleanup releases observed selection")
        lifetime.dispose(); lifetime.removed(); lifetime.dispose()
        while (f.ui.isNotEmpty()) f.ui.removeFirst()()
        assertEquals(1, cleanups, "later disposal must not duplicate owner cleanup")
        assertEquals(1, detaches)
        assertEquals(1, f.cancels)
        val replacement = Fixture()
        replacement.host.openAction(replacement.a)(); replacement.finish(); replacement.ready()
    }

    @Test fun removalQueryVetoReconcilesFreshAdmissionWithoutCleanup() {
        val f = Fixture()
        var cleanups = 0
        val lifetime = ContentLifetime({ f.ui.addLast(it) }, { f.ui.addLast(it) },
            f.host::setActive, f.host::revokeDisposal) { cleanups++; f.host.cleanupDisposed() }
        f.host.openAction(f.a)()
        val old = f.host.backAction()
        lifetime.removalQuery { f.host.setActive(!lifetime.disposed) }
        assertFalse(f.host.isActive)
        assertFalse(lifetime.disposed)
        assertEquals(0, f.cancels)
        f.ui.removeFirst()() // veto leaves valid selected content
        assertTrue(f.host.isActive)
        old(); assertIs<MissionGraphState.Loading>(f.host.state)
        f.finish(); f.ready()
        f.host.backAction()(); f.host.openAction(f.a)(); f.finish(); f.ready()
        assertEquals(0, cleanups)
    }

    @Test fun startupAndCardRefreshKeepCardsWithoutBack() {
        val f = Fixture()
        assertEquals(MissionGraphState.Cards, f.host.state, "initial factory refresh must keep cards")
        val oldOpen = f.host.openAction(f.a)
        f.catalog.refresh()
        assertEquals(MissionGraphState.Cards, f.host.state)
        oldOpen(); assertTrue(f.work.isEmpty())
        f.catalogWork.removeFirst()()
        assertEquals(MissionGraphState.Cards, f.host.state)
        f.failRead = true; f.reload()
        assertEquals(MissionGraphState.Cards, f.host.state)
        assertTrue(f.catalog.stale)
        f.host.openAction(f.a)(); assertTrue(f.work.isEmpty())
        f.failRead = false; f.reload()
        assertEquals(MissionGraphState.Cards, f.host.state)
        f.host.openAction(f.a)(); f.finish(); f.ready()
    }
    @Test fun cardApprovalReloadKeepsOutcomeVisibleWithoutBack() {
        val f = Fixture()
        val card = f.a.copy(approvalTarget = "plan")
        f.listing = listOf(card); f.reload()
        renderedMissionApproval(f.catalog, f.host)(card)
        assertEquals(MissionGraphState.Cards, f.host.state)
        f.catalogWork.removeFirst()()
        assertEquals(1, f.approvals)
        assertEquals(MissionGraphState.Cards, f.host.state)
        assertContains(f.catalog.message.orEmpty(), "unexpected")
    }
    @Test fun retainedRenderedApprovalCannotCrossGraphHideDisposeOrBack() {
        for (boundary in listOf("graph", "hide", "dispose", "back")) {
            val f = Fixture()
            val card = f.a.copy(approvalTarget = "plan")
            f.listing = listOf(card, f.b); f.reload()
            // Restore the candidate's cards explicitly only in this isolated R2 regression.
            f.host.backAction()()
            val old = renderedMissionApproval(f.catalog, f.host)
            when (boundary) {
                "graph", "back" -> { f.host.openAction(f.b)(); if (boundary == "back") f.host.backAction()() }
                "hide" -> f.host.setActive(false)
                "dispose" -> f.host.revokeDisposal()
            }
            old(card)
            assertTrue(f.catalogWork.isEmpty(), "retained approval crossed $boundary")
            assertEquals(0, f.approvals)
            if (boundary != "dispose") {
                f.host.setActive(true); f.host.backAction()()
                old(card); assertTrue(f.catalogWork.isEmpty())
                val fresh = renderedMissionApproval(f.catalog, f.host)
                fresh(card); fresh(card)
                assertEquals(1, f.catalogWork.size)
                f.catalogWork.removeFirst()()
                assertEquals(1, f.approvals)
                fresh(card); assertTrue(f.catalogWork.isEmpty())
            } else {
                f.host.cleanupDisposed()
                val recovery = Fixture()
                val eligible = recovery.a.copy(approvalTarget = "plan")
                recovery.listing = listOf(eligible); recovery.reload(); recovery.host.backAction()()
                renderedMissionApproval(recovery.catalog, recovery.host)(eligible)
                recovery.catalogWork.removeFirst()(); assertEquals(1, recovery.approvals)
            }
        }
    }
    @Test fun disposalRevokesImmediatelyButCleanupWaitsForOwnerQueue() {
        val f = Fixture()
        f.host.openAction(f.a)(); f.work.removeFirst()()
        val loading = f.host.state
        val old = f.host.backAction()
        f.host.revokeDisposal()
        assertFalse(f.host.isActive)
        assertEquals(loading, f.host.state, "revocation must not mutate owner presentation")
        assertEquals(0, f.cancels, "cancellation belongs to owner cleanup")
        old(); f.host.setActive(true); f.host.openAction(f.b)()
        assertEquals(loading, f.host.state)
        f.catalog.refresh() // listener iteration before queued detach must remain safe and inert
        assertEquals(loading, f.host.state)
        f.ui.addLast { f.host.cleanupDisposed() }
        f.ui.removeFirst()() // late capture completion
        assertEquals(loading, f.host.state)
        f.ui.removeFirst()()
        assertEquals(MissionGraphState.Cards, f.host.state)
        assertEquals(1, f.cancels)
        f.host.cleanupDisposed(); assertEquals(1, f.cancels)
        f.catalogWork.removeFirst()(); f.reload()
        assertEquals(MissionGraphState.Cards, f.host.state)
        val fresh = Fixture(); fresh.host.backAction()(); fresh.host.openAction(fresh.a)(); fresh.finish(); fresh.ready()
    }
    @Test fun typedMissingFrameRetainsSelectedSourceAndCardRevision() {
        val f = Fixture()
        f.missingFrame = true
        f.host.openAction(f.a)(); f.finish()
        val view = missionGraphView(f.host.state)
        assertEquals("source-a", view.selection?.sourceId)
        assertEquals(0L, view.selection?.cardRevision)
        assertContains(view.status, "Captured revision: unknown")
    }
    @Test fun catalogInvalidationRetainsSelectedOpeningAndKnownCapture() {
        val f = Fixture()
        f.host.openAction(f.a)(); f.finish()
        f.catalog.refresh()
        val view = missionGraphView(f.host.state)
        assertEquals("source-a", view.selection?.sourceId)
        assertEquals(0L, view.selection?.cardRevision)
        assertContains(view.status, "Captured revision: r0")
    }
    @Test fun blockedConflictRetainsOpeningAndPreviouslyKnownCapture() {
        val f = Fixture()
        val card = f.a.copy(revision = 1)
        f.listing = listOf(card); f.reload()
        f.host.openAction(card)(); f.finish()
        f.host.backAction()(); f.host.openAction(card)()
        val view = missionGraphView(f.host.state)
        assertEquals("source-a", view.selection?.sourceId)
        assertEquals(1L, view.selection?.cardRevision)
        assertContains(view.status, "Captured revision: r0")
    }
    @Test fun matchingPublicationBackAndFreshRecoveryRejectOldCallbacks() {
        val f = Fixture()
        f.host.openAction(f.a)()
        assertIs<MissionGraphState.Loading>(f.host.state)
        f.finish()
        val ready = f.ready()
        assertEquals("a", ready.selection.mission)
        assertEquals(f.a.config.toString(), ready.publication.pair.key.acquisition.sourceId)
        assertEquals(0L, ready.publication.pair.key.revision)
        var hits = 0
        val old = f.host.action { hits++ }
        f.host.backAction()()
        assertEquals(MissionGraphState.Cards, f.host.state)
        old()
        assertEquals(0, hits)
        assertEquals(1, f.reads)
        f.host.openAction(f.a)(); f.finish()
        f.host.action { hits++ }()
        assertEquals(1, hits)
        assertEquals(listOf(f.a, f.a), f.captures)
        assertEquals(0, f.approvals)
    }
    @Test fun equalCardReloadInvalidatesBeforeSettlementAndRejectsLateSuccess() {
        val f = Fixture()
        val oldOpen = f.host.openAction(f.a)
        oldOpen()
        f.catalog.refresh()
        assertIs<MissionGraphState.CatalogInvalidated>(f.host.state)
        assertEquals(1, f.cancels)
        f.finish()
        assertIs<MissionGraphState.CatalogInvalidated>(f.host.state)
        f.catalogWork.removeFirst()()
        oldOpen()
        assertTrue(f.work.isEmpty())
        f.host.openAction(f.a)(); f.finish(); f.ready()
    }
    @Test fun replacementRejectsQueuedSuccessAndFailureAndReadsOnlySelectedSource() {
        val f = Fixture()
        f.host.openAction(f.a)(); f.work.removeFirst()()
        f.host.openAction(f.b)()
        f.ui.removeFirst()()
        assertIs<MissionGraphState.Loading>(f.host.state)
        f.fail = true; f.work.removeFirst()(); f.fail = false
        f.host.openAction(f.a)()
        f.ui.removeFirst()()
        assertIs<MissionGraphState.Loading>(f.host.state)
        f.finish(); assertEquals("a", f.ready().selection.mission)
        assertEquals(listOf(f.a, f.b, f.a), f.captures)
        assertEquals(0, f.approvals)
    }
    @Test fun failedNewAcquisitionCannotShowPriorPairAndRetryIsPositive() {
        val f = Fixture()
        f.host.openAction(f.a)(); f.finish()
        val first = f.ready().publication.pair.key.acquisition
        f.host.refreshAction()()
        assertIs<MissionGraphState.Loading>(f.host.state)
        f.fail = true; f.finish()
        assertContains(assertIs<MissionGraphState.Unavailable>(f.host.state).message, "capture unavailable")
        f.fail = false; f.host.refreshAction()(); f.finish()
        assertNotEquals(first.captureId, f.ready().publication.pair.key.acquisition.captureId)
    }
    @Test fun hiddenCaptureMayFinishButOldCallbacksNeverRevive() {
        val f = Fixture()
        f.host.openAction(f.a)()
        val back = f.host.backAction()
        f.host.setActive(false)
        f.finish(); f.ready()
        back(); f.ready()
        f.host.setActive(true)
        back(); f.ready()
        f.host.backAction()()
        assertEquals(MissionGraphState.Cards, f.host.state)
        f.host.openAction(f.a)(); f.finish(); f.ready()
    }
    @Test fun conflictSurvivesBackButIsScopedToExactSourceAndCard() {
        val f = Fixture()
        val conflicted = f.a.copy(revision = 1)
        f.listing = listOf(conflicted, f.b); f.reload()
        f.host.openAction(conflicted)(); f.finish()
        assertIs<MissionGraphResult.Conflict>(assertIs<MissionGraphState.Captured>(f.host.state).result)
        f.host.backAction()(); f.host.openAction(conflicted)()
        assertEquals(MissionGraphResult.Unavailable(MissionGraphFailure.CatalogRefreshRequired),
            assertIs<MissionGraphState.Captured>(f.host.state).result)
        assertTrue(f.work.isEmpty())
        f.host.backAction()(); f.host.openAction(f.b)(); f.finish(); f.ready()
        f.listing = listOf(f.a, f.b); f.reload()
        f.host.openAction(f.a)(); f.finish(); f.ready()
    }
    @Test fun backDisposalAndFailedCatalogRejectLateResults() {
        val f = Fixture()
        f.host.openAction(f.a)(); f.host.backAction()(); f.finish()
        assertEquals(MissionGraphState.Cards, f.host.state)
        f.host.openAction(f.a)(); f.failRead = true; f.reload(); f.finish()
        assertIs<MissionGraphState.CatalogInvalidated>(f.host.state)
        f.host.openAction(f.a)(); assertTrue(f.work.isEmpty())
        f.failRead = false; f.reload(); f.host.openAction(f.a)()
        f.host.dispose(); f.finish()
        assertEquals(MissionGraphState.Cards, f.host.state)
        f.host.setActive(true); f.host.openAction(f.a)()
        assertTrue(f.work.isEmpty())
    }
    @Test fun conflictDoesNotBlockAnotherCardOrAnotherSourceWithSameMission() {
        val f = Fixture()
        val conflicted = f.a.copy(revision = 1)
        val otherSource = f.a.copy(config = Path.of("other-source"))
        f.listing = listOf(conflicted, f.a, otherSource); f.reload()
        f.host.openAction(conflicted)(); f.finish()
        assertIs<MissionGraphResult.Conflict>(assertIs<MissionGraphState.Captured>(f.host.state).result)
        f.host.backAction()(); f.host.openAction(otherSource)(); f.finish()
        assertEquals("other-source", f.ready().selection.sourceId)
        f.host.backAction()(); f.host.openAction(f.a)(); f.finish(); f.ready()
        f.host.backAction()(); f.host.openAction(conflicted)()
        assertEquals(MissionGraphResult.Unavailable(MissionGraphFailure.CatalogRefreshRequired),
            assertIs<MissionGraphState.Captured>(f.host.state).result)
    }
    @Test fun approvalReloadRevokesGraphAndRemovalValidityRejectsPublication() {
        val f = Fixture()
        val card = f.a.copy(approvalTarget = "plan")
        f.listing = listOf(card); f.reload()
        f.host.openAction(card)()
        f.catalog.approvalAction()(card)
        assertIs<MissionGraphState.CatalogInvalidated>(f.host.state)
        f.finish()
        assertIs<MissionGraphState.CatalogInvalidated>(f.host.state)
        f.catalogWork.removeFirst()()
        assertEquals(1, f.approvals)
        f.host.openAction(card)()
        f.valid = false
        f.finish()
        assertIs<MissionGraphState.Loading>(f.host.state)
        f.host.dispose()
        f.ui.removeFirst()() // owner cleanup
        assertEquals(MissionGraphState.Cards, f.host.state)
    }
    @Test fun platformCancellationEscapesWithoutUnavailablePublication() {
        val f = Fixture()
        f.host.openAction(f.a)()
        f.cancelCapture = true
        assertFailsWith<java.util.concurrent.CancellationException> { f.work.removeFirst()() }
        assertTrue(f.ui.isEmpty())
        f.cancelCapture = false
        f.host.refreshAction()(); f.finish(); f.ready()
    }
    private class Fixture {
        val a = LocalMission("a", Path.of("source-a"), Phase.INITIAL_GATE, 0, "Owner")
        val b = a.copy(id = "b", config = Path.of("source-b"))
        var listing = listOf(a, b)
        var valid = true
        var cancelCapture = false
        var missingFrame = false
        var fail = false
        var failRead = false
        var reads = 0
        var approvals = 0
        var cancels = 0
        val captures = mutableListOf<LocalMission>()
        val work = ArrayDeque<() -> Unit>()
        val ui = ArrayDeque<() -> Unit>()
        val catalogWork = ArrayDeque<() -> Unit>()
        val catalog = MissionCatalog(true, { reads++; check(!failRead); listing },
            { approvals++; "unexpected" }, { catalogWork.addLast(it) }, { it() })
        val host = MissionGraphHost(catalog, { valid }, { card ->
            captures += card
            if (cancelCapture) throw java.util.concurrent.CancellationException("cancelled")
            check(!fail) { "capture unavailable" }
            val state = Cooperation.start(card.id, listOf(Participant("owner", Role.HUMAN),
                Participant("reviewer", Role.REVIEWER), Participant("implementor", Role.IMPLEMENTOR)))
            ReplayProjection(state.participants,
                if (missingFrame) emptyList() else listOf(ReplayRevision(0, state.phase, null, null, emptyList(), emptyList(), null)), Snapshot(state))
        }, { job -> work.addLast(job); { cancels++ } }, { ui.addLast(it) })
        init { reload(); host.setActive(true) }
        fun reload() { catalog.refresh(); catalogWork.removeFirst()() }
        fun finish() { work.removeFirst()(); ui.removeFirst()() }
        fun ready() = assertIs<MissionGraphResult.Ready>(assertIs<MissionGraphState.Captured>(host.state).result)
    }
}
