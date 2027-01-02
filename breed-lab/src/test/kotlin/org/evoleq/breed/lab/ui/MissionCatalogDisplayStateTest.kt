package org.evoleq.breed.lab.ui

import java.nio.file.Path
import org.evoleq.breed.lab.LocalMission
import kotlin.test.*

class MissionCatalogDisplayStateTest {
    private val a = MissionDisplayKey(Path.of("one/pilot.properties"), "same")
    private val b = MissionDisplayKey(Path.of("two/pilot.properties"), "same")
    private val c = MissionDisplayKey(Path.of("three/pilot.properties"), "other")
    private fun MissionCatalogDisplayState.list(vararg keys: MissionDisplayKey) =
        reconcile(MissionDisplayListing.Success(keys.toList()))
    private fun initial(vararg keys: MissionDisplayKey) = MissionCatalogDisplayState().list(*keys).state

    @Test fun singleDefaultIsVisibleButMultipleDefaultToCompact() {
        val single = initial(a)
        assertEquals(MissionDisclosure.Expanded, single.disclosure(a))
        assertTrue(single.disclosurePreferences.isEmpty(), "A default is not an explicit preference")
        val multiple = single.list(a, b).state
        assertEquals(MissionDisclosure.Collapsed, multiple.disclosure(a))
        assertEquals(MissionDisclosure.Collapsed, multiple.disclosure(b))
        assertNull(multiple.disclosure(c))
    }

    @Test fun selectionAndDisclosureHaveIndependentLocalEffects() {
        val base = initial(a, b)
        val selected = base.apply(MissionDisplayIntent.Select(a))
        assertEquals(a, selected.selected)
        assertEquals(base.disclosurePreferences, selected.disclosurePreferences)
        val expanded = selected.apply(MissionDisplayIntent.ToggleDisclosure(b))
        assertEquals(a, expanded.selected)
        assertEquals(MissionDisclosure.Expanded, expanded.disclosure(b))
        assertEquals(base.disclosure(a), expanded.disclosure(a))
        assertNull(base.selected, "Previous values remain immutable")
        assertEquals(base, base.apply(MissionDisplayIntent.Select(c)))
        assertEquals(base, base.apply(MissionDisplayIntent.ToggleDisclosure(c)))
        val cleared = expanded.apply(MissionDisplayIntent.ClearSelection)
        assertNull(cleared.selected)
        assertEquals(expanded.disclosurePreferences, cleared.disclosurePreferences)
        assertEquals(MissionDisclosure.Collapsed,
            expanded.apply(MissionDisplayIntent.ToggleDisclosure(b)).disclosure(b))
    }

    @Test fun explicitPreferencesSurviveCardinalityReorderAndReconciliationIsIdempotent() {
        val state = initial(a).apply(MissionDisplayIntent.ToggleDisclosure(a))
            .apply(MissionDisplayIntent.Select(a))
        val forward = state.list(a, b).state
        val reverse = state.list(b, a).state
        assertEquals(forward, reverse)
        assertEquals(MissionDisclosure.Collapsed, forward.disclosure(a))
        assertEquals(forward, forward.list(a, b).state)
        assertTrue(forward.list(a, b).removed.isEmpty())
        val expanded = forward.apply(MissionDisplayIntent.ToggleDisclosure(b)).list(b).state
        assertEquals(MissionDisclosure.Expanded, expanded.disclosure(b))
        assertEquals(MissionDisclosure.Expanded, expanded.list(b, c).state.disclosure(b))
    }

    @Test fun removalAndIdentityReplacementReturnTypedExplanationData() {
        val state = initial(a, b).apply(MissionDisplayIntent.Select(a))
            .apply(MissionDisplayIntent.ToggleDisclosure(a))
            .apply(MissionDisplayIntent.ToggleDisclosure(b))
        val changedId = a.copy(missionId = "replacement")
        val result = state.list(changedId, b)
        assertEquals(setOf(a), result.removed)
        assertTrue(result.ambiguous.isEmpty())
        assertNull(result.state.selected)
        assertNull(result.state.disclosure(a))
        assertEquals(MissionDisclosure.Collapsed, result.state.disclosure(changedId))
        assertEquals(MissionDisclosure.Expanded, result.state.disclosure(b))
        assertEquals(setOf(changedId, b), result.state.list().removed)
        assertEquals(MissionCatalogDisplayState(), result.state.list().state)
    }

    @Test fun revisionIsObservationDataWhileExactPathAndMissionIdAreIdentity() {
        val card = LocalMission(a.missionId, a.config, null, 1L, "old decision")
        fun key(card: LocalMission) = MissionDisplayKey(card.config, card.id)
        val state = initial(key(card), b).apply(MissionDisplayIntent.Select(a))
            .apply(MissionDisplayIntent.ToggleDisclosure(a))
        assertEquals(state, state.list(key(card.copy(revision = 2L, next = "new decision")), b).state)
        val alias = a.copy(config = Path.of("one/../one/pilot.properties"))
        val result = state.list(alias, b)
        assertEquals(setOf(a), result.removed)
        assertEquals(MissionDisclosure.Collapsed, result.state.disclosure(alias))
        assertEquals(MissionDisclosure.Collapsed, result.state.disclosure(b))
    }

