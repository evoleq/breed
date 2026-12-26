package org.evoleq.breed.lab.ui

import androidx.compose.ui.geometry.Offset
import kotlin.test.*

class PreviewLayoutIdentityTest {
    @Test fun emptyIdentityCannotEnterLayout() = checkBoundary("")
    @Test fun whitespaceIdentityCannotEnterLayout() = checkBoundary("  ")

    private fun checkBoundary(local: String) {
        val valid = PreviewRevision(syntheticRows(), syntheticGeometry)
        val id = previewId(PreviewKind.Node, local)
        assertEquals(local, PreviewKey.decode(id).local)
        val invalid = PreviewRevision(valid.facts + valid.facts.first().copy(id = id),
            valid.geometry + (local to Offset.Zero))
        val flow = previewPublicationFlow()
        val first = flow.evolve(PreviewPublication(), invalid)
        assertTrue(first.state.scene == null, "Blank node identity entered the initial scene")
        assertNotNull(first.state.failure)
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
