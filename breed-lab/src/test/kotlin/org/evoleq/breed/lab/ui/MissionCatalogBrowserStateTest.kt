package org.evoleq.breed.lab.ui

import org.evoleq.breed.core.Phase
import org.evoleq.breed.lab.LocalMission
import org.evoleq.breed.lab.host.*
import java.nio.file.Path
import kotlin.test.*

class MissionCatalogBrowserStateTest {
    @Test fun successfulGenerationsReconcileReorderRemovalDuplicatesAndFailure() {
        val f = Fixture()
        f.reload()
        var state = MissionCatalogBrowserState().current(f.catalog)
        assertEquals(setOf(f.key(f.a), f.key(f.b)), state.display.keys)
        state = state.apply(MissionDisplayIntent.Select(f.key(f.a)))
            .apply(MissionDisplayIntent.ToggleDisclosure(f.key(f.a)))
        f.listing = listOf(f.b, f.a.copy(revision = 2, next = "fresh decision"))
        f.reload()
        state = state.current(f.catalog)
        assertEquals(f.key(f.a), state.display.selected)
        assertEquals("fresh decision", f.catalog.cards.last().next)
        assertEquals(2L, f.catalog.cards.last().revision)
        assertEquals(MissionDisclosure.Expanded, state.display.disclosure(f.key(f.a)))
        f.listing = listOf(f.b)
        f.reload()
        state = state.current(f.catalog)
        assertEquals(setOf(f.key(f.a)), state.removed)
        assertNull(state.display.selected)
        f.fail = true
        f.reload()
        assertSame(state, state.current(f.catalog), "Failure retains explanations as well as context")
        f.fail = false
        f.listing = listOf(f.b, f.b.copy(), f.a.copy(error = "unreadable"))
        f.reload()
        state = state.current(f.catalog)
        assertEquals(setOf(f.key(f.b)), state.ambiguous)
        assertEquals(MissionDisclosure.Collapsed, state.display.disclosure(f.key(f.a)))
        assertNull(state.openAction(f.catalog, f.host, f.b) {})
        state.approvalAction(f.catalog, f.host)(f.b)
        assertTrue(f.work.isEmpty())
    }

    @Test fun equalLookingSuccessfulListingIsANewGenerationAndErrorsCount() {
        val f = Fixture()
        f.listing = listOf(f.a)
        f.reload()
        val first = MissionCatalogBrowserState().current(f.catalog)
        assertEquals(MissionDisclosure.Expanded, first.display.disclosure(f.key(f.a)))
        f.reload() // same list and object; structural equality must not suppress reconciliation
        val second = first.current(f.catalog)
        assertTrue(second.generation > first.generation)
        f.listing = listOf(f.a, f.b.copy(error = "bad source"))
        f.reload()
        assertEquals(MissionDisclosure.Collapsed, second.current(f.catalog).display.disclosure(f.key(f.a)))
    }

    @Test fun graphBackAndCurrentApprovalUseActualObservationAndAdmission() {
        val f = Fixture()
        f.reload()
        var state = MissionCatalogBrowserState().current(f.catalog)
            .apply(MissionDisplayIntent.ToggleDisclosure(f.key(f.a)))
        fun open() = assertNotNull(state.openAction(f.catalog, f.host, f.a) { state = state.apply(it) })
        val obsoleteOpen = open()
        val obsoleteApprove = state.approvalAction(f.catalog, f.host)
        f.catalog.refresh()
        obsoleteOpen(); obsoleteApprove(f.a)
        assertNull(state.display.selected)
        f.finish()
        state = state.current(f.catalog)
        obsoleteOpen(); obsoleteApprove(f.a)
        assertNull(state.display.selected)
        assertTrue(f.work.isEmpty())
        f.fail = true
        f.reload()
        assertNull(state.openAction(f.catalog, f.host, f.a) {})
        state.approvalAction(f.catalog, f.host)(f.a)
        assertTrue(f.work.isEmpty())
        f.fail = false
        f.reload()
        state = state.current(f.catalog)
        val beforeBack = open()
        beforeBack()
        assertIs<MissionGraphState.Loading>(f.host.state)
        assertEquals(f.key(f.a), state.display.selected)
        f.host.backAction()()
        beforeBack()
        assertEquals(MissionGraphState.Cards, f.host.state)
        assertEquals(MissionDisclosure.Expanded, state.display.disclosure(f.key(f.a)))
        state.approvalAction(f.catalog, f.host)(f.a)
        f.finish()
        assertEquals(listOf(f.a), f.approvals)
        val disposed = open()
        f.host.revokeDisposal()
        disposed()
        assertEquals(MissionGraphState.Cards, f.host.state)
    }

    private class Fixture {
        val a = LocalMission("same", Path.of("a/pilot.properties"), Phase.INITIAL_GATE, 1L, "decision", "plan")
        val b = a.copy(config = Path.of("b/pilot.properties"))
        var listing = listOf(a, b)
        var fail = false
        val work = ArrayDeque<() -> Unit>()
        val ui = ArrayDeque<() -> Unit>()
        val approvals = mutableListOf<LocalMission>()
        val catalog = MissionCatalog(true, { check(!fail); listing },
            { approvals += it; "approved" }, { work.addLast(it) }, { ui.addLast(it) })
        val host = MissionGraphHost(catalog, { true }, { error("capture not run in this trajectory") },
            { _ -> {} }, { ui.addLast(it) })
        init { host.setActive(true) }
        fun key(card: LocalMission) = MissionDisplayKey(card.config, card.id)
        fun finish() { work.removeFirst()(); ui.removeFirst()() }
        fun reload() { catalog.refresh(); finish() }
    }
}
