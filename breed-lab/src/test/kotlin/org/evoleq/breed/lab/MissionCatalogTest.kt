package org.evoleq.breed.lab

import org.evoleq.breed.core.Phase
import org.evoleq.breed.lab.host.MissionCatalog
import org.evoleq.breed.lab.ui.approvalButton
import org.evoleq.breed.lab.ui.previousCardLabel
import java.nio.file.Path
import kotlin.test.*

class MissionCatalogTest {
    @Test fun failedReadsKeepPreviousCardsAndBlockApprovalUntilRecovery() {
        val lab = Fixture()
        lab.readFails = true
        lab.refresh()
        assertTrue(lab.catalog.cards.isEmpty())
        assertContains(lab.catalog.message.orEmpty(), "Could not read local missions")

        lab.readFails = false
        lab.refresh()
        val previous = lab.click()
        lab.readFails = true
        repeat(2) {
            lab.refresh()
            assertEquals(listOf(lab.card), lab.catalog.cards)
            assertEquals("Previous catalog data", previousCardLabel(lab.catalog.stale))
            assertEquals(false, approvalButton(lab.card, busy = false, stale = lab.catalog.stale)?.enabled)
            previous()
            lab.click()()
            assertTrue(lab.pending.isEmpty(), "Previous cards must not enqueue approvals")
        }

        lab.readFails = false
        lab.refresh()
        lab.click()()
        lab.finish()
        assertEquals(listOf(lab.card), lab.approvals)
    }

    @Test fun callbacksFromReplacedOrRemovedCardsNeverEnqueueApproval() {
        val lab = Fixture()
        lab.refresh()
        val previous = lab.click()
        val replacement = lab.card.copy(revision = 2L)
        lab.listing = listOf(replacement)
        lab.catalog.refresh()
        previous()
        assertEquals(1, lab.pending.size, "Busy refresh owns the only pending operation")
        lab.finish()
        previous()
        assertTrue(lab.pending.isEmpty(), "Delayed callback from replaced card")

        val removed = lab.click()
        lab.listing = emptyList()
        lab.refresh()
        assertTrue(lab.catalog.cards.isEmpty())
        removed()
        assertTrue(lab.pending.isEmpty(), "Delayed callback from removed card")
        assertTrue(lab.approvals.isEmpty())
    }

    @Test fun approvalOutcomeSurvivesFailedReadAndManualRefreshWithoutReplay() {
        val lab = Fixture()
        lab.refresh()
        val approve = lab.click()
        lab.readFails = true
        approve()
        approve()
        assertEquals(1, lab.pending.size)
        lab.finish()
        assertEquals(listOf(lab.card), lab.approvals)
        assertContains(lab.catalog.message.orEmpty(), "Approval recorded")
        assertContains(lab.catalog.message.orEmpty(), "Could not read local missions")

        lab.readFails = false
        lab.listing = emptyList()
        lab.refresh()
        assertContains(lab.catalog.message.orEmpty(), "Approval recorded")
        assertEquals(listOf(lab.card), lab.approvals)
        assertEquals(3, lab.reads)
    }

    @Test fun ambiguousApprovalErrorTriggersReadAndNeverRepeatsAction() {
        val lab = Fixture()
        lab.refresh()
        lab.approvalFails = true
        lab.click()()
        lab.finish()
        assertEquals(listOf(lab.card), lab.approvals)
        assertEquals(2, lab.reads)
        assertContains(lab.catalog.message.orEmpty(), "Approval outcome unknown")
        lab.refresh()
        assertEquals(listOf(lab.card), lab.approvals)
    }

    @Test fun reloadRevokesCallbacksEvenWhenTheReadReturnsTheSameCards() {
        val lab = Fixture()
        lab.refresh()
        val previous = lab.click()
        lab.catalog.refresh()
        assertEquals(false, approvalButton(lab.card, lab.catalog.busy, stale = false)?.enabled)
        lab.finish()
        previous()
        assertTrue(lab.pending.isEmpty())
        assertNull(previousCardLabel(lab.catalog.stale))
        assertEquals(true, approvalButton(lab.card, lab.catalog.busy, lab.catalog.stale)?.enabled)
        lab.click()()
        lab.finish()
        assertEquals(listOf(lab.card), lab.approvals)
    }

    @Test fun missingTargetsAndCardErrorsOfferNoApproval() {
        val lab = Fixture()
        for (card in listOf(lab.card.copy(approvalTarget = null), lab.card.copy(error = "unreadable"))) {
            lab.listing = listOf(card)
            lab.refresh()
            assertNull(approvalButton(card, lab.catalog.busy, lab.catalog.stale))
            lab.click()()
            assertTrue(lab.pending.isEmpty())
        }
    }

    @Test fun inspectionObservationIsIndependentOfApprovalAndRevokedAtLoadStart() {
        val lab = Fixture()
        lab.listing = listOf(lab.card.copy(approvalTarget = null))
        lab.refresh()
        val card = lab.catalog.cards.single()
        val observed = assertNotNull(lab.catalog.observe(card))
        assertTrue(lab.catalog.current(observed))
        assertNull(lab.catalog.observe(card.copy()))
        val generation = lab.catalog.successfulGeneration
        var invalidated = 0
        lab.catalog.onLoadStart {
            invalidated++
            assertFalse(lab.catalog.current(observed))
        }
        lab.catalog.refresh()
        assertEquals(1, invalidated)
        assertNull(lab.catalog.observe(card))
        lab.finish()
        assertEquals(generation + 1, lab.catalog.successfulGeneration)
        assertFalse(lab.catalog.current(observed))
        assertNotNull(lab.catalog.observe(card))
        lab.readFails = true
        lab.refresh()
        assertNull(lab.catalog.observe(card))
        assertTrue(lab.approvals.isEmpty())
    }

    private class Fixture {
        val card = LocalMission("sample", Path.of("sample"), Phase.INITIAL_GATE, 1L, "Owner", "plan")
        var listing = listOf(card)
        var readFails = false
        var approvalFails = false
        var reads = 0
        val approvals = mutableListOf<LocalMission>()
        val pending = ArrayDeque<() -> Unit>()
        val catalog = MissionCatalog(
            hasProject = true,
            read = {
                reads++
                check(!readFails) { "catalog unavailable" }
                listing
            },
            approve = {
                approvals += it
                check(!approvalFails) { "approval interrupted" }
                "Approval recorded"
            },
            background = { pending.addLast(it) },
            publish = { it() },
        )

        fun click(): () -> Unit {
            val card = catalog.cards.single()
            val approve = catalog.approvalAction()
            return { approve(card) }
        }

        fun finish() = pending.removeFirst().invoke()
        fun refresh() {
            catalog.refresh()
            finish()
        }
    }
}
