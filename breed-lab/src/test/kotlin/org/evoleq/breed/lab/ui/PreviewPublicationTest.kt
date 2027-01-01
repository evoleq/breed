package org.evoleq.breed.lab.ui

import androidx.compose.ui.geometry.Offset
import evoleq.toolkit.graph.GraphDecision
import evoleq.toolkit.types.Option
import kotlinx.coroutines.CancellationException
import kotlin.test.*

class PreviewPublicationTest {
    private fun revision() = PreviewRevision(syntheticRows(), syntheticGeometry)

    @Test fun invalidInitialRevisionHasNoWritableSceneAndCanRecover() {
        val flow = previewPublicationFlow()
        val invalid = revision().copy(geometry = emptyMap())
        val failed = flow.evolve(PreviewPublication(), invalid)
        assertNull(failed.state.scene)
        assertTrue(failed.commands.isEmpty())
        val recovered = flow.evolve(failed.state, revision())
        assertNotNull(recovered.state.scene)
        assertTrue(recovered.commands.isEmpty())
    }

    @Test fun failedRevisionRetainsSceneAndProducesNoCommandsAlongsidePendingReceipt() {
        val flow = previewPublicationFlow()
        val good = flow.evolve(PreviewPublication(), revision()).state
        val positions = GraphPositionState(mapOf("owner" to LayoutPoint(10f, 20f)),
            mapOf("owner" to LayoutMembership.Group("ROLES")))
        val positionFlow = graphPositionFlow()
        val pending = positionFlow.evolve(positions, GraphPositionAction.Detach("owner", "receipt"))
        val observedWrites = pending.commands.toMutableList()
        val failed = flow.evolve(good, revision().copy(geometry = emptyMap()))
        observedWrites.addAll(failed.commands)
        assertSame(good.scene, failed.state.scene)
        assertEquals(pending.commands.toList(), observedWrites)
        val receipt = positionFlow.evolve(pending.state, GraphPositionAction.DetachWritten("owner", "receipt"))
        assertEquals(LayoutMembership.Free, receipt.state.memberships["owner"])
        assertEquals(positions.positions, receipt.state.positions)
    }

    @Test fun contentReplacementPreservesKeysAndCurrentLayoutWhileGraphAndTopologyChangesFailClosed() {
        val flow = previewPublicationFlow()
        val first = flow.evolve(PreviewPublication(), revision()).state
        val changed = revision().copy(facts = syntheticRows().map { row ->
            if (row.id == previewId(PreviewKind.Label, "rules"))
                row.copy(value = Option.Some<PreviewContent>(PreviewContent.Label("Updated"))) else row
        })
        val second = flow.evolve(first, changed)
        assertEquals("Updated", second.state.scene!!.edges.first { it.id == "rules" }.label)
        assertEquals(first.scene!!.nodes.map { it.id }, second.state.scene!!.nodes.map { it.id })
        assertTrue(second.commands.isEmpty())
        val reversed = changed.copy(facts = changed.facts.map { row ->
            if (row.id == previewId(PreviewKind.Edge, "rules")) row.copy(refs = row.refs.reversed()) else row
        })
        val refused = flow.evolve(second.state, reversed)
        assertSame(second.state.scene, refused.state.scene)
        assertIs<PreviewPublicationFailure.TopologyChanged>(refused.state.failure)
        val foreign = revision().copy(facts = syntheticRows().map { row ->
            fun key(id: String) = PreviewKey.decode(id).copy(graph = "another").encoded()
            row.copy(id = key(row.id), refs = row.refs.map(::key))
        })
        val scoped = flow.evolve(second.state, foreign)
        assertSame(second.state.scene, scoped.state.scene)
        assertIs<PreviewPublicationFailure.GraphChanged>(scoped.state.failure)
        assertTrue(scoped.commands.isEmpty())
        val foreignInitial = flow.evolve(PreviewPublication(), foreign)
        assertNull(foreignInitial.state.scene)
        assertIs<PreviewPublicationFailure.GraphChanged>(foreignInitial.state.failure)
        val changedKind = changed.copy(facts = changed.facts.map { row ->
            if (row.id == previewId(PreviewKind.Node, "owner"))
                row.copy(value = Option.Some<PreviewContent>(PreviewContent.Node("Owner", DraftKind.SERVICE, "Ready"))) else row
        })
        val regrouped = flow.evolve(second.state, changedKind)
        assertSame(second.state.scene, regrouped.state.scene)
        assertIs<PreviewPublicationFailure.GroupClassificationChanged>(regrouped.state.failure)
        assertTrue(regrouped.commands.isEmpty())
    }

    @Test fun invalidGeometryAndPolicyControlFlowCannotPublish() {
        val flow = previewPublicationFlow()
        val good = flow.evolve(PreviewPublication(), revision()).state
        val invalid = flow.evolve(good, revision().copy(geometry = syntheticGeometry + ("owner" to Offset(Float.NaN, 0f))))
        assertSame(good.scene, invalid.state.scene)
        assertIs<PreviewPublicationFailure.InvalidGeometry>(invalid.state.failure)
        assertTrue(invalid.commands.isEmpty())
        val cancellation = CancellationException("cancel")
        assertSame(cancellation, assertFailsWith<CancellationException> {
            flow.evolve(good, revision().copy(policy = { throw cancellation }))
        })
        val policyError = IllegalStateException("policy")
        assertSame(policyError, assertFailsWith<IllegalStateException> {
            flow.evolve(good, revision().copy(policy = { throw policyError }))
        })
        val rejected = flow.evolve(good, revision().copy(policy = { GraphDecision.Rejected("denied") }))
        assertSame(good.scene, rejected.state.scene)
        assertTrue(rejected.commands.isEmpty())
        assertNull(flow.evolve(rejected.state, revision()).state.failure)
    }
}