    @Test fun duplicatesHaveNoKeyedContextAndCannotReceiveDisplayIntents() {
        val state = initial(a, b).apply(MissionDisplayIntent.Select(a))
            .apply(MissionDisplayIntent.ToggleDisclosure(a))
        val result = state.list(a, b, a)
        assertEquals(setOf(a), result.ambiguous)
        assertTrue(result.removed.isEmpty(), "Ambiguity is distinguished from absence")
        assertEquals(setOf(b), result.state.keys)
        assertNull(result.state.selected)
        assertNull(result.state.disclosure(a))
        assertTrue(result.state.disclosurePreferences.isEmpty())
        assertEquals(result.state, result.state.apply(MissionDisplayIntent.Select(a)))
        assertEquals(result.state, result.state.apply(MissionDisplayIntent.ToggleDisclosure(a)))
        val repeated = result.state.list(b, a, a)
        assertEquals(result.state, repeated.state)
        assertEquals(setOf(a), repeated.ambiguous)
        assertEquals(MissionDisclosure.Collapsed, result.state.list(a, b).state.disclosure(a))
    }

    @Test fun presentedDuplicatesKeepTheUniqueNeighborCompactThroughFailureAndReorder() {
        val result = initial(a, b).list(a, a, b)
        assertEquals(setOf(a), result.ambiguous)
        assertEquals(setOf(b), result.state.keys)
        assertEquals(MissionDisclosure.Collapsed, result.state.disclosure(b))
        val failed = result.state.reconcile(MissionDisplayListing.Failed)
        assertSame(result.state, failed.state)
        assertTrue(failed.ambiguous.isEmpty())
        assertTrue(failed.removed.isEmpty())
        assertEquals(MissionDisclosure.Collapsed, failed.state.disclosure(b))
        assertEquals(result.state, result.state.list(b, a, a).state)
        assertEquals(MissionDisclosure.Expanded, result.state.list(b).state.disclosure(b))
        assertNotEquals(initial(b), result.state, "Default cardinality is part of immutable state")
    }

    @Test fun explicitDisclosureOverridesDuplicateCardinalityAndSurvivesRealSingleton() {
        val duplicate = initial(a, a, b).apply(MissionDisplayIntent.Select(b))
        val expanded = duplicate.apply(MissionDisplayIntent.ToggleDisclosure(b))
        assertEquals(MissionDisclosure.Expanded, expanded.disclosure(b))
        assertEquals(b, expanded.selected)
        assertEquals(MissionDisclosure.Expanded,
            expanded.reconcile(MissionDisplayListing.Failed).state.disclosure(b))
        assertEquals(MissionDisclosure.Expanded, expanded.list(b).state.disclosure(b))
        val collapsed = expanded.apply(MissionDisplayIntent.ToggleDisclosure(b))
        assertEquals(MissionDisclosure.Collapsed, collapsed.list(b).state.disclosure(b))
        assertEquals(MissionDisclosure.Collapsed, collapsed.list(a, a, b).state.disclosure(b))
    }

    @Test fun erroredCardsCountAsPresentedEntriesWithoutChangingExactIdentity() {
        val valid = LocalMission(b.missionId, b.config, null, 0L, "decision")
        val error = LocalMission(a.missionId, a.config, null, null, "", error = "unreadable")
        fun listing(vararg cards: LocalMission) = MissionDisplayListing.Success(
            cards.map { MissionDisplayKey(it.config, it.id) })
        val pair = MissionCatalogDisplayState().reconcile(listing(error, valid)).state
        assertEquals(MissionDisclosure.Collapsed, pair.disclosure(b))
        val duplicatedErrors = pair.reconcile(listing(error, error, valid))
        assertEquals(setOf(a), duplicatedErrors.ambiguous)
        assertNull(duplicatedErrors.state.disclosure(a))
        assertEquals(MissionDisclosure.Collapsed, duplicatedErrors.state.disclosure(b))
        assertEquals(MissionDisclosure.Expanded,
            duplicatedErrors.state.reconcile(listing(valid)).state.disclosure(b))
    }

    @Test fun failedRefreshCannotPrunePreviousDisplayContext() {
        val state = initial(a, b).apply(MissionDisplayIntent.Select(a))
            .apply(MissionDisplayIntent.ToggleDisclosure(b))
        val result = state.reconcile(MissionDisplayListing.Failed)
        assertEquals(state, result.state)
        assertTrue(result.removed.isEmpty())
        assertTrue(result.ambiguous.isEmpty())
    }

    @Test fun successfulListingDoesNotRetainCallersMutableCollection() {
        val source = mutableListOf(a, b)
        val state = MissionCatalogDisplayState().reconcile(MissionDisplayListing.Success(source)).state
        source.clear()
        assertEquals(setOf(a, b), state.keys)
    }
}
