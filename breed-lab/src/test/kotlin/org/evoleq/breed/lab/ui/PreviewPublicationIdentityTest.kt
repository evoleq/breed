package org.evoleq.breed.lab.ui

import androidx.compose.ui.geometry.Offset
import kotlin.test.*

class PreviewPublicationIdentityTest {
    private fun revision(local: String): PreviewRevision {
        val facts = syntheticRows()
        return PreviewRevision(facts + facts.first().copy(id = previewId(PreviewKind.Node, local)),
            syntheticGeometry + (local to Offset.Zero))
    }

    @Test fun blankNodeIdentitiesFailBeforeFirstAndSubsequentPublicationAndRecover() {
        for (local in listOf("", "  ", "\t\n")) {
            val flow = previewPublicationFlow()
            val valid = PreviewRevision(syntheticRows(), syntheticGeometry)
            val invalid = revision(local)
            // Read-only projection still accepts these canonical, structurally valid identities.
            assertIs<PreviewCandidate.Accepted>(projectPreview(invalid.facts, invalid.geometry))
            val first = flow.evolve(PreviewPublication(), invalid)
            assertNull(first.state.scene)
            assertEquals(PreviewPublicationFailure.BlankNodeIdentity(local), first.state.failure)
            assertTrue(first.commands.isEmpty())
            val recovered = flow.evolve(first.state, valid)
            val scene = assertNotNull(recovered.state.scene)
            assertNull(recovered.state.failure)
            assertTrue(recovered.commands.isEmpty())
            val rejected = flow.evolve(recovered.state, invalid)
            assertSame(scene, rejected.state.scene)
            assertEquals(first.state.failure, rejected.state.failure)
            assertTrue(rejected.commands.isEmpty())
            val next = flow.evolve(rejected.state, valid)
            assertNotNull(next.state.scene)
            assertNull(next.state.failure)
            assertTrue(next.commands.isEmpty())
        }
    }

    @Test fun nonblankIdentityPublishesAndAcceptsSubsequentRevisionWithoutTrimming() {
        val valid = revision(" node ")
        val flow = previewPublicationFlow()
        val first = flow.evolve(PreviewPublication(), valid)
        assertNull(first.state.failure)
        assertEquals(" node ", assertNotNull(first.state.scene).nodes.last().id)
        assertTrue(first.commands.isEmpty())
        val next = flow.evolve(first.state, valid)
        assertNull(next.state.failure)
        assertEquals(" node ", assertNotNull(next.state.scene).nodes.last().id)
        assertTrue(next.commands.isEmpty())
    }

    @Test fun candidateGeometryAndGraphFailuresKeepPrecedenceOverBlankIdentity() {
        val blank = revision("")
        val foreign = blank.copy(facts = blank.facts.map { row ->
            fun key(id: String) = PreviewKey.decode(id).copy(graph = "foreign").encoded()
            row.copy(id = key(row.id), refs = row.refs.map(::key))
        })
        val duplicate = blank.copy(facts = blank.facts + blank.facts.first())
        val candidate = projectPreview(duplicate.facts, duplicate.geometry)
        assertIs<PreviewCandidate.Invalid>(candidate)
        val cases = listOf(
            duplicate to PreviewPublicationFailure.Candidate(candidate),
            blank.copy(geometry = blank.geometry + ("" to Offset(Float.NaN, 0f))) to
                PreviewPublicationFailure.InvalidGeometry,
            foreign to PreviewPublicationFailure.GraphChanged,
        )
        val flow = previewPublicationFlow()
        val good = flow.evolve(PreviewPublication(), PreviewRevision(syntheticRows(), syntheticGeometry)).state
        for ((invalid, expected) in cases) {
            for (previous in listOf(PreviewPublication(), good)) {
                val result = flow.evolve(previous, invalid)
                assertSame(previous.scene, result.state.scene)
                assertEquals(expected, result.state.failure)
                assertTrue(result.commands.isEmpty())
            }
        }
    }
}
