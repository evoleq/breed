package org.evoleq.breed.lab.ui

import androidx.compose.ui.geometry.Offset
import org.evoleq.breed.lab.MissionFixture
import org.evoleq.breed.lab.projectDemo
import kotlin.test.*

class DemoPreviewCallbackTest {
    private fun pair(): DemoPreviewResult.Accepted {
        val graph = projectDemo(MissionFixture().view())
        return assertIs(projectDemoPreview(graph, graph.components.mapIndexed { i, c ->
            c.id to Offset(30f, 30f + i * 130f)
        }.toMap()))
    }
    @Test fun capturedPointerAndFocusCannotInspectAfterFailureRecoveryReplacementOrDisposal() {
        val owner = DemoPreviewLifetime()
        val source = Any()
        val token = owner.activate(source)
        val pair = pair()
        owner.publish(token, pair)
        val edge = pair.projection.edges.first().id
        val pointer = owner.selectionAction(token)
        val focus = owner.selectionAction(token)
        pointer.select(PreviewKey(DEMO_PREVIEW_SCOPE, PreviewKind.Label, edge))
        assertEquals(GraphTarget.Edge(edge), owner.publication.selection)
        owner.publish(token, DemoPreviewResult.InvalidResponsibility("absent"))
        owner.publish(token, pair)
        focus.select(PreviewKey(DEMO_PREVIEW_SCOPE, PreviewKind.Edge, edge))
        assertNull(owner.publication.selection)
        val fresh = owner.selectionAction(token)
        fresh.select(PreviewKey(DEMO_PREVIEW_SCOPE, PreviewKind.Edge, edge))
        assertEquals(GraphTarget.Edge(edge), owner.publication.selection)
        owner.deactivate()
        val replacement = owner.activate(source)
        owner.publish(replacement, pair)
        fresh.select(PreviewKey(DEMO_PREVIEW_SCOPE, PreviewKind.Edge, edge))
        assertNull(owner.publication.selection)
        val latest = owner.selectionAction(replacement)
        owner.dispose()
        latest.select(PreviewKey(DEMO_PREVIEW_SCOPE, PreviewKind.Edge, edge))
        assertNull(owner.publication.pair)
    }
}
