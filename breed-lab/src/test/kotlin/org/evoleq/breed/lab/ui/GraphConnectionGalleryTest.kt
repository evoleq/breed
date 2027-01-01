package org.evoleq.breed.lab.ui

import kotlin.test.*

class GraphConnectionGalleryTest {
    @Test fun unrelatedFixtureRequiresExplicitScopeAndHasIndependentIdentities() {
        val fixture = irrigationConnectionFixture()
        val rejected = previewPublicationFlow().evolve(PreviewPublication(), fixture.revision)
        assertEquals(PreviewPublicationFailure.GraphChanged, rejected.state.failure)
        val accepted = previewPublicationFlow(fixture.scope).evolve(PreviewPublication(), fixture.revision)
        assertNull(accepted.state.failure)
        assertEquals(setOf("tank", "fern"), accepted.state.scene!!.nodes.map { it.id }.toSet())
        assertTrue(fixture.revision.facts.none { it in syntheticRows() })
        assertTrue(accepted.commands.isEmpty())
    }

    @Test fun missionScopeAndFixtureRestoreRemainExplicit() {
        val mission = PreviewRevision(syntheticRows(), syntheticGeometry)
        assertNull(previewPublicationFlow().evolve(PreviewPublication(), mission).state.failure)
        val fixture = irrigationConnectionFixture()
        assertEquals(PreviewPublicationFailure.GraphChanged,
            previewPublicationFlow(fixture.scope).evolve(PreviewPublication(), mission).state.failure)
        val decoded = decodeGraphLayout(encodeGraphLayout(fixture.layout), fixture.scope)
        assertEquals(fixture.layout, decoded)
        val restored = restoreMembershipLayout(fixture.groups, listOf(LayoutLink("tank", "fern")), decoded.positions, decoded)
        assertEquals(fixture.layout.positions, restored.positions)
        assertEquals(fixture.layout.memberships, restored.memberships)
        assertEquals(fixture.layout.groupBounds, restored.groupBounds)
    }

    @Test fun explicitGalleryEnablesConnectionsWithoutAutomatedProofMode() {
        assertFalse(connectionInputEnabled(null))
        assertTrue(connectionInputEnabled(ConnectionShowcaseMode.MANUAL))
        assertFalse(connectionDriverEnabled(ConnectionShowcaseMode.MANUAL))
        assertTrue(connectionDriverEnabled(ConnectionShowcaseMode.UNATTENDED))
        assertEquals(ConnectionShowcaseMode.MANUAL, connectionShowcaseMode("manual"))
    }

    @Test fun unrelatedSuccessAndCancellationUseSharedFlowAndTypedScopeWithoutCommands() {
        val fixture = irrigationConnectionFixture()
        val scene = connectionFixtureHitScene(fixture)
        val flow = graphConnectionFlow()
        val source = ConnectionEndpoint.Node(fixture.scope, "tank")
        val target = ConnectionEndpoint.Group(fixture.scope, "PLANTS")
        val begun = flow.evolve(ConnectionSession(), ConnectionAction.Begin(1, source,
            LayoutPoint(80f, 90f), scene, fixture.scope, true))
        val released = flow.evolve(begun.state, ConnectionAction.Release(1, "irrigation-draft-1",
            LayoutPoint(600f, 55f), scene, fixture.scope, true, 1f))
        assertEquals(listOf(ConnectionDraft("irrigation-draft-1", source, target)), released.state.drafts)
        assertNull(released.state.gesture)
        assertTrue(begun.commands.isEmpty() && released.commands.isEmpty())
        val next = flow.evolve(released.state, ConnectionAction.Begin(2, source,
            LayoutPoint(80f, 90f), scene, fixture.scope, true))
        val cancelled = flow.evolve(next.state, ConnectionAction.Cancel(2))
        assertEquals(released.state, cancelled.state)
        assertTrue(cancelled.commands.isEmpty())
        assertEquals(source, connectionTarget(fixture.scope,
            graphHitsAt(scene, LayoutPoint(80f,90f), 1f).firstOrNull()))
    }
}
