package org.evoleq.breed.lab.ui

import org.evoleq.breed.lab.host.MissionGraphState
import kotlin.test.*

class MissionGraphViewTest {
    private val selection = MissionGraphSelection("local", "source-a", "mission-a", 57, 2)

    @Test fun initialInvalidationExplicitlyNamesUnknownProvenance() {
        val view = missionGraphView(MissionGraphState.CatalogChanged)
        assertContains(view.status, "Mission: not selected")
        assertContains(view.status, "Source: unknown")
        assertContains(view.status, "Card revision: unknown")
        assertContains(view.status, "Captured revision: unknown")
    }
    @Test fun typedUnavailableWithoutOpeningContextDoesNotInventProvenance() {
        val view = missionGraphView(MissionGraphState.Captured(
            MissionGraphResult.Unavailable(MissionGraphFailure.MissingFrame)))
        assertContains(view.status, "Source: unknown")
        assertContains(view.status, "Captured revision: unknown")
    }
    @Test fun projectionFailureWithoutFrameDoesNotInventCaptureRevision() {
        val view = missionGraphView(MissionGraphState.Captured(
            MissionGraphResult.ProjectionFailed(ReplayPublication.Unavailable(ReplayFrameResult.Unavailable(ReplayFrameUnavailable.MissingFrame)))))
        assertContains(view.status, "Source: unknown")
        assertContains(view.status, "Captured revision: unknown")
    }
    @Test fun selectedProjectionFailureRetainsValidatedRevisionWithoutAPair() {
        val result = MissionGraphResult.ProjectionFailed(ReplayPublication.Unavailable(
            ReplayFrameResult.Unavailable(ReplayFrameUnavailable.MissingGeometry)), 57)
        val view = missionGraphView(MissionGraphState.Captured(result, selection))
        assertEquals(selection, view.selection)
        assertContains(view.status, "Source: local:source-a")
        assertContains(view.status, "Card revision: r57")
        assertContains(view.status, "Captured revision: r57")
        assertTrue(view.canRefresh)
    }
    @Test fun loadingRetainsOpeningProvenanceAndAllowsManualReplacement() {
        val view = missionGraphView(MissionGraphState.Loading(selection))
        assertEquals(selection, view.selection)
        assertContains(view.status, "Loading")
        assertTrue(view.canRefresh)
        assertNull(view.publication)
    }
    @Test fun conflictExplainsBothRevisionsAndRequiresCatalogRecovery() {
        val view = missionGraphView(MissionGraphState.Captured(MissionGraphResult.Conflict(selection, 58)))
        assertContains(view.status, "57")
        assertContains(view.status, "58")
        assertContains(view.status, "Back")
        assertFalse(view.canRefresh)
        assertNull(view.publication)
    }
    @Test fun unavailableKeepsHonestFailureAndRetryIndependentOfPicking() {
        val view = missionGraphView(MissionGraphState.Unavailable(selection, "capture unavailable: missing journal"))
        assertContains(view.status, "missing journal")
        assertEquals(selection, view.selection)
        assertTrue(view.canRefresh)
        assertNull(view.publication)
    }
    @Test fun catalogInvalidationAndBlockedConflictRequireReopen() {
        val changed = missionGraphView(MissionGraphState.CatalogChanged)
        assertContains(changed.status, "Catalog changed")
        assertFalse(changed.canRefresh)
        val blocked = missionGraphView(MissionGraphState.Captured(
            MissionGraphResult.Unavailable(MissionGraphFailure.CatalogRefreshRequired)))
        assertContains(blocked.status, "CatalogRefreshRequired")
        assertFalse(blocked.canRefresh)
    }
}
