package org.evoleq.breed.lab.ui

import androidx.compose.ui.geometry.Offset
import org.evoleq.breed.lab.MissionFixture
import org.evoleq.breed.lab.projectDemo
import kotlin.test.*

class DemoPreviewPublicationTest {
    private fun good(): DemoPreviewResult.Accepted {
        val graph = projectDemo(MissionFixture().view())
        return assertIs<DemoPreviewResult.Accepted>(projectDemoPreview(graph,
            graph.components.mapIndexed { i, c -> c.id to Offset(30f, 30f + i * 120f) }.toMap()))
    }
    private val failure = DemoPreviewResult.InvalidResponsibility("absent")
    private fun key(kind: PreviewKind, id: String) = PreviewKey(DEMO_PREVIEW_SCOPE, kind, id)

    @Test fun firstFailureThenGoodThenStaleThenRecoveryKeepsWholePairs() {
        val owner = DemoPreviewLifetime()
        val token = owner.activate(Any())
        assertTrue(owner.publish(token, failure))
        assertNull(owner.publication.pair)
        val first = good()
        assertTrue(owner.publish(token, first))
        assertSame(first, owner.publication.pair)
        assertTrue(owner.select(token, key(PreviewKind.Node, first.evidence.next!!.componentId)))
        assertNotNull(owner.publication.selection)
        assertTrue(owner.publish(token, failure))
        assertSame(first, owner.publication.pair)
        assertTrue(owner.publication.stale)
        assertNull(owner.publication.selection)
        assertFalse(owner.select(token, key(PreviewKind.Node, first.projection.nodes.first().id)))
        val recovered = good()
        assertTrue(owner.publish(token, recovered))
        assertSame(recovered, owner.publication.pair)
        assertFalse(owner.publication.stale)
        assertNull(owner.publication.selection)
    }

    @Test fun equalSourcesAndReturningSourceNeverReviveOldCallbacksOrPairs() {
        val owner = DemoPreviewLifetime()
        val a = String(charArrayOf('a'))
        val b = String(charArrayOf('a'))
        val old = owner.activate(a)
        owner.publish(old, good())
        val replacement = owner.replace(b)
        assertNull(owner.publication.pair)
        assertFalse(owner.publish(old, good()))
        assertFalse(owner.select(old, key(PreviewKind.Node, "human")))
        owner.publish(replacement, failure)
        assertNull(owner.publication.pair)
        val returned = owner.replace(a)
        assertFalse(owner.publish(old, good()))
        assertFalse(owner.publish(replacement, good()))
        assertTrue(owner.publish(returned, good()))
    }

    @Test fun deactivationAndDisposalRevokeEvenWhileViewRemainsMounted() {
        val owner = DemoPreviewLifetime()
        val source = Any()
        val old = owner.activate(source)
        owner.publish(old, good())
        owner.deactivate()
        assertFalse(owner.select(old, key(PreviewKind.Label, "approval")))
        assertFalse(owner.publish(old, good()))
        val fresh = owner.activate(source)
        assertFalse(owner.publish(old, good()))
        assertNull(owner.publication.pair)
        assertTrue(owner.publish(fresh, good()))
        owner.dispose()
        assertNull(owner.publication.pair)
        assertFalse(owner.publish(fresh, good()))
        assertFalse(owner.publish(owner.activate(source), good()))
    }

    @Test fun labelAndEdgeFocusResolveSameOwnerAndBackgroundClears() {
        val owner = DemoPreviewLifetime()
        val token = owner.activate(Any())
        val pair = good()
        owner.publish(token, pair)
        val edge = pair.projection.edges.first().id
        assertTrue(owner.select(token, key(PreviewKind.Label, edge)))
        assertEquals(pair.projection.labelTarget(edge), owner.publication.selection)
        assertTrue(owner.select(token, key(PreviewKind.Edge, edge)))
        assertEquals(GraphTarget.Edge(edge), owner.publication.selection)
        assertFalse(owner.select(token, PreviewKey("foreign", PreviewKind.Node, "human")))
        assertFalse(owner.select(token, key(PreviewKind.Node, edge)))
        assertFalse(owner.select(token, key(PreviewKind.Label, "absent")))
        assertTrue(owner.select(token, null))
        assertNull(owner.publication.selection)
    }

    @Test fun emptyNonfiniteWrongScopeAndIncompleteGeometryAreUnavailable() {
        val pair = good()
        val foreignGraph = projectDemo(MissionFixture().view())
        val foreign = assertIs<PreviewCandidate.Accepted>(projectPreview(
            listOf(evoleq.toolkit.graph.TypedElement(PreviewKey("foreign", PreviewKind.Node, "n").encoded(),
                value = evoleq.toolkit.types.Option.Some<PreviewContent>(PreviewContent.Node("n", DraftKind.SERVICE, "")))),
            mapOf("n" to Offset.Zero)))
        val invalid = listOf(
            pair.copy(projection = pair.projection.copy(nodes = emptyList())),
            pair.copy(projection = pair.projection.copy(nodes = pair.projection.nodes.dropLast(1))),
            pair.copy(projection = pair.projection.copy(nodes = pair.projection.nodes.map { it.copy(position = Offset(Float.NaN, 0f)) })),
            pair.copy(projection = pair.projection.copy(nodes = pair.projection.nodes.map { it.copy(position = Offset(0f, Float.POSITIVE_INFINITY)) })),
            pair.copy(projection = foreign.projection),
        )
        for (result in invalid) {
            assertNull(admitDemoPreview(DemoPreviewPublication(), result).pair)
            val stale = admitDemoPreview(DemoPreviewPublication(pair), result)
            assertSame(pair, stale.pair)
            assertTrue(stale.stale)
        }
        assertTrue(foreignGraph.components.isNotEmpty())
    }

    @Test fun realAdapterFailuresDoNotPublishAndIndependentReadLeavesFixtureUnchanged() {
        val fixture = MissionFixture()
        val before = fixture.view()
        val graph = projectDemo(before)
        val geometry = graph.components.associate { it.id to Offset.Zero }
        val failures = listOf(
            projectDemoPreview(graph.copy(components = graph.components + graph.components.first()), geometry),
            projectDemoPreview(graph.copy(edges = graph.edges.map { it.copy(link = it.link.copy(to = "absent")) }), geometry),
            projectDemoPreview(graph, emptyMap()),
            projectDemoPreview(graph.copy(next = "absent"), geometry),
        )
        for (result in failures) {
            assertFalse(result is DemoPreviewResult.Accepted)
            assertNull(admitDemoPreview(DemoPreviewPublication(), result).pair)
        }
        assertEquals(before, fixture.view())
    }
}
