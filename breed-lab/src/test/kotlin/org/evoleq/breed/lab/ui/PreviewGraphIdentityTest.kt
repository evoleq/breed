package org.evoleq.breed.lab.ui

import kotlin.test.Test
import kotlin.test.assertIs

class PreviewGraphIdentityTest {
    @Test fun anotherGraphCannotReuseTheReviewSlotInThisScene() {
        val rows = syntheticRows()
        val review = rows.single { it.id == previewId(PreviewKind.Node, "review") }
        val foreign = review.copy(id = PreviewKey("other", PreviewKind.Node, "review").encoded())

        // The layout is keyed locally. Reject mixed scopes before looking up coordinates.
        assertIs<PreviewCandidate.Rejected>(projectPreview(rows + foreign, syntheticGeometry))
    }
}
